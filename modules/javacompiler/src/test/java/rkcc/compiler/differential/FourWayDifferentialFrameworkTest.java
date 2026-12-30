package rkcc.compiler.differential;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.NativeTestPreconditions;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ProcessExecutionResult;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;
import rkcc.compiler.integration.CompilerPipeline;

/**
 * Self-tests and four-way differential smoke verification for the reusable
 * differential testing harness across {@code DEFAULT_O0}, {@code DEFAULT_O1},
 * {@code TAC_O0}, and {@code TAC_O1}.
 */
class FourWayDifferentialFrameworkTest {

    private static final ToolchainAvailability LIVE_TOOLCHAIN = new NativeToolchainDetector().detect();

    private static ToolchainAvailability fakeLinuxToolchain() {
        return new ToolchainAvailability(
                true,
                "Linux",
                ToolchainAvailability.ToolchainMode.DIRECT_LINUX,
                Optional.of("NASM 2.16"),
                Optional.of("GNU ld 2.40"),
                "Synthetic Linux toolchain",
                List.of(),
                List.of(),
                Optional.of("gcc 12.2"));
    }

    private static ToolchainAvailability unavailableToolchain() {
        return new ToolchainAvailability(
                false,
                "Windows 11",
                ToolchainAvailability.ToolchainMode.UNAVAILABLE,
                Optional.empty(),
                Optional.empty(),
                "Unavailable",
                List.of("nasm", "ld"),
                List.of("Install nasm"));
    }

    @Test
    void classifiesInvalidReferenceProgramAndCompilationFailure(@TempDir Path tempDir) throws Exception {
        DifferentialVerificationRunner runner = new DifferentialVerificationRunner(
                new JvmReferenceExecutor(),
                new RkccNativeExecutor(new CompilerPipeline(), unavailableToolchain()),
                new OutputComparator(),
                new DifferentialReportWriter(),
                "test-sha");

        DifferentialTestCase badJava = DifferentialTestCase.standard(
                "invalid_java", "int x = \"not_an_int\";", List.of(OutputVar.ofInt("x")));
        DifferentialComparisonResult badRef = runner.verifyFourWay(badJava, tempDir, null);
        assertEquals(DifferentialStatus.INVALID_REFERENCE_PROGRAM, badRef.referenceResult().status());
        assertEquals(DifferentialStatus.INVALID_REFERENCE_PROGRAM, badRef.overallStatus());

        DifferentialTestCase badRkcc = DifferentialTestCase.standard(
                "invalid_rkcc", "byte b = 128;", List.of(OutputVar.ofByte("b")));
        DifferentialComparisonResult rkccRejected = runner.verifyFourWay(badRkcc, tempDir, null);
        for (CompilerConfiguration cfg : CompilerConfiguration.values()) {
            assertEquals(DifferentialStatus.COMPILATION_FAILURE, rkccRejected.backendResults().get(cfg).status());
            assertFalse(rkccRejected.backendResults().get(cfg).rkccCompiled());
        }
    }

    @Test
    void classifiesJvmAndNativeTimeoutsCleanly(@TempDir Path tempDir) {
        JvmReferenceExecutor jvmExec = new JvmReferenceExecutor();
        DifferentialTestCase sleepCase = new DifferentialTestCase(
                "jvm_timeout",
                "try { Thread.sleep(3000L); } catch (InterruptedException ignored) {}\nint x = 1;",
                List.of(OutputVar.ofInt("x")),
                false,
                false,
                Duration.ofMillis(150));
        JvmReferenceResult jvmRes = jvmExec.execute(sleepCase, tempDir);
        assertEquals(DifferentialStatus.TIMEOUT, jvmRes.status());
        assertTrue(jvmRes.timedOut());

        NativeExecutionService timeoutService = new NativeExecutionService(
                fakeLinuxToolchain(),
                (cmd, dir, timeout) -> {
                    if (cmd.get(0).equals("nasm") || cmd.get(0).equals("ld")) {
                        return new ProcessExecutionResult(0, "", "", Duration.ofMillis(5), false, cmd);
                    }
                    return new ProcessExecutionResult(-1, "", "timed out", timeout, true, cmd);
                });
        RkccNativeExecutor rkccExec = new RkccNativeExecutor(
                new CompilerPipeline(), fakeLinuxToolchain(), timeoutService);
        DifferentialTestCase normalCase = DifferentialTestCase.standard(
                "native_timeout", "int a = 5;", List.of(OutputVar.ofInt("a")));
        BackendExecutionRecord rec = rkccExec.compileAndExecute(normalCase, CompilerConfiguration.TAC_O1);
        assertEquals(DifferentialStatus.TIMEOUT, rec.status());
        assertTrue(rec.timedOut());
    }

    @Test
    void detectsSemanticMismatchAndWritesFailureReportArtifacts(@TempDir Path tempDir) throws Exception {
        NativeExecutionService mismatchService = new NativeExecutionService(
                fakeLinuxToolchain(),
                (cmd, dir, timeout) -> {
                    if (cmd.get(0).equals("nasm") || cmd.get(0).equals("ld")) {
                        return new ProcessExecutionResult(0, "", "", Duration.ofMillis(5), false, cmd);
                    }
                    return new ProcessExecutionResult(0, "a=999\n", "", Duration.ofMillis(5), false, cmd);
                });

        Path reportDir = tempDir.resolve("reports");
        DifferentialVerificationRunner runner = new DifferentialVerificationRunner(
                new JvmReferenceExecutor(),
                new RkccNativeExecutor(new CompilerPipeline(), fakeLinuxToolchain(), mismatchService),
                new OutputComparator(),
                new DifferentialReportWriter(),
                "deadbeef");

        DifferentialTestCase tc = DifferentialTestCase.standard(
                "mismatch_case", "int a = 42;", List.of(OutputVar.ofInt("a")));
        DifferentialComparisonResult res = runner.verifyFourWay(tc, tempDir, reportDir);

        assertEquals(DifferentialStatus.PASS, res.referenceResult().status());
        assertEquals(DifferentialStatus.SEMANTIC_MISMATCH, res.overallStatus());
        for (CompilerConfiguration cfg : CompilerConfiguration.values()) {
            BackendExecutionRecord rec = res.backendResults().get(cfg);
            assertEquals(DifferentialStatus.SEMANTIC_MISMATCH, rec.status());
            assertTrue(rec.detail().contains("expected 42, got 999"));
        }

        Path jsonReport = reportDir.resolve("mismatch_case-failure-report.json");
        Path txtReport = reportDir.resolve("mismatch_case-failure-report.txt");
        assertTrue(Files.exists(jsonReport));
        assertTrue(Files.exists(txtReport));
        assertTrue(Files.readString(jsonReport).contains("\"overallStatus\": \"SEMANTIC_MISMATCH\""));
        assertTrue(Files.readString(jsonReport).contains("\"gitCommitSha\": \"deadbeef\""));
    }

    @Test
    void comparesFloatingSpecialsRawBitsAndTrapsAccurately() {
        OutputComparator comparator = new OutputComparator();
        DifferentialTestCase floatCase = DifferentialTestCase.rawBits(
                "fp_bits",
                "double nz = -0.0; double nan = 0.0 / 0.0;",
                List.of(OutputVar.ofDouble("nz"), OutputVar.ofDouble("nan")));
        JvmReferenceResult jvmFp = new JvmReferenceResult(
                DifferentialStatus.PASS, 0, "", 0,
                "nz=0x8000000000000000\nnan=0x7ff8000000000000\n", "", false, "");

        BackendExecutionRecord matching = new BackendExecutionRecord(
                CompilerConfiguration.TAC_O0, DifferentialStatus.NOT_RUN, true, "", "asm",
                true, true, true, 0, "nz=0x8000000000000000\nnan=0xfff8000000000001\n", "", false, "");
        assertEquals(DifferentialStatus.PASS, comparator.compare(floatCase, jvmFp, matching).status());

        BackendExecutionRecord wrongSignZero = new BackendExecutionRecord(
                CompilerConfiguration.TAC_O1, DifferentialStatus.NOT_RUN, true, "", "asm",
                true, true, true, 0, "nz=0x0000000000000000\nnan=0x7ff8000000000000\n", "", false, "");
        assertEquals(DifferentialStatus.SEMANTIC_MISMATCH, comparator.compare(floatCase, jvmFp, wrongSignZero).status());

        DifferentialTestCase trapCase = DifferentialTestCase.trapping(
                "div_zero", "int z = 0; int q = 10 / z;", List.of(OutputVar.ofInt("q")));
        JvmReferenceResult jvmTrap = new JvmReferenceResult(
                DifferentialStatus.PASS, 0, "", 1, "", "java.lang.ArithmeticException: / by zero", false,
                "java.lang.ArithmeticException");
        BackendExecutionRecord missedTrap = new BackendExecutionRecord(
                CompilerConfiguration.DEFAULT_O1, DifferentialStatus.NOT_RUN, true, "", "asm",
                true, true, true, 0, "q=0\n", "", false, "");
        assertEquals(DifferentialStatus.SEMANTIC_MISMATCH, comparator.compare(trapCase, jvmTrap, missedTrap).status());

        BackendExecutionRecord segfaultCrash = new BackendExecutionRecord(
                CompilerConfiguration.TAC_O0, DifferentialStatus.NOT_RUN, true, "", "asm",
                true, true, true, 139, "", "Segmentation fault", false, "");
        assertEquals(DifferentialStatus.EXECUTION_FAILURE, comparator.compare(trapCase, jvmTrap, segfaultCrash).status());
    }

    @Test
    void compilesAllFourConfigurationsAndReportsUnavailableWhenToolchainAbsent(@TempDir Path tempDir)
            throws Exception {
        DifferentialVerificationRunner runner = new DifferentialVerificationRunner(
                new JvmReferenceExecutor(),
                new RkccNativeExecutor(new CompilerPipeline(), unavailableToolchain()),
                new OutputComparator(),
                new DifferentialReportWriter(),
                "local");

        for (DifferentialTestCase tc : coreSmokeCases()) {
            DifferentialComparisonResult result = runner.verifyFourWay(tc, tempDir, null);
            assertEquals(DifferentialStatus.PASS, result.referenceResult().status(), tc.id());
            assertNotEquals(DifferentialStatus.PASS, result.overallStatus(),
                    "Skipped native execution must never be reported as PASS");
            assertEquals(DifferentialStatus.ENVIRONMENT_UNAVAILABLE, result.overallStatus());
            for (CompilerConfiguration cfg : CompilerConfiguration.values()) {
                BackendExecutionRecord rec = result.backendResults().get(cfg);
                assertTrue(rec.rkccCompiled(), tc.id() + " / " + cfg);
                assertFalse(rec.assembly().isBlank(), tc.id() + " / " + cfg);
                assertEquals(DifferentialStatus.ENVIRONMENT_UNAVAILABLE, rec.status());
            }
        }
    }

    @Test
    void verifiesFourWayNativeParityWhenLinuxToolchainAvailable(@TempDir Path tempDir) throws Exception {
        NativeTestPreconditions.requireLibcMathOrAssume(LIVE_TOOLCHAIN);

        DifferentialVerificationRunner runner = new DifferentialVerificationRunner();
        Path reportDir = tempDir.resolve("diff-failures");
        for (DifferentialTestCase tc : coreSmokeCases()) {
            DifferentialComparisonResult res = runner.verifyFourWay(tc, tempDir, reportDir);
            assertEquals(DifferentialStatus.PASS, res.overallStatus(), () -> res.summary()
                    + "\n" + new DifferentialReportWriter().formatTextReport(res));
        }
    }

    private static List<DifferentialTestCase> coreSmokeCases() {
        return List.of(
                DifferentialTestCase.standard(
                        "smoke_int_arith",
                        """
                        int a = 10;
                        int b = 20;
                        a = 30;
                        int c = (a + b) * 4 - 5;
                        long l = (1L << 65) + c;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"), OutputVar.ofInt("c"),
                                OutputVar.ofLong("l"))),
                DifferentialTestCase.rawBits(
                        "smoke_float_double_bits",
                        """
                        float f1 = -0.0f;
                        float f2 = 1.5f;
                        double d1 = (f1 + f2) * 3.0;
                        int truncated = (int) (-123.75);
                        """,
                        List.of(OutputVar.ofFloat("f1"), OutputVar.ofFloat("f2"),
                                OutputVar.ofDouble("d1"), OutputVar.ofInt("truncated"))),
                DifferentialTestCase.trapping(
                        "smoke_div_zero_trap",
                        """
                        int x = 10;
                        int z = 0;
                        int bad = x / z;
                        """,
                        List.of(OutputVar.ofInt("x"), OutputVar.ofInt("z"), OutputVar.ofInt("bad"))));
    }
}
