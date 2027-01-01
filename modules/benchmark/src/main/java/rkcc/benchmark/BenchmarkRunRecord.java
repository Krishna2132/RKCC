package rkcc.benchmark;

/**
 * Individual execution row aligned cleanly with the {@code Runs} sheet of
 * {@code RKCC_Compiler_Testing_and_Performance_Tracker.xlsx}, extended with backend &amp; native status.
 */
public record BenchmarkRunRecord(
        String testId,
        BenchmarkConfigId config,
        int runNumber,
        String phase,
        String cachePolicy,
        String commitHash,
        String environmentId,
        String backendId,
        VerificationStatus verificationStatus,
        Integer exitCode,
        TimingMetrics timing,
        StructuralMetrics structure,
        String resultOrError,
        String evidence,
        String outcome) {

    public BenchmarkRunRecord(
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
        this(testId, config, runNumber, phase, cachePolicy, commitHash, environmentId,
                "javacompiler-x86_64",
                "Unavailable".equalsIgnoreCase(outcome) ? VerificationStatus.BLOCKED : VerificationStatus.ASSEMBLY_GENERATED,
                null, timing, structure, resultOrError, evidence, outcome);
    }
}
