package rkcc.compiler.differential;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import rkcc.compiler.codegen.NativeTestPreconditions;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.integration.CompilationResult;
import rkcc.compiler.integration.CompilerPipeline;

/**
 * Shared execution, strict assertion, and tracker-recording utilities for Phase C
 * deterministic differential regression suites.
 */
public final class PhaseCTestSupport {

    public static final ToolchainAvailability TOOLCHAIN = new NativeToolchainDetector().detect();
    public static final CompilerPipeline PIPELINE = new CompilerPipeline();
    private static final DifferentialVerificationRunner RUNNER = new DifferentialVerificationRunner();
    private static final Path FAILURE_REPORT_DIR = Path.of("target", "differential-reports");
    private static final Path TRACKER_CSV = Path.of("target", "differential-tracker", "phase-c-results.csv");
    private static final Object TRACKER_LOCK = new Object();

    private PhaseCTestSupport() {}

    public static DifferentialComparisonResult verifySupportedCase(
            String category,
            DifferentialTestCase testCase,
            Path workDir) throws IOException {
        DifferentialComparisonResult result = RUNNER.verifyFourWay(testCase, workDir, FAILURE_REPORT_DIR);

        assertEquals(
                DifferentialStatus.PASS,
                result.referenceResult().status(),
                () -> testCase.id() + " JVM reference failed:\n"
                        + result.referenceResult().javacStderr() + "\n" + result.referenceResult().stderr());

        for (CompilerConfiguration cfg : CompilerConfiguration.values()) {
            BackendExecutionRecord rec = result.backendResults().get(cfg);
            assertTrue(rec.rkccCompiled(), () -> testCase.id() + " failed RKCC compilation under " + cfg
                    + "\n" + rec.diagnosticsSummary());
            assertFalse(rec.assembly().isBlank(), () -> testCase.id() + " produced empty assembly under " + cfg);
        }

        boolean needsLibc = testCase.usesFloatingPoint()
                || result.backendResults().values().stream().anyMatch(r -> r.assembly().contains("extern printf"));

        if (NativeTestPreconditions.isStrictMode()) {
            if (needsLibc) {
                NativeTestPreconditions.requireLibcMathOrAssume(TOOLCHAIN);
            } else {
                NativeTestPreconditions.requireOrAssume(TOOLCHAIN);
            }
        }

        boolean canExecuteNative = TOOLCHAIN.available() && (!needsLibc || TOOLCHAIN.supportsLibcMath());
        if (canExecuteNative) {
            assertEquals(
                    DifferentialStatus.PASS,
                    result.overallStatus(),
                    () -> testCase.id() + " [" + category + "] failed four-way differential verification:\n"
                            + new DifferentialReportWriter().formatTextReport(result));
        } else {
            for (CompilerConfiguration cfg : CompilerConfiguration.values()) {
                assertEquals(
                        DifferentialStatus.ENVIRONMENT_UNAVAILABLE,
                        result.backendResults().get(cfg).status(),
                        () -> testCase.id() + " expected ENVIRONMENT_UNAVAILABLE on " + cfg + " without toolchain");
            }
        }

        recordTrackerRow(category, result, canExecuteNative);
        return result;
    }

    public static CompilationResult compileUnsupportedOrInvalid(String id, String source) {
        return PIPELINE.compile(id + ".java", source);
    }

    public static void assertO0AndO1ProduceEqualNativeOrAssemble(
            String category,
            DifferentialTestCase testCase,
            Path workDir) throws IOException {
        DifferentialComparisonResult res = verifySupportedCase(category, testCase, workDir);
        boolean needsLibc = testCase.usesFloatingPoint();
        if (TOOLCHAIN.available() && (!needsLibc || TOOLCHAIN.supportsLibcMath())) {
            String refOut = res.backendResults().get(CompilerConfiguration.DEFAULT_O0).stdout();
            for (CompilerConfiguration cfg : List.of(
                    CompilerConfiguration.DEFAULT_O1,
                    CompilerConfiguration.TAC_O0,
                    CompilerConfiguration.TAC_O1)) {
                BackendExecutionRecord rec = res.backendResults().get(cfg);
                assertEquals(
                        res.backendResults().get(CompilerConfiguration.DEFAULT_O0).nativeExitCode(),
                        rec.nativeExitCode(),
                        () -> testCase.id() + " exit code diverged on " + cfg);
                if (!testCase.expectRuntimeTrap()) {
                    assertEquals(refOut, rec.stdout(), () -> testCase.id() + " stdout diverged on " + cfg);
                }
            }
        }
    }

    private static void recordTrackerRow(
            String category,
            DifferentialComparisonResult res,
            boolean executedNatively) {
        synchronized (TRACKER_LOCK) {
            try {
                Files.createDirectories(TRACKER_CSV.getParent());
                if (!Files.exists(TRACKER_CSV)) {
                    Files.writeString(
                            TRACKER_CSV,
                            "Test ID,Category,Source Program,JVM Reference Output,"
                                    + "Default O0 Result,Default O1 Result,TAC O0 Result,TAC O1 Result,"
                                    + "Final Status,Bug ID,Git SHA,Environment\n",
                            StandardCharsets.UTF_8);
                }
                Map<CompilerConfiguration, BackendExecutionRecord> b = res.backendResults();
                String jvmOut = res.referenceResult().exitCode() != 0
                        ? "exit=" + res.referenceResult().exitCode() + " " + res.referenceResult().exceptionType()
                        : res.referenceResult().stdout().replace("\n", "; ").trim();
                String env = executedNatively
                        ? System.getProperty("os.name") + " (" + TOOLCHAIN.mode().name() + ")"
                        : System.getProperty("os.name") + " (UNAVAILABLE)";
                String row = String.join(",",
                        csv(res.testCase().id()),
                        csv(category),
                        csv(res.testCase().source().replace("\r\n", "\n").replace("\n", " ")),
                        csv(jvmOut),
                        csv(b.get(CompilerConfiguration.DEFAULT_O0).status().name()),
                        csv(b.get(CompilerConfiguration.DEFAULT_O1).status().name()),
                        csv(b.get(CompilerConfiguration.TAC_O0).status().name()),
                        csv(b.get(CompilerConfiguration.TAC_O1).status().name()),
                        csv(res.overallStatus().name()),
                        csv(""),
                        csv(res.gitCommitSha()),
                        csv(env)) + "\n";
                Files.writeString(
                        TRACKER_CSV,
                        row,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } catch (IOException ignored) {
                // Non-fatal telemetry logging inside target/.
            }
        }
    }

    private static String csv(String value) {
        if (value == null) {
            return "\"\"";
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
