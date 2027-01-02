package rkcc.benchmark;

import java.util.List;
import java.util.Objects;

/**
 * Execution parameters for a reproducible benchmark run.
 */
public record BenchmarkSuiteConfig(
        int warmUpIterations,
        int timedIterations,
        String cachePolicy,
        boolean verifyWithJavaReference,
        boolean attemptNativeExecution,
        List<BenchmarkConfigId> configs) {

    public BenchmarkSuiteConfig {
        if (warmUpIterations < 0) {
            throw new IllegalArgumentException("warmUpIterations must be >= 0");
        }
        if (timedIterations < 1) {
            throw new IllegalArgumentException("timedIterations must be >= 1");
        }
        cachePolicy = (cachePolicy == null || cachePolicy.isBlank()) ? "Cold" : cachePolicy.trim();
        configs = configs == null || configs.isEmpty()
                ? List.of(BenchmarkConfigId.A, BenchmarkConfigId.C)
                : List.copyOf(configs);
    }

    public static BenchmarkSuiteConfig defaults() {
        return new BenchmarkSuiteConfig(
                5,
                20,
                "Cold",
                true,
                false,
                List.of(BenchmarkConfigId.A, BenchmarkConfigId.B, BenchmarkConfigId.C, BenchmarkConfigId.D));
    }

    public static BenchmarkSuiteConfig smoke() {
        return new BenchmarkSuiteConfig(
                2,
                5,
                "Cold",
                true,
                false,
                List.of(BenchmarkConfigId.A, BenchmarkConfigId.B, BenchmarkConfigId.C, BenchmarkConfigId.D));
    }
}
