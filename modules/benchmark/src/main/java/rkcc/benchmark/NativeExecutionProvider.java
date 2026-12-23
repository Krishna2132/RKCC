package rkcc.benchmark;

/**
 * Provider-independent boundary for assembling, linking, and executing trusted NASM assembly.
 */
public interface NativeExecutionProvider {

    record NativeExecutionReport(
            String providerId,
            VerificationStatus verificationStatus,
            boolean toolchainAvailable,
            Long assembleNanos,
            Long linkNanos,
            Long nativeBuildTotalNanos,
            Long nativeRunNanos,
            Long assemblyBytes,
            Long objectBytes,
            Long binaryBytes,
            Integer exitCode,
            String stdout,
            String stderr,
            String summary) {
    }

    String id();

    boolean isToolchainAvailable();

    String toolchainSummary();

    NativeExecutionReport execute(String programName, String assemblySource, String expectedOutput, boolean expectRuntimeFailure);
}
