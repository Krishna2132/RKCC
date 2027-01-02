package rkcc.benchmark;

/**
 * Planned pair comparison aligned with {@code Comparisons} sheet ({@code A vs B}, {@code C vs D},
 * {@code A vs C}, {@code B vs D}). Preserves negative percentages honestly.
 */
public record ComparisonSummary(
        String pairLabel,
        String testId,
        BenchmarkConfigId baseConfig,
        BenchmarkConfigId targetConfig,
        Double compileMedianBaseMs,
        Double compileMedianTargetMs,
        Double compileSpeedupRatio,
        Double compilePercentReduction,
        Double tacMedianBaseMs,
        Double tacMedianTargetMs,
        String status) {
}
