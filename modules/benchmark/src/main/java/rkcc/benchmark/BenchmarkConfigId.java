package rkcc.benchmark;

import rkcc.compiler.ir.OptimizationLevel;

/**
 * Benchmark configuration matrix combining backend, optimization level, and cache policy.
 *
 * <p>Preserves original Config A/B/C/D identifiers from
 * {@code RKCC_Compiler_Testing_and_Performance_Tracker.xlsx}:
 * <ul>
 *   <li>{@link #A}: Default backend, O0, cache disabled (maps to {@link #DEFAULT_O0})</li>
 *   <li>{@link #B}: Default backend, O0, cache hit (acceleration ON, O0)</li>
 *   <li>{@link #C}: Default backend, O1, cache disabled (maps to {@link #DEFAULT_O1})</li>
 *   <li>{@link #D}: Default backend, O1, cache hit (acceleration ON, O1)</li>
 * </ul>
 */
public enum BenchmarkConfigId {
    A(false, BackendType.DEFAULT, OptimizationLevel.NONE, CachePolicy.DISABLED, "O0", "Config A (Baseline: Default, O0, Cache OFF)"),
    B(true, BackendType.DEFAULT, OptimizationLevel.NONE, CachePolicy.HIT, "O0", "Config B (Accel ON: Default, O0, Cache HIT)"),
    C(false, BackendType.DEFAULT, OptimizationLevel.STANDARD, CachePolicy.DISABLED, "O1", "Config C (Opt Only: Default, O1, Cache OFF)"),
    D(true, BackendType.DEFAULT, OptimizationLevel.STANDARD, CachePolicy.HIT, "O1", "Config D (Accel ON: Default, O1, Cache HIT)"),
    DEFAULT_O0(false, BackendType.DEFAULT, OptimizationLevel.NONE, CachePolicy.DISABLED, "O0", "DEFAULT_O0 (Default Backend, O0)"),
    DEFAULT_O1(false, BackendType.DEFAULT, OptimizationLevel.STANDARD, CachePolicy.DISABLED, "O1", "DEFAULT_O1 (Default Backend, O1)"),
    TAC_O0(false, BackendType.TAC, OptimizationLevel.NONE, CachePolicy.DISABLED, "O0", "TAC_O0 (TAC Backend, O0)"),
    TAC_O1(false, BackendType.TAC, OptimizationLevel.STANDARD, CachePolicy.DISABLED, "O1", "TAC_O1 (TAC Backend, O1)");

    private final boolean accelerationEnabled;
    private final BackendType backendType;
    private final OptimizationLevel optimizationLevel;
    private final CachePolicy defaultCachePolicy;
    private final String optTag;
    private final String description;

    BenchmarkConfigId(
            boolean accelerationEnabled,
            BackendType backendType,
            OptimizationLevel optimizationLevel,
            CachePolicy defaultCachePolicy,
            String optTag,
            String description) {
        this.accelerationEnabled = accelerationEnabled;
        this.backendType = backendType;
        this.optimizationLevel = optimizationLevel;
        this.defaultCachePolicy = defaultCachePolicy;
        this.optTag = optTag;
        this.description = description;
    }

    public boolean accelerationEnabled() {
        return accelerationEnabled;
    }

    public BackendType backendType() {
        return backendType;
    }

    public boolean useTacBackend() {
        return backendType.useTacBackend();
    }

    public OptimizationLevel optimizationLevel() {
        return optimizationLevel;
    }

    public rkcc.compiler.semantic.OptimizationLevel semanticOptimizationLevel() {
        return optimizationLevel == OptimizationLevel.STANDARD
                ? rkcc.compiler.semantic.OptimizationLevel.STANDARD
                : rkcc.compiler.semantic.OptimizationLevel.NONE;
    }

    public CachePolicy defaultCachePolicy() {
        return defaultCachePolicy;
    }

    public String optTag() {
        return optTag;
    }

    public String description() {
        return description;
    }
}
