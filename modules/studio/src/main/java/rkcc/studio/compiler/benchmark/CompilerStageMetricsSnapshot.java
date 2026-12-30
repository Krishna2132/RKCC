package rkcc.studio.compiler.benchmark;

import rkcc.compiler.cache.CacheStats;
import rkcc.compiler.metrics.CacheStatus;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rich immutable snapshot of compiler-measured nanosecond stage timings, cache telemetry, and
 * IR/graph structural counts produced by {@code rkcc.compiler.integration.CompilerPipeline}.
 */
public record CompilerStageMetricsSnapshot(
    CacheStatus cacheStatus,
    Map<String, Long> stageNanos,
    long totalNanos,
    long cacheLookupNanos,
    long originalTotalNanos,
    long frontendNanos,
    long nativeAssembleNanos,
    long nativeLinkNanos,
    long nativeRunNanos,
    CacheStats cacheStats,
    Integer tacInstructionCountBeforeOpt,
    Integer tacInstructionCountAfterOpt,
    Integer temporaryVariableCount,
    Integer dependencyGraphNodeCount,
    Integer dependencyGraphEdgeCount,
    Integer cfgNodeCount,
    Integer cfgEdgeCount,
    Integer basicBlockCount,
    Integer callGraphNodeCount,
    Integer callGraphEdgeCount,
    String formattedTable,
    String formattedJson
) {

    public CompilerStageMetricsSnapshot {
        cacheStatus = cacheStatus == null ? CacheStatus.NOT_USED : cacheStatus;
        stageNanos = stageNanos == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(stageNanos));
        formattedTable = formattedTable == null ? "" : formattedTable;
        formattedJson = formattedJson == null ? "" : formattedJson;
    }

    public boolean isCacheHit() {
        return cacheStatus == CacheStatus.HIT;
    }
}
