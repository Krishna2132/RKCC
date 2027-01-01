package rkcc.benchmark;

import rkcc.compiler.semantic.OptimizationLevel;

/**
 * Planned experimental matrix from {@code RKCC_Compiler_Testing_and_Performance_Tracker.xlsx}:
 * Config A (Accel OFF, O0), B (Accel ON, O0), C (Accel OFF, O1), D (Accel ON, O1).
 */
public enum BenchmarkConfigId {
    A(false, OptimizationLevel.NONE, "O0", "Config A (Baseline: Accel OFF, O0)"),
    B(true, OptimizationLevel.NONE, "O0", "Config B (Accel ON, O0)"),
    C(false, OptimizationLevel.STANDARD, "O1", "Config C (Opt Only: Accel OFF, O1)"),
    D(true, OptimizationLevel.STANDARD, "O1", "Config D (Accel ON, O1)");

    private final boolean accelerationEnabled;
    private final OptimizationLevel optimizationLevel;
    private final String optTag;
    private final String description;

    BenchmarkConfigId(
            boolean accelerationEnabled,
            OptimizationLevel optimizationLevel,
            String optTag,
            String description) {
        this.accelerationEnabled = accelerationEnabled;
        this.optimizationLevel = optimizationLevel;
        this.optTag = optTag;
        this.description = description;
    }

    public boolean accelerationEnabled() {
        return accelerationEnabled;
    }

    public OptimizationLevel optimizationLevel() {
        return optimizationLevel;
    }

    public String optTag() {
        return optTag;
    }

    public String description() {
        return description;
    }
}
