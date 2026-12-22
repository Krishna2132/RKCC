package rkcc.benchmark;

/**
 * Individual execution row aligned cleanly with the {@code Runs} sheet of
 * {@code RKCC_Compiler_Testing_and_Performance_Tracker.xlsx}.
 */
public record BenchmarkRunRecord(
        String testId,
        BenchmarkConfigId config,
        int runNumber,
        String phase,
        String cachePolicy,
        String commitHash,
        String environmentId,
        TimingMetrics timing,
        StructuralMetrics structure,
        String resultOrError,
        String evidence,
        String outcome) {
}
