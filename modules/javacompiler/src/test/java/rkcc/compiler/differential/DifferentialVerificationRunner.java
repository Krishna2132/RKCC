package rkcc.compiler.differential;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Orchestrates isolated four-way differential verification across JVM reference execution
 * and all supported RKCC configurations ({@code DEFAULT_O0}, {@code DEFAULT_O1},
 * {@code TAC_O0}, {@code TAC_O1}).
 */
public final class DifferentialVerificationRunner {

    private final JvmReferenceExecutor jvmExecutor;
    private final RkccNativeExecutor rkccExecutor;
    private final OutputComparator comparator;
    private final DifferentialReportWriter reportWriter;
    private final String gitCommitSha;

    public DifferentialVerificationRunner() {
        this(
                new JvmReferenceExecutor(),
                new RkccNativeExecutor(),
                new OutputComparator(),
                new DifferentialReportWriter(),
                resolveGitCommitSha());
    }

    public DifferentialVerificationRunner(
            JvmReferenceExecutor jvmExecutor,
            RkccNativeExecutor rkccExecutor,
            OutputComparator comparator,
            DifferentialReportWriter reportWriter,
            String gitCommitSha) {
        this.jvmExecutor = Objects.requireNonNull(jvmExecutor, "jvmExecutor must not be null");
        this.rkccExecutor = Objects.requireNonNull(rkccExecutor, "rkccExecutor must not be null");
        this.comparator = Objects.requireNonNull(comparator, "comparator must not be null");
        this.reportWriter = Objects.requireNonNull(reportWriter, "reportWriter must not be null");
        this.gitCommitSha = (gitCommitSha == null || gitCommitSha.isBlank()) ? "unknown" : gitCommitSha;
    }

    public DifferentialComparisonResult verifyFourWay(
            DifferentialTestCase testCase,
            Path workRoot,
            Path failureReportDir) throws IOException {
        return verify(testCase, List.of(CompilerConfiguration.values()), workRoot, failureReportDir);
    }

    public DifferentialComparisonResult verify(
            DifferentialTestCase testCase,
            List<CompilerConfiguration> configurations,
            Path workRoot,
            Path failureReportDir) throws IOException {
        Objects.requireNonNull(testCase, "testCase must not be null");
        Objects.requireNonNull(configurations, "configurations must not be null");
        Objects.requireNonNull(workRoot, "workRoot must not be null");

        JvmReferenceResult jvm = jvmExecutor.execute(testCase, workRoot);
        Map<CompilerConfiguration, BackendExecutionRecord> records =
                new EnumMap<>(CompilerConfiguration.class);

        for (CompilerConfiguration config : configurations) {
            BackendExecutionRecord rawRecord = rkccExecutor.compileAndExecute(testCase, config);
            BackendExecutionRecord compared = comparator.compare(testCase, jvm, rawRecord);
            records.put(config, compared);
        }

        DifferentialComparisonResult result = new DifferentialComparisonResult(
                testCase, gitCommitSha, jvm, records);
        if (failureReportDir != null && result.hasFailure()) {
            reportWriter.writeFailureReport(result, failureReportDir);
        }
        return result;
    }

    private static String resolveGitCommitSha() {
        try {
            Process proc = new ProcessBuilder("git", "rev-parse", "--short", "HEAD")
                    .redirectErrorStream(true)
                    .start();
            boolean finished = proc.waitFor(2, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                return "unknown";
            }
            if (proc.exitValue() == 0) {
                String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                if (!out.isEmpty()) {
                    return out;
                }
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
        return "unknown";
    }
}
