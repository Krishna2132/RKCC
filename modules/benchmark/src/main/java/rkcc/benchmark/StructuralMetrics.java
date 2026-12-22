package rkcc.benchmark;

/**
 * Structural counts collected from genuine compiler artifacts. Unavailable counts remain {@code null}.
 */
public record StructuralMetrics(
        Integer statementCount,
        Integer tokenCount,
        Integer astNodeCount,
        Integer tacBeforeCount,
        Integer tacAfterCount,
        Integer tempCount,
        Integer graphNodeCount,
        Integer graphEdgeCount,
        Long binaryBytes) {
}
