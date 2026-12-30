package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

class CompilerPipelineMetricsAndCacheTest {

    private static final long NOT = CompilationMetrics.NOT_MEASURED;

    private static String example(String file) throws IOException {
        return Files.readString(Path.of("examples", file));
    }

    // ------------------------------------------------------------------ stage timing

    @Test
    void everyStageIsTimedOnASuccessfulCompile() throws IOException {
        CompilationResult r = new CompilerPipeline().compile("e.java", example("01_basic_arithmetic.java"));
        assertTrue(r.success());
        CompilationMetrics m = r.accelerationMetrics().orElseThrow();
        assertEquals(CacheStatus.NOT_USED, m.cacheStatus());
        assertTrue(m.lexNanos() > 0 && m.parseNanos() > 0 && m.astFormatNanos() > 0 && m.semanticNanos() > 0 && m.codegenNanos() > 0, m.toJson());
        assertTrue(m.totalNanos() >= m.frontendNanos(), "total wall time covers the stages: " + m.toJson());
        assertEquals(NOT, m.nativeAssembleNanos(), "native stages belong to NativeExecutionService");
        assertEquals(NOT, m.originalTotalNanos());
    }

    @Test
    void stagesAfterASyntaxFailureAreNotMeasuredButTheFailingStageIs() throws IOException {
        CompilationResult r = new CompilerPipeline().compile("bad.java", example("05_invalid_syntax.java"));
        assertFalse(r.success());
        CompilationMetrics m = r.accelerationMetrics().orElseThrow();
        assertTrue(m.lexNanos() > 0, m.toJson());
        assertTrue(m.parseNanos() > 0, "the parser ran (and failed): " + m.toJson());
        assertEquals(NOT, m.semanticNanos());
        assertEquals(NOT, m.codegenNanos());
    }

    @Test
    void codegenIsNotMeasuredAfterASemanticFailure() throws IOException {
        CompilationResult r = new CompilerPipeline().compile("sem.java", example("04_invalid_semantic.java"));
        assertFalse(r.success());
        CompilationMetrics m = r.accelerationMetrics().orElseThrow();
        assertTrue(m.semanticNanos() > 0, m.toJson());
        assertEquals(NOT, m.codegenNanos());
    }

    @Test
    void codegenIsNotMeasuredWhenAssemblyWasNotRequested() {
        CompilationRequest base = CompilationRequest.of("n.java", "int a = 1;");
        CompilationResult r = new CompilerPipeline().compile(
                new CompilationRequest(base.sourceName(), base.sourceCode(), false, base.targetArchitecture()));
        assertTrue(r.success());
        assertEquals(NOT, r.accelerationMetrics().orElseThrow().codegenNanos());
        assertTrue(r.accelerationMetrics().orElseThrow().semanticNanos() > 0);
    }

    @Test
    void timingsAreRealisticInOrderOfMagnitude() throws IOException {
        CompilerPipeline pipeline = new CompilerPipeline();
        String source = example("11_floating_remainder_and_expressions.java");
        for (int i = 0; i < 200; i++) pipeline.compile("w.java", source);   // warm up
        CompilationMetrics m = pipeline.compile("w.java", source).accelerationMetrics().orElseThrow();
        assertTrue(m.totalNanos() < 50_000_000L, "a warm in-process compile of a small example is far below 50 ms: " + m.toTable());
    }

    // ------------------------------------------------------------------ cache behaviour

    @Test
    void secondIdenticalCompileIsACacheHitWithTheSameResult() throws IOException {
        CompilationCache cache = new CompilationCache();
        CompilerPipeline pipeline = new CompilerPipeline(cache);
        String source = example("02_integral_types.java");
        CompilationResult miss = pipeline.compile("c.java", source);
        CompilationResult hit = pipeline.compile("c.java", source);
        assertEquals(CacheStatus.MISS, miss.accelerationMetrics().orElseThrow().cacheStatus());
        assertEquals(CacheStatus.HIT, hit.accelerationMetrics().orElseThrow().cacheStatus());
        assertTrue(miss.accelerationMetrics().orElseThrow().lexNanos() > 0, "a miss still reports the stage timings of the compile it ran");
        assertEquals(NOT, hit.accelerationMetrics().orElseThrow().lexNanos(), "a hit ran no stage");
        assertTrue(hit.accelerationMetrics().orElseThrow().originalTotalNanos() > 0, "but remembers what the compile originally cost");
        assertEquals(miss, hit);
        assertSame(miss.assembly().orElseThrow(), hit.assembly().orElseThrow());
        assertEquals(1, cache.stats().hits());
        assertEquals(1, cache.stats().misses());
    }

    @Test
    void anyChangeToTheRequestIsAMiss() {
        CompilationCache cache = new CompilationCache();
        CompilerPipeline pipeline = new CompilerPipeline(cache);
        pipeline.compile("a.java", "int a = 1;");
        assertEquals(CacheStatus.MISS, pipeline.compile("a.java", "int a = 2;").accelerationMetrics().orElseThrow().cacheStatus(), "different source");
        assertEquals(CacheStatus.MISS, pipeline.compile("b.java", "int a = 1;").accelerationMetrics().orElseThrow().cacheStatus(), "different name");
        CompilationRequest r = CompilationRequest.of("a.java", "int a = 1;");
        assertEquals(CacheStatus.MISS, pipeline.compile(new CompilationRequest(r.sourceName(), r.sourceCode(), false,
                r.targetArchitecture())).accelerationMetrics().orElseThrow().cacheStatus(), "different options");
        assertEquals(CacheStatus.HIT, pipeline.compile("a.java", "int a = 1;").accelerationMetrics().orElseThrow().cacheStatus());
    }

    @Test
    void failedCompilationsAreCachedToo() throws IOException {
        CompilerPipeline pipeline = new CompilerPipeline(new CompilationCache());
        String source = example("05_invalid_syntax.java");
        CompilationResult first = pipeline.compile("bad.java", source);
        CompilationResult second = pipeline.compile("bad.java", source);
        assertFalse(first.success());
        assertEquals(CacheStatus.HIT, second.accelerationMetrics().orElseThrow().cacheStatus());
        assertEquals(first.diagnostics(), second.diagnostics());
        assertEquals(first.failedStage(), second.failedStage());
    }

    @Test
    void equalityIgnoresTimings() {
        CompilerPipeline pipeline = new CompilerPipeline();
        CompilationResult a = pipeline.compile("a.java", "int a = 1;");
        CompilationResult sameWithOtherMetrics = a.withAccelerationMetrics(CompilationMetrics.none());
        assertNotEquals(a.accelerationMetrics(), sameWithOtherMetrics.accelerationMetrics());
        assertEquals(a, sameWithOtherMetrics, "metrics are not part of equality");
        assertEquals(a.hashCode(), sameWithOtherMetrics.hashCode());
        assertNotEquals(a, pipeline.compile("a.java", "int a = 2;"));
        // two independent compiles produce identical output (they are not equals(): see CompilationAssertions)
        CompilationAssertions.assertSameOutput(a, pipeline.compile("a.java", "int a = 1;"), "independent compiles");
    }

    @Test
    void theOldElevenArgumentConstructorStillWorks() {
        CompilationResult r = new CompilationResult(true, "n.java", "x86_64-nasm-proposed", Optional.empty(), List.of(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("asm"), List.of());
        assertEquals(Optional.empty(), r.accelerationMetrics());
        assertEquals(Optional.empty(), r.metrics());
        assertEquals(CacheStatus.NOT_USED, r.accelerationMetrics().orElse(CompilationMetrics.none()).cacheStatus());
    }

    @Test
    void uncachedPipelineReportsNotUsed() {
        assertEquals(CacheStatus.NOT_USED, new CompilerPipeline().compile("a.java", "int a = 1;").accelerationMetrics().orElseThrow().cacheStatus());
    }

    @Test
    void warmUpNeverTouchesTheCacheAndMayBeCalledRepeatedly() {
        CompilationCache cache = new CompilationCache();
        CompilerPipeline pipeline = new CompilerPipeline(cache);
        pipeline.warmUp();
        pipeline.warmUp();
        assertEquals(0, cache.size());
        assertEquals(0, cache.stats().lookups());
        assertEquals(CacheStatus.MISS, pipeline.compile("a.java", "int a = 1;").accelerationMetrics().orElseThrow().cacheStatus());
    }

    @Test
    void aSharedCachedPipelineIsSafeUnderConcurrentUse() throws Exception {
        CompilationCache cache = new CompilationCache(8);
        CompilerPipeline cached = new CompilerPipeline(cache);
        CompilerPipeline reference = new CompilerPipeline();
        String[] sources = {"int a = 1;", "int b = (2 + 3) * 4;", "double d = 1.5 * 2.0;", "int x = ;", "long l = 5L << 3;", "float f = 1.5f;"};
        List<CompilationResult> expected = new ArrayList<>();
        for (String s : sources) expected.add(reference.compile("t.java", s));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < 400; i++) {
                        int k = i % sources.length;
                        CompilationAssertions.assertSameOutput(expected.get(k), cached.compile("t.java", sources[k]), sources[k]);
                    }
                }));
            }
            for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(8 * 400, cache.stats().lookups());
        assertTrue(cache.stats().hitRate() > 0.9, "6 distinct sources over 3200 lookups: " + cache.stats());
    }
}
