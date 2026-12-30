package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.ir.OptimizationLevel;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

/**
 * Verifies comprehensive cache isolation across source contents, source names, backends,
 * optimization levels, target architectures, assembly flags, valid/invalid programs, concurrent
 * compilation, invalidation, and accurate hit metrics.
 */
final class IntegratedCacheIsolationTest {

    private static final String BASE_SRC = "int x = 6;\nint y = x * 7;\n";

    @Test
    void isolatesAllRequestDimensionsAndPreservesDiagnosticsAndMetricsAccuracy() {
        CompilationCache cache = new CompilationCache(64);
        CompilerPipeline pipeline = new CompilerPipeline(cache);

        // 1-6: Source content, source name, backend, opt level, target architecture, generateAssembly
        CompilationRequest validDefO0 = new CompilationRequest(
                "A.java", BASE_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false);
        CompilationRequest diffContent = new CompilationRequest(
                "A.java", BASE_SRC + "int z = 1;\n", true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false);
        CompilationRequest diffName = new CompilationRequest(
                "B.java", BASE_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false);
        CompilationRequest tacO0 = new CompilationRequest(
                "A.java", BASE_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, true);
        CompilationRequest defO1 = new CompilationRequest(
                "A.java", BASE_SRC, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, false);
        CompilationRequest noAsm = new CompilationRequest(
                "A.java", BASE_SRC, false, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false);
        CompilationRequest badTarget = new CompilationRequest(
                "A.java", BASE_SRC, true, "arm64-linux", OptimizationLevel.NONE, false);
        CompilationRequest invalidProg = new CompilationRequest(
                "Err.java", "int bad = missing;\n", true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false);

        List<CompilationRequest> distinctRequests = List.of(
                validDefO0, diffContent, diffName, tacO0, defO1, noAsm, badTarget, invalidProg);

        List<CompilationResult> firstPass = new ArrayList<>();
        for (CompilationRequest req : distinctRequests) {
            CompilationResult res = pipeline.compile(req);
            assertEquals(CacheStatus.MISS, res.accelerationMetrics().orElseThrow().cacheStatus());
            firstPass.add(res);
        }
        assertEquals(distinctRequests.size(), cache.size());

        // Second pass must HIT every distinct key with identical artifacts & diagnostics,
        // and must NOT report unexecuted compilation stages as executed.
        for (int i = 0; i < distinctRequests.size(); i++) {
            CompilationRequest req = distinctRequests.get(i);
            CompilationResult first = firstPass.get(i);
            CompilationResult hit = pipeline.compile(req);
            CompilationMetrics hm = hit.accelerationMetrics().orElseThrow();

            assertEquals(CacheStatus.HIT, hm.cacheStatus());
            assertTrue(hm.stageNanos().isEmpty(), "Cache hit must not report compilation stages as executed");
            assertTrue(hm.originalTotalNanos() > 0, "Cache hit must preserve originalTotalNanos");
            assertEquals(first.success(), hit.success());
            assertEquals(first.failedStage(), hit.failedStage());
            assertEquals(first.diagnostics(), hit.diagnostics());
            assertEquals(first.assembly(), hit.assembly());
            assertEquals(first.tacProgram(), hit.tacProgram());
            assertEquals(first.controlFlowGraph(), hit.controlFlowGraph());
        }

        // Verify noAsm vs validDefO0 isolation & invalidProg diagnostics preserved
        assertTrue(firstPass.get(5).assembly().isEmpty());
        assertFalse(firstPass.get(6).success());
        assertEquals(CompilationStage.CODE_GENERATION, firstPass.get(6).failedStage().orElseThrow());
        assertFalse(firstPass.get(7).success());
        assertEquals(CompilationStage.SEMANTIC_ANALYSIS, firstPass.get(7).failedStage().orElseThrow());

        // Cache invalidation
        cache.clear();
        assertEquals(0, cache.size());
        assertEquals(CacheStatus.MISS, pipeline.compile(validDefO0).accelerationMetrics().orElseThrow().cacheStatus());
        assertNotEquals("", firstPass.get(0).assembly().orElseThrow());
    }

    @Test
    void supportsConcurrentCompilationSafelyWithExactResultConsistency() throws Exception {
        CompilationCache cache = new CompilationCache(64);
        CompilerPipeline pipeline = new CompilerPipeline(cache);
        List<CompilationRequest> matrix = List.of(
                new CompilationRequest("C1.java", "int a = 3;\nint b = a + 4;", true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false),
                new CompilationRequest("C1.java", "int a = 3;\nint b = a + 4;", true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true),
                new CompilationRequest("C2.java", "boolean ok = true;\nif (ok) { ok = false; }", true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false),
                new CompilationRequest("C3.java", "int x = missingVar;", true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false)
        );

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<CompilationResult>> tasks = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                CompilationRequest req = matrix.get(i % matrix.size());
                tasks.add(() -> pipeline.compile(req));
            }
            List<Future<CompilationResult>> futures = pool.invokeAll(tasks);
            CompilationResult[] canonical = new CompilationResult[matrix.size()];
            for (int i = 0; i < futures.size(); i++) {
                CompilationResult r = futures.get(i).get(10, TimeUnit.SECONDS);
                int idx = i % matrix.size();
                if (canonical[idx] == null) {
                    canonical[idx] = r;
                } else {
                    assertEquals(canonical[idx].success(), r.success());
                    assertEquals(canonical[idx].assembly(), r.assembly());
                    assertEquals(canonical[idx].diagnostics(), r.diagnostics());
                }
            }
            assertEquals(matrix.size(), cache.size());
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
