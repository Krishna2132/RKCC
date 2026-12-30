package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.diagnostics.DiagnosticCode;
import rkcc.compiler.ir.AstToTacGenerator;
import rkcc.compiler.ir.OptimizationLevel;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.parser.BooleanTypeParser;

/**
 * Combined regression verification across PR #10 (phase architecture), PR #11 (boolean,
 * relational/logical operators, structured control flow, ++/--), PR #15 (TAC, CFG, DependencyGraph,
 * -O1), and PR #16 (CompilationCache and nanosecond metrics).
 */
final class CombinedCompilerIntegrationRegressionTest {

    private static final String CONTROL_FLOW_SOURCE = """
            boolean enabled = true;
            int sum = 0;
            for (int i = 0; i < 6; i++) {
                if (i == 1) {
                    continue;
                }
                if (enabled && i == 4) {
                    break;
                }
                sum = sum + i;
            }
            """;

    private static final String NUMERIC_SOURCE = """
            int a = 12;
            int b = (a << 2) + 5;
            double x = 1.5;
            double y = x * 4.0 - 0.5;
            """;

    @Test
    void phaseArchitectureBooleanTypeAndCacheWorkTogetherWithoutBreakingControlFlow() {
        CompilationCache cache = new CompilationCache(32);
        CompilerPipeline pipeline = new CompilerPipeline(cache);

        // PR #10 phase getters & BooleanTypeParser registration
        assertNotNull(pipeline.getLexicalPhase());
        assertNotNull(pipeline.getSyntaxPhase());
        assertNotNull(pipeline.getSemanticPhase());
        assertNotNull(pipeline.getCodeGenerationPhase());
        assertTrue(pipeline.getTypeRegistry().resolve("boolean").orElseThrow() instanceof BooleanTypeParser);

        // PR #11 + PR #16 + Phase III: default backend (-O0) compiles control flow, populates TAC/CFG & cache
        CompilationRequest defaultO0 = new CompilationRequest(
                "ControlFlow.java", CONTROL_FLOW_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.NONE, false);
        CompilationResult miss = pipeline.compile(defaultO0);
        assertTrue(miss.success(), miss.formatDiagnostics(CONTROL_FLOW_SOURCE));
        assertTrue(miss.assembly().isPresent());
        assertTrue(miss.assembly().get().contains(".L_for_condition"));
        assertTrue(miss.tacProgram().isPresent(), "Control-flow program should now generate TAC and graphs");
        assertTrue(miss.controlFlowGraph().orElseThrow().hasLoops());
        assertEquals(CacheStatus.MISS, miss.accelerationMetrics().orElseThrow().cacheStatus());

        CompilationResult hit = pipeline.compile(defaultO0);
        assertTrue(hit.success());
        assertEquals(CacheStatus.HIT, hit.accelerationMetrics().orElseThrow().cacheStatus());
        assertEquals(miss.assembly().orElseThrow(), hit.assembly().orElseThrow());

        // Default -O1 also succeeds alongside TAC -O0 and TAC -O1 with independent cache keys
        CompilationRequest defaultO1 = new CompilationRequest(
                "ControlFlow.java", CONTROL_FLOW_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.STANDARD, false);
        CompilationResult o1Result = pipeline.compile(defaultO1);
        assertTrue(o1Result.success(), o1Result.formatDiagnostics(CONTROL_FLOW_SOURCE));
        assertEquals(CacheStatus.MISS, o1Result.accelerationMetrics().orElseThrow().cacheStatus());

        CompilationRequest tacO0Req = new CompilationRequest(
                "ControlFlow.java", CONTROL_FLOW_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.NONE, true);
        CompilationResult tacO0 = pipeline.compile(tacO0Req);
        assertTrue(tacO0.success(), tacO0.formatDiagnostics(CONTROL_FLOW_SOURCE));
        assertTrue(tacO0.assembly().orElseThrow().contains("__tac_lbl_for_cond"));
        assertEquals(CacheStatus.MISS, tacO0.accelerationMetrics().orElseThrow().cacheStatus());

        CompilationRequest tacO1Req = new CompilationRequest(
                "ControlFlow.java", CONTROL_FLOW_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.STANDARD, true);
        CompilationResult tacO1 = pipeline.compile(tacO1Req);
        assertTrue(tacO1.success(), tacO1.formatDiagnostics(CONTROL_FLOW_SOURCE));
        assertTrue(tacO1.optimizedTacProgram().isPresent());
        assertEquals(CacheStatus.MISS, tacO1.accelerationMetrics().orElseThrow().cacheStatus());
    }

    @Test
    void straightLineNumericProgramsStillProduceTacGraphsAndFourConfigCacheIsolation() {
        CompilationCache cache = new CompilationCache(32);
        CompilerPipeline pipeline = new CompilerPipeline(cache);

        CompilationResult defO0 = pipeline.compile(new CompilationRequest(
                "Numeric.java", NUMERIC_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.NONE, false));
        CompilationResult tacO1 = pipeline.compile(new CompilationRequest(
                "Numeric.java", NUMERIC_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.STANDARD, true));

        assertTrue(defO0.success(), defO0.formatDiagnostics(NUMERIC_SOURCE));
        assertTrue(tacO1.success(), tacO1.formatDiagnostics(NUMERIC_SOURCE));
        assertTrue(AstToTacGenerator.supports(defO0.semanticNode().orElseThrow()));
        assertTrue(defO0.tacProgram().isPresent());
        assertTrue(defO0.controlFlowGraph().isPresent());
        assertTrue(defO0.dependencyGraph().isPresent());
        assertTrue(defO0.callGraph().isPresent());
        assertTrue(tacO1.optimizedTacProgram().isPresent());
        assertEquals(CacheStatus.MISS, defO0.accelerationMetrics().orElseThrow().cacheStatus());
        assertEquals(CacheStatus.MISS, tacO1.accelerationMetrics().orElseThrow().cacheStatus());

        CompilationResult tacO1Hit = pipeline.compile(new CompilationRequest(
                "Numeric.java", NUMERIC_SOURCE, true, X86AssemblyGenerator.TARGET_NAME,
                OptimizationLevel.STANDARD, true));
        assertEquals(CacheStatus.HIT, tacO1Hit.accelerationMetrics().orElseThrow().cacheStatus());
        assertEquals(2L, cache.stats().misses());
        assertEquals(1L, cache.stats().hits());
    }
}
