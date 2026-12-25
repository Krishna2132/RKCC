package rkcc.compiler.differential;

import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.integration.CompilationRequest;
import rkcc.compiler.ir.OptimizationLevel;

/**
 * The four supported RKCC compiler backend and optimization configurations
 * evaluated independently by differential verification and benchmarking.
 */
public enum CompilerConfiguration {
    DEFAULT_O0(false, OptimizationLevel.NONE, "Default backend (-O0)"),
    DEFAULT_O1(false, OptimizationLevel.STANDARD, "Default backend (-O1)"),
    TAC_O0(true, OptimizationLevel.NONE, "TAC backend (-O0)"),
    TAC_O1(true, OptimizationLevel.STANDARD, "TAC backend (-O1)");

    private final boolean useTacBackend;
    private final OptimizationLevel optimizationLevel;
    private final String displayName;

    CompilerConfiguration(
            boolean useTacBackend,
            OptimizationLevel optimizationLevel,
            String displayName) {
        this.useTacBackend = useTacBackend;
        this.optimizationLevel = optimizationLevel;
        this.displayName = displayName;
    }

    public boolean useTacBackend() {
        return useTacBackend;
    }

    public OptimizationLevel optimizationLevel() {
        return optimizationLevel;
    }

    public String displayName() {
        return displayName;
    }

    public CompilationRequest toCompilationRequest(String sourceName, String sourceCode) {
        return new CompilationRequest(
                sourceName,
                sourceCode,
                true,
                X86AssemblyGenerator.TARGET_NAME,
                optimizationLevel,
                useTacBackend);
    }
}
