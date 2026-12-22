package rkcc.benchmark;

import java.util.Objects;

/**
 * Materialized Java source unit produced outside compiler timing for deterministic comparison.
 */
public record GeneratedProgram(
        String testId,
        String sourceName,
        String sourceCode,
        int statementCount,
        long generationTimeNanos) {

    public GeneratedProgram {
        Objects.requireNonNull(testId, "testId");
        Objects.requireNonNull(sourceName, "sourceName");
        Objects.requireNonNull(sourceCode, "sourceCode");
    }
}
