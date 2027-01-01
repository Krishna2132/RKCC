package rkcc.benchmark;

import java.nio.charset.StandardCharsets;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.integration.CompilationRequest;
import rkcc.compiler.integration.CompilationResult;
import rkcc.compiler.integration.CompilerMetrics;
import rkcc.compiler.integration.CompilerPipeline;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

/**
 * Measures individual compiler stages in-process using the unified {@link CompilerPipeline},
 * {@link CompilationRequest}, {@link CompilationResult}, and {@link CompilationCache}.
 */
public final class InProcessJavaCompilerAdapter implements CompilerAdapter {

    @Override
    public CompileExecutionResult compileTimed(GeneratedProgram program, BenchmarkConfigId config) {
        return compileTimed(program, config, config.defaultCachePolicy());
    }

    public CompileExecutionResult compileTimed(
            GeneratedProgram program,
            BenchmarkConfigId config,
            CachePolicy cachePolicy) {
        CachePolicy effectivePolicy = cachePolicy == null ? CachePolicy.DISABLED : cachePolicy;
        CompilationRequest request = new CompilationRequest(
                program.sourceName(),
                program.sourceCode(),
                true,
                X86AssemblyGenerator.TARGET_NAME,
                config.optimizationLevel(),
                config.useTacBackend());

        CompilerPipeline pipeline;
        if (effectivePolicy == CachePolicy.DISABLED) {
            pipeline = new CompilerPipeline();
        } else {
            CompilationCache cache = new CompilationCache();
            pipeline = new CompilerPipeline(cache);
            if (effectivePolicy == CachePolicy.HIT) {
                pipeline.compile(request);
            }
        }

        long wallStart = System.nanoTime();
        CompilationResult result = pipeline.compile(request);
        long wallTotal = System.nanoTime() - wallStart;

        CompilationMetrics accel = result.accelerationMetrics().orElse(null);
        CompilerMetrics cm = result.metrics().orElse(null);

        Long lexerNs = accel != null ? toNullableNanos(accel.lexNanos()) : null;
        Long parserNs = accel != null ? toNullableNanos(accel.parseNanos()) : null;
        Long semanticNs = accel != null ? toNullableNanos(accel.semanticNanos()) : null;
        Long tacNs = accel != null ? toNullableNanos(accel.tacGenNanos()) : null;
        Long graphNs = accel != null ? sumNullableNanos(accel.cfgGenNanos(), accel.depGraphNanos()) : null;
        Long optNs = accel != null ? sumNullableNanos(accel.semanticOptNanos(), accel.tacOptNanos()) : null;
        Long codegenNs = accel != null ? toNullableNanos(accel.codegenNanos()) : null;
        Long compileTotalNs = accel != null && accel.totalNanos() > 0 ? accel.totalNanos() : wallTotal;

        if (accel != null && accel.cacheStatus() == CacheStatus.HIT) {
            lexerNs = null;
            parserNs = null;
            semanticNs = null;
            tacNs = null;
            graphNs = null;
            optNs = null;
            codegenNs = null;
        }

        TimingMetrics timings = new TimingMetrics(
                lexerNs, parserNs, semanticNs, tacNs, graphNs, optNs, codegenNs,
                compileTotalNs, null, null, null, null);

        Integer tokenCount = result.tokens() != null ? result.tokens().size() : null;
        Integer astCount = null;
        Integer tacBefore = cm != null ? cm.tacInstructionCountBeforeOpt()
                : result.tacProgram().map(t -> t.instructions().size()).orElse(null);
        Integer tacAfter = cm != null && cm.tacInstructionCountAfterOpt() != null
                ? cm.tacInstructionCountAfterOpt()
                : result.optimizedTacProgram().map(t -> t.instructions().size()).orElse(tacBefore);
        Integer tempCount = cm != null ? cm.temporaryVariableCount() : null;
        Integer graphNodes = cm != null && cm.cfgNodeCount() != null
                ? cm.cfgNodeCount()
                : result.controlFlowGraph().map(g -> g.blocks().size()).orElse(null);
        Integer graphEdges = cm != null && cm.cfgEdgeCount() != null
                ? cm.cfgEdgeCount()
                : result.controlFlowGraph().map(g -> g.edges().size()).orElse(null);
        String asm = result.assembly().orElse(null);
        Long asmBytes = asm != null ? (long) asm.getBytes(StandardCharsets.UTF_8).length : null;
        Integer asmInstrCount = asm != null ? countNasmInstructions(asm) : null;

        StructuralMetrics structural = new StructuralMetrics(
                program.statementCount(),
                tokenCount,
                astCount,
                tacBefore,
                tacAfter,
                tempCount,
                graphNodes,
                graphEdges,
                asmBytes,
                asmInstrCount,
                null,
                null);

        String errorMessage = null;
        if (!result.success()) {
            errorMessage = result.diagnostics().stream()
                    .findFirst()
                    .map(d -> d.message())
                    .orElse("Compilation failed");
        }

        return new CompileExecutionResult(
                result.success(),
                result.failedStage().orElse(null),
                asm,
                null,
                result.diagnostics(),
                timings,
                structural,
                errorMessage);
    }

    private static Long toNullableNanos(long nanos) {
        return nanos > 0 ? nanos : null;
    }

    private static Long sumNullableNanos(long a, long b) {
        long sum = 0;
        boolean any = false;
        if (a > 0) {
            sum += a;
            any = true;
        }
        if (b > 0) {
            sum += b;
            any = true;
        }
        return any ? sum : null;
    }

    public static int countNasmInstructions(String asm) {
        if (asm == null || asm.isBlank()) {
            return 0;
        }
        int count = 0;
        for (String line : asm.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()
                    && !trimmed.startsWith(";")
                    && !trimmed.startsWith("section ")
                    && !trimmed.startsWith("global ")
                    && !trimmed.startsWith("extern ")
                    && !trimmed.endsWith(":")) {
                count++;
            }
        }
        return count;
    }
}
