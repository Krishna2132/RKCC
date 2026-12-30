package rkcc.studio.compiler.benchmark;

import rkcc.studio.compiler.capabilities.CompilationStage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Separates editor-measured wall-clock process elapsed duration (via {@code System.nanoTime()})
 * from compiler-reported internal stage timings so estimates are never confused with backend data.
 */
public record CompilationMetrics(
    double editorMeasuredTotalMs,
    Double compilerReportedTotalMs,
    Map<CompilationStage, Double> compilerStageTimingsMs,
    long totalArtifactBytes,
    CompilerStageMetricsSnapshot stageSnapshot
) {

    public CompilationMetrics(
        double editorMeasuredTotalMs,
        Double compilerReportedTotalMs,
        Map<CompilationStage, Double> compilerStageTimingsMs,
        long totalArtifactBytes
    ) {
        this(editorMeasuredTotalMs, compilerReportedTotalMs, compilerStageTimingsMs, totalArtifactBytes, null);
    }

    public CompilationMetrics {
        compilerStageTimingsMs = compilerStageTimingsMs == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(compilerStageTimingsMs));
    }

    public static CompilationMetrics editorOnly(double editorMeasuredTotalMs, long totalArtifactBytes) {
        return new CompilationMetrics(editorMeasuredTotalMs, null, Map.of(), totalArtifactBytes, null);
    }

    public CompilationMetrics withStageSnapshot(CompilerStageMetricsSnapshot snapshot) {
        return new CompilationMetrics(
            editorMeasuredTotalMs, compilerReportedTotalMs, compilerStageTimingsMs, totalArtifactBytes, snapshot);
    }
}
