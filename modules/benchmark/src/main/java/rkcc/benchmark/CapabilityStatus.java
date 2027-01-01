package rkcc.benchmark;

import java.util.Map;
import java.util.Objects;

/**
 * Captures verified compiler and host-toolchain readiness for a benchmark run.
 */
public record CapabilityStatus(
        boolean lexerSupported,
        boolean parserSupported,
        boolean semanticSupported,
        boolean tacSupported,
        boolean graphSupported,
        boolean optimizationO1Supported,
        boolean accelerationSupported,
        boolean codegenSupported,
        boolean nativeExecutionSupported,
        String unavailableNativeReason,
        Map<BenchmarkConfigId, Boolean> configAvailability,
        Map<BenchmarkConfigId, String> configNotes) {

    public CapabilityStatus {
        unavailableNativeReason = unavailableNativeReason == null ? "" : unavailableNativeReason;
        configAvailability = Map.copyOf(Objects.requireNonNull(configAvailability));
        configNotes = Map.copyOf(Objects.requireNonNull(configNotes));
    }

    public boolean isConfigAvailable(BenchmarkConfigId config) {
        return Boolean.TRUE.equals(configAvailability.get(config));
    }

    public boolean supportsCase(TestCaseDefinition testCase) {
        return lexerSupported
                && parserSupported
                && semanticSupported
                && testCase.requiredCapabilities().stream().allMatch(CapabilityProbe::isCompilerFeatureImplemented);
    }
}
