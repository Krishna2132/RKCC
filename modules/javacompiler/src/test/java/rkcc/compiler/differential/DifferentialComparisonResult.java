package rkcc.compiler.differential;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Aggregated four-way differential verification result comparing a single test program
 * across the JVM reference and each {@link CompilerConfiguration}.
 */
public record DifferentialComparisonResult(
        DifferentialTestCase testCase,
        String gitCommitSha,
        JvmReferenceResult referenceResult,
        Map<CompilerConfiguration, BackendExecutionRecord> backendResults) {

    private static final List<DifferentialStatus> SEVERITY_ORDER = List.of(
            DifferentialStatus.SEMANTIC_MISMATCH,
            DifferentialStatus.COMPILATION_FAILURE,
            DifferentialStatus.NATIVE_TOOLCHAIN_FAILURE,
            DifferentialStatus.TIMEOUT,
            DifferentialStatus.EXECUTION_FAILURE,
            DifferentialStatus.UNSUPPORTED_FEATURE,
            DifferentialStatus.INVALID_REFERENCE_PROGRAM,
            DifferentialStatus.ENVIRONMENT_UNAVAILABLE,
            DifferentialStatus.NOT_RUN);

    public DifferentialComparisonResult {
        Objects.requireNonNull(testCase, "testCase must not be null");
        gitCommitSha = (gitCommitSha == null || gitCommitSha.isBlank()) ? "unknown" : gitCommitSha;
        Objects.requireNonNull(referenceResult, "referenceResult must not be null");
        Objects.requireNonNull(backendResults, "backendResults must not be null");
        EnumMap<CompilerConfiguration, BackendExecutionRecord> copy =
                new EnumMap<>(CompilerConfiguration.class);
        copy.putAll(backendResults);
        backendResults = Collections.unmodifiableMap(copy);
    }

    public DifferentialStatus overallStatus() {
        if (referenceResult.status() != DifferentialStatus.PASS) {
            return referenceResult.status();
        }
        if (backendResults.isEmpty()) {
            return DifferentialStatus.NOT_RUN;
        }
        for (DifferentialStatus candidate : SEVERITY_ORDER) {
            for (BackendExecutionRecord rec : backendResults.values()) {
                if (rec.status() == candidate) {
                    return candidate;
                }
            }
        }
        return DifferentialStatus.PASS;
    }

    public boolean allPassed() {
        return overallStatus() == DifferentialStatus.PASS;
    }

    public boolean hasFailure() {
        DifferentialStatus overall = overallStatus();
        return overall != DifferentialStatus.PASS && overall != DifferentialStatus.ENVIRONMENT_UNAVAILABLE;
    }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append(testCase.id()).append(" [overall=").append(overallStatus())
                .append(", jvm=").append(referenceResult.status());
        for (Map.Entry<CompilerConfiguration, BackendExecutionRecord> entry : backendResults.entrySet()) {
            sb.append(", ").append(entry.getKey().name()).append("=").append(entry.getValue().status());
        }
        sb.append(']');
        return sb.toString();
    }
}
