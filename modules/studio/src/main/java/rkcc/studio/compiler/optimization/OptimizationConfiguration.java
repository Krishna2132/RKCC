package rkcc.studio.compiler.optimization;

import rkcc.studio.compiler.capabilities.OptimizationLevel;

import java.util.List;

/**
 * Capability-gated compiler optimization and backend selection settings applied only when
 * declared by the active compiler provider.
 */
public record OptimizationConfiguration(
    boolean enabled,
    OptimizationLevel level,
    List<String> selectedPassIds,
    boolean requestReport,
    boolean useTacBackend
) {

    public OptimizationConfiguration(
        boolean enabled,
        OptimizationLevel level,
        List<String> selectedPassIds,
        boolean requestReport
    ) {
        this(enabled, level, selectedPassIds, requestReport, false);
    }

    public OptimizationConfiguration {
        level = level == null ? OptimizationLevel.NONE : level;
        selectedPassIds = selectedPassIds == null ? List.of() : List.copyOf(selectedPassIds);
    }

    public static OptimizationConfiguration disabled() {
        return new OptimizationConfiguration(false, OptimizationLevel.NONE, List.of(), false, false);
    }

    public OptimizationConfiguration withLevel(OptimizationLevel nextLevel) {
        OptimizationLevel safeLevel = nextLevel == null ? OptimizationLevel.NONE : nextLevel;
        return new OptimizationConfiguration(
            safeLevel != OptimizationLevel.NONE, safeLevel, selectedPassIds, requestReport, useTacBackend);
    }

    public OptimizationConfiguration withUseTacBackend(boolean nextUseTac) {
        return new OptimizationConfiguration(enabled, level, selectedPassIds, requestReport, nextUseTac);
    }
}
