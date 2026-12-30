package rkcc.compiler.differential;

import java.time.Duration;
import java.util.Objects;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionException;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.ProcessExecutionResult;
import rkcc.compiler.codegen.TacAssemblyGenerator;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.integration.CompilationResult;
import rkcc.compiler.integration.CompilerPipeline;
import rkcc.compiler.ir.TacProgram;
import rkcc.compiler.semantic.OptimizationLevel;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticAstOptimizer;

/**
 * Compiles a {@link DifferentialTestCase} under one {@link CompilerConfiguration}
 * and executes the generated ELF64 program natively when the Linux toolchain is available.
 */
public final class RkccNativeExecutor {

    private static final Duration TOOL_TIMEOUT = Duration.ofSeconds(15);

    private final CompilerPipeline pipeline;
    private final ToolchainAvailability toolchain;
    private final NativeExecutionService executionService;
    private final X86AssemblyGenerator x86Generator = new X86AssemblyGenerator();
    private final TacAssemblyGenerator tacGenerator = new TacAssemblyGenerator();
    private final SemanticAstOptimizer astOptimizer = new SemanticAstOptimizer();

    public RkccNativeExecutor() {
        this(new CompilerPipeline(), new NativeExecutionService());
    }

    public RkccNativeExecutor(CompilerPipeline pipeline, NativeExecutionService executionService) {
        this(pipeline,
                Objects.requireNonNull(executionService, "executionService must not be null").getAvailability(),
                executionService);
    }

    public RkccNativeExecutor(CompilerPipeline pipeline, ToolchainAvailability toolchain) {
        this(pipeline, toolchain, new NativeExecutionService());
    }

    public RkccNativeExecutor(
            CompilerPipeline pipeline,
            ToolchainAvailability toolchain,
            NativeExecutionService executionService) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline must not be null");
        this.toolchain = Objects.requireNonNull(toolchain, "toolchain must not be null");
        this.executionService = Objects.requireNonNull(executionService, "executionService must not be null");
    }

    public BackendExecutionRecord compileAndExecute(
            DifferentialTestCase testCase,
            CompilerConfiguration config) {
        Objects.requireNonNull(testCase, "testCase must not be null");
        Objects.requireNonNull(config, "config must not be null");

        String sourceName = sanitizeProgramName(testCase.id() + "_" + config.name()) + ".java";
        CompilationResult compiled = pipeline.compile(config.toCompilationRequest(sourceName, testCase.source()));
        String diagSummary = compiled.diagnostics().isEmpty()
                ? ""
                : compiled.formatDiagnostics(testCase.source());

        if (!compiled.success() || compiled.assembly().isEmpty()) {
            return new BackendExecutionRecord(
                    config,
                    DifferentialStatus.COMPILATION_FAILURE,
                    false,
                    diagSummary,
                    "",
                    false,
                    false,
                    false,
                    null,
                    "",
                    "",
                    false,
                    "RKCC compilation failed for " + config.displayName());
        }

        String assembly = testCase.rawBitsFloatingComparison()
                ? generateRawBitsAssembly(compiled, config)
                : compiled.assembly().orElseThrow();

        boolean requiresLibcMath = testCase.usesFloatingPoint() || assembly.contains("extern printf");
        if (!toolchain.available() || (requiresLibcMath && !toolchain.supportsLibcMath())) {
            String reason = !toolchain.available()
                    ? "Native toolchain unavailable: " + toolchain.summary()
                    : "gcc/libm unavailable for floating-point/raw-bits program: " + toolchain.summary();
            return new BackendExecutionRecord(
                    config,
                    DifferentialStatus.ENVIRONMENT_UNAVAILABLE,
                    true,
                    diagSummary,
                    assembly,
                    false,
                    false,
                    false,
                    null,
                    "",
                    "",
                    false,
                    reason);
        }

        String programName = sanitizeProgramName(testCase.id() + "_" + config.name());
        AssemblyExecutionRequest request = new AssemblyExecutionRequest(
                programName,
                assembly,
                TOOL_TIMEOUT,
                testCase.timeout());

        AssemblyExecutionResult nativeResult;
        try {
            nativeResult = executionService.execute(request);
        } catch (NativeExecutionException ex) {
            return new BackendExecutionRecord(
                    config,
                    DifferentialStatus.NATIVE_TOOLCHAIN_FAILURE,
                    true,
                    diagSummary,
                    assembly,
                    false,
                    false,
                    false,
                    null,
                    "",
                    "",
                    false,
                    ex.getMessage());
        }

        if (!nativeResult.assembled()) {
            boolean timedOut = nativeResult.assembleResult().map(ProcessExecutionResult::timedOut).orElse(false);
            String toolErr = nativeResult.assembleResult().map(ProcessExecutionResult::stderr).orElse("");
            return new BackendExecutionRecord(
                    config,
                    timedOut ? DifferentialStatus.TIMEOUT : DifferentialStatus.NATIVE_TOOLCHAIN_FAILURE,
                    true,
                    diagSummary,
                    assembly,
                    false,
                    false,
                    false,
                    null,
                    "",
                    toolErr,
                    timedOut,
                    "NASM assembly failed for " + config.displayName() + ": " + toolErr);
        }

        if (!nativeResult.linked()) {
            boolean timedOut = nativeResult.linkResult().map(ProcessExecutionResult::timedOut).orElse(false);
            String toolErr = nativeResult.linkResult().map(ProcessExecutionResult::stderr).orElse("");
            return new BackendExecutionRecord(
                    config,
                    timedOut ? DifferentialStatus.TIMEOUT : DifferentialStatus.NATIVE_TOOLCHAIN_FAILURE,
                    true,
                    diagSummary,
                    assembly,
                    true,
                    false,
                    false,
                    null,
                    "",
                    toolErr,
                    timedOut,
                    "Native linking failed for " + config.displayName() + ": " + toolErr);
        }

        boolean timedOut = nativeResult.runResult().map(ProcessExecutionResult::timedOut).orElse(false);
        if (timedOut) {
            return new BackendExecutionRecord(
                    config,
                    DifferentialStatus.TIMEOUT,
                    true,
                    diagSummary,
                    assembly,
                    true,
                    true,
                    false,
                    nativeResult.exitCode(),
                    nativeResult.stdout(),
                    nativeResult.stderr(),
                    true,
                    "Native binary execution timed out after " + testCase.timeout());
        }

        if (!nativeResult.executed()) {
            return new BackendExecutionRecord(
                    config,
                    DifferentialStatus.EXECUTION_FAILURE,
                    true,
                    diagSummary,
                    assembly,
                    true,
                    true,
                    false,
                    nativeResult.exitCode(),
                    nativeResult.stdout(),
                    nativeResult.stderr(),
                    false,
                    "Native binary did not execute");
        }

        return new BackendExecutionRecord(
                config,
                DifferentialStatus.NOT_RUN,
                true,
                diagSummary,
                assembly,
                true,
                true,
                true,
                nativeResult.exitCode(),
                nativeResult.stdout(),
                nativeResult.stderr(),
                false,
                "Executed; awaiting comparison against JVM reference");
    }

    private String generateRawBitsAssembly(CompilationResult compiled, CompilerConfiguration config) {
        if (config.useTacBackend()) {
            TacProgram tac = config.optimizationLevel().isEnabled()
                    ? compiled.optimizedTacProgram().orElseGet(() -> compiled.tacProgram().orElseThrow())
                    : compiled.tacProgram().orElseThrow();
            return tacGenerator.generate(
                    tac,
                    X86AssemblyGenerator.OutputMode.RAW_BITS,
                    config.optimizationLevel());
        }
        SemanticAnalysisResult semantic = compiled.semanticResult().orElseThrow();
        if (config.optimizationLevel().isEnabled()) {
            SemanticAstOptimizer.OptimizedProgram optimized = astOptimizer.optimize(
                    compiled.semanticNode().orElseThrow(),
                    semantic.typedAst());
            SemanticAnalysisResult optimizedAnalysis = new SemanticAnalysisResult(
                    optimized.typedAst(),
                    semantic.visibleSymbols(),
                    semantic.diagnostics());
            return x86Generator.generate(
                    optimized.program(),
                    optimizedAnalysis,
                    X86AssemblyGenerator.OutputMode.RAW_BITS,
                    OptimizationLevel.STANDARD);
        }
        return x86Generator.generate(
                compiled.semanticNode().orElseThrow(),
                semantic,
                X86AssemblyGenerator.OutputMode.RAW_BITS,
                OptimizationLevel.NONE);
    }

    static String sanitizeProgramName(String raw) {
        String clean = raw.replaceAll("[^A-Za-z0-9_-]", "_");
        if (clean.isEmpty()) {
            return "program";
        }
        return clean.length() > 64 ? clean.substring(0, 64) : clean;
    }
}
