package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.ir.OptimizationLevel;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

/**
 * Reproduces and guards against RKCC-BUG-002:
 * - Default -O1 must exclude SemanticAstOptimizer duration from assemblyGenerationTimeNanos
 * - CompilerMetrics.optimizationTimeNanos must reflect executed AST + TAC optimization work
 * - Control-flow Default -O1 must report optimizationTimeNanos while keeping TAC/CFG/DepGraph null
 * - Cache HITs must not report compilation stages as newly executed
 */
final class OptimizationStageMetricsRegressionTest {

    private static final String NUMERIC_SRC = """
            int a = 12;
            int b = a * 4 + 8;
            int dead = 99 * 3;
            int c = b - (a + 1);
            """;

    private static final String CONTROL_FLOW_SRC = """
            boolean enabled = true;
            int sum = 0;
            for (int i = 0; i < 4; i++) {
                if (enabled) {
                    sum = sum + i;
                }
            }
            """;

    @Test
    void optimizationAndCodegenStageMetricsMatchExecutedStagesAcrossAllFourConfigs() {
        CompilationCache cache = new CompilationCache(16);
        CompilerPipeline pipeline = new CompilerPipeline(cache);

        // 1. DEFAULT_O0: no optimization stages executed
        CompilationResult def0 = pipeline.compile(new CompilationRequest(
                "num.java", NUMERIC_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false));
        assertTrue(def0.success());
        CompilerMetrics cmDef0 = def0.metrics().orElseThrow();
        CompilationMetrics amDef0 = def0.accelerationMetrics().orElseThrow();
        assertNull(cmDef0.optimizationTimeNanos());
        assertEquals(CompilationMetrics.NOT_MEASURED, amDef0.tacOptNanos());
        assertEquals(CompilationMetrics.NOT_MEASURED, amDef0.semanticOptNanos());
        assertEquals(amDef0.codegenNanos(), cmDef0.assemblyGenerationTimeNanos());

        // 2. DEFAULT_O1: assemblyGenerationTimeNanos must exclude SemanticAstOptimizer,
        // and optimizationTimeNanos must equal actual executed optimization (tacOpt + semanticOpt)
        CompilationResult def1 = pipeline.compile(new CompilationRequest(
                "num.java", NUMERIC_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, false));
        assertTrue(def1.success());
        CompilerMetrics cmDef1 = def1.metrics().orElseThrow();
        CompilationMetrics amDef1 = def1.accelerationMetrics().orElseThrow();
        assertTrue(amDef1.tacOptNanos() >= 0);
        assertTrue(amDef1.semanticOptNanos() >= 0);
        assertEquals(amDef1.codegenNanos(), cmDef1.assemblyGenerationTimeNanos(),
                "RKCC-BUG-002: CompilerMetrics.assemblyGenerationTimeNanos must exclude SemanticAstOptimizer");
        assertEquals(amDef1.tacOptNanos() + amDef1.semanticOptNanos(), cmDef1.optimizationTimeNanos(),
                "RKCC-BUG-002: optimizationTimeNanos must include both TAC and AST optimization durations");

        // 3. TAC_O0 & TAC_O1: SemanticAstOptimizer must NOT run
        CompilationResult tac0 = pipeline.compile(new CompilationRequest(
                "num.java", NUMERIC_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, true));
        assertNull(tac0.metrics().orElseThrow().optimizationTimeNanos());
        assertEquals(CompilationMetrics.NOT_MEASURED, tac0.accelerationMetrics().orElseThrow().semanticOptNanos());
        assertEquals(tac0.accelerationMetrics().orElseThrow().codegenNanos(),
                tac0.metrics().orElseThrow().assemblyGenerationTimeNanos());

        CompilationResult tac1 = pipeline.compile(new CompilationRequest(
                "num.java", NUMERIC_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true));
        CompilerMetrics cmTac1 = tac1.metrics().orElseThrow();
        CompilationMetrics amTac1 = tac1.accelerationMetrics().orElseThrow();
        assertEquals(CompilationMetrics.NOT_MEASURED, amTac1.semanticOptNanos());
        assertEquals(amTac1.tacOptNanos(), cmTac1.optimizationTimeNanos());
        assertEquals(amTac1.codegenNanos(), cmTac1.assemblyGenerationTimeNanos());

        // 4. Control-flow DEFAULT_O1 & TAC_O1: full TAC, CFG, DepGraph, and optimizer metrics are reported accurately
        CompilationResult cf1 = pipeline.compile(new CompilationRequest(
                "cf.java", CONTROL_FLOW_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, false));
        assertTrue(cf1.success());
        CompilerMetrics cmCf1 = cf1.metrics().orElseThrow();
        CompilationMetrics amCf1 = cf1.accelerationMetrics().orElseThrow();
        assertNotNull(cmCf1.tacGenerationTimeNanos());
        assertNotNull(cmCf1.dependencyGraphTimeNanos());
        assertNotNull(cmCf1.cfgGenerationTimeNanos());
        assertNotNull(cmCf1.optimizationTimeNanos(),
                "RKCC-BUG-002: control-flow DEFAULT_O1 must report optimization stage duration");
        assertEquals(amCf1.tacOptNanos() + amCf1.semanticOptNanos(), cmCf1.optimizationTimeNanos());
        assertEquals(amCf1.codegenNanos(), cmCf1.assemblyGenerationTimeNanos());

        CompilationResult cfTac1 = pipeline.compile(new CompilationRequest(
                "cf.java", CONTROL_FLOW_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true));
        assertTrue(cfTac1.success());
        CompilerMetrics cmCfTac1 = cfTac1.metrics().orElseThrow();
        CompilationMetrics amCfTac1 = cfTac1.accelerationMetrics().orElseThrow();
        assertNotNull(cmCfTac1.tacGenerationTimeNanos());
        assertNotNull(cmCfTac1.cfgGenerationTimeNanos());
        assertEquals(CompilationMetrics.NOT_MEASURED, amCfTac1.semanticOptNanos());
        assertEquals(amCfTac1.tacOptNanos(), cmCfTac1.optimizationTimeNanos());
        assertEquals(amCfTac1.codegenNanos(), cmCfTac1.assemblyGenerationTimeNanos());

        // 5. Cache HIT: must not report compilation stages as executed, while preserving original total & lookup durations
        CompilationResult cf1Hit = pipeline.compile(new CompilationRequest(
                "cf.java", CONTROL_FLOW_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, false));
        CompilationMetrics amHit = cf1Hit.accelerationMetrics().orElseThrow();
        assertEquals(CacheStatus.HIT, amHit.cacheStatus());
        assertTrue(amHit.stageNanos().isEmpty());
        assertTrue(amHit.originalTotalNanos() > 0 && amHit.originalTotalNanos() <= amCf1.totalNanos());
        assertTrue(amHit.cacheLookupNanos() >= 0);
    }
}
