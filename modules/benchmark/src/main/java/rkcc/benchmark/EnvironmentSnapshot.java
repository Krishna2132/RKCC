package rkcc.benchmark;

/**
 * Immutable host, toolchain, JVM, and Git revision metadata matching the tracker Environment sheet.
 */
public record EnvironmentSnapshot(
        String environmentId,
        String capturedUtc,
        String osName,
        String osVersion,
        String osArch,
        String cpuModel,
        int logicalProcessors,
        Long totalPhysicalMemoryBytes,
        String javaVersion,
        String jvmName,
        String jvmExecutionMode,
        String mavenVersion,
        String nasmVersion,
        String ldVersion,
        String gccVersion,
        String wslStatus,
        boolean nativeToolchainAvailable,
        String gitBranch,
        String gitCommit,
        String cachePolicy) {
}
