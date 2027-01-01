package rkcc.benchmark;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ToolchainAvailability;

/**
 * Probes actual compiler stages and host native toolchain availability without simulating
 * unimplemented capabilities.
 */
public final class CapabilityProbe {

    private static final Set<String> IMPLEMENTED_LANGUAGE_CAPABILITIES = Set.of(
            "LEXER",
            "PARSER",
            "SEMANTIC",
            "INT_ARITHMETIC",
            "LONG_ARITHMETIC",
            "DOUBLE_ARITHMETIC",
            "NUMERIC_PROMOTION",
            "ASSIGNMENT",
            "SIGNED_DIV_MOD",
            "OVERFLOW_SEMANTICS",
            "SHIFT_MASKING",
            "DIV_ZERO_TRAP",
            "RANGE_VALIDATION",
            "SYNTAX_DIAGNOSTICS"
    );

    public CapabilityStatus probe() {
        ToolchainAvailability nativeTools = new NativeToolchainDetector().detect();

        boolean tacSupported = false;
        boolean graphSupported = false;
        boolean optimizationO1Supported = true;
        boolean accelerationSupported = false;

        Map<BenchmarkConfigId, Boolean> available = new EnumMap<>(BenchmarkConfigId.class);
        Map<BenchmarkConfigId, String> notes = new EnumMap<>(BenchmarkConfigId.class);

        available.put(BenchmarkConfigId.A, true);
        notes.put(BenchmarkConfigId.A, "Available: CompilerPipeline with OptimizationLevel.NONE (-O0).");

        available.put(BenchmarkConfigId.B, accelerationSupported);
        notes.put(BenchmarkConfigId.B, "Unavailable: compilation acceleration/caching is not implemented on upstream/main.");

        available.put(BenchmarkConfigId.C, optimizationO1Supported);
        notes.put(BenchmarkConfigId.C, "Available: CompilerPipeline with OptimizationLevel.STANDARD (-O1 AST+peephole).");

        available.put(BenchmarkConfigId.D, accelerationSupported);
        notes.put(BenchmarkConfigId.D, "Unavailable: compilation acceleration is not available alongside -O1.");

        return new CapabilityStatus(
                true,
                true,
                true,
                tacSupported,
                graphSupported,
                optimizationO1Supported,
                accelerationSupported,
                true,
                nativeTools.available(),
                nativeTools.summary(),
                available,
                notes);
    }

    public static boolean isCompilerFeatureImplemented(String capability) {
        return IMPLEMENTED_LANGUAGE_CAPABILITIES.contains(capability);
    }
}
