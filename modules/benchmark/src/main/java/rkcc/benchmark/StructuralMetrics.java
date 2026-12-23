package rkcc.benchmark;

/**
 * Structural counts collected from genuine compiler and native artifacts. Unavailable counts remain {@code null}.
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
        Long assemblyBytes,
        Integer assemblyInstructionCount,
        Long objectBytes,
        Long binaryBytes) {

    public StructuralMetrics(
            Integer statementCount,
            Integer tokenCount,
            Integer astNodeCount,
            Integer tacBeforeCount,
            Integer tacAfterCount,
            Integer tempCount,
            Integer graphNodeCount,
            Integer graphEdgeCount,
            Long binaryBytes) {
        this(statementCount, tokenCount, astNodeCount, tacBeforeCount, tacAfterCount,
                tempCount, graphNodeCount, graphEdgeCount, null, null, null, binaryBytes);
    }

    public StructuralMetrics withNativeArtifactSizes(Long objBytes, Long binBytes) {
        return new StructuralMetrics(
                statementCount, tokenCount, astNodeCount, tacBeforeCount, tacAfterCount,
                tempCount, graphNodeCount, graphEdgeCount, assemblyBytes,
                assemblyInstructionCount, objBytes, binBytes);
    }
}
