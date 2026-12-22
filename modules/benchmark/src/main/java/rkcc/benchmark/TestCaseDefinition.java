package rkcc.benchmark;

import java.util.List;
import java.util.Objects;

/**
 * Immutable test definition aligned with {@code RKCC_Compiler_Testing_and_Performance_Tracker.xlsx}
 * ({@code TC-01} through {@code TC-40}).
 */
public record TestCaseDefinition(
        String id,
        String name,
        String category,
        String priority,
        String sourceKind,
        String generatorId,
        int statementScale,
        String sourceSnippet,
        String expectedResultVar,
        String expectedValue,
        String expectedOutcome,
        boolean nativeExecRequired,
        boolean benchmarkEligible,
        List<String> requiredCapabilities) {

    public TestCaseDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(priority, "priority must not be null");
        Objects.requireNonNull(sourceKind, "sourceKind must not be null");
        requiredCapabilities = requiredCapabilities == null ? List.of() : List.copyOf(requiredCapabilities);
    }

    public boolean isGenerator() {
        return "GENERATOR".equalsIgnoreCase(sourceKind);
    }

    public boolean expectsCompileRejection() {
        return "COMPILE_REJECTION".equalsIgnoreCase(expectedOutcome);
    }

    public boolean expectsRuntimeFailure() {
        return "RUNTIME_FAILURE".equalsIgnoreCase(expectedOutcome);
    }
}
