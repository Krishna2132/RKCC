package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.cache.CachedToolchainDetector;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.cache.NativeBuildCache;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ProcessExecutionResult;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

/**
 * Measures and prints cold versus warm versus cached compilation for every {@code examples/*.java}, and proves that cached
 * results are identical to uncached ones, byte for byte.
 *
 * <p>The printed numbers are the point of the test; the assertions are deliberately weak ("a cache hit is faster than
 * recompiling", never a fixed number of microseconds) so the test cannot become flaky on a slow or busy machine.
 */
class CompilationAccelerationBenchmarkTest {

    private static final int WARM_ITERATIONS = 300;
    private static final int HIT_ITERATIONS = 3_000;

    @TempDir
    Path tmp;

    private static List<Path> examples() throws IOException {
        try (Stream<Path> files = Files.list(Path.of("examples"))) {
            return files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().collect(Collectors.toList());
        }
    }

    private static double medianMicros(long[] nanos) {
        long[] copy = nanos.clone();
        Arrays.sort(copy);
        return copy[copy.length / 2] / 1_000.0;
    }

    private static double medianMillis(long[] nanos) {
        return medianMicros(nanos) / 1_000.0;
    }

    // ------------------------------------------------------------------ correctness: cached == uncached, byte for byte

    @Test
    void cachedResultsAreIdenticalToUncachedResultsByteForByte() throws IOException {
        List<Path> examples = examples();
        assertFalse(examples.isEmpty(), "examples/*.java must exist");
        for (Path file : examples) {
            String name = file.getFileName().toString();
            String source = Files.readString(file);

            CompilationResult uncached = new CompilerPipeline().compile(name, source);
            CompilerPipeline cachedPipeline = new CompilerPipeline(new CompilationCache());
            CompilationResult miss = cachedPipeline.compile(name, source);
            CompilationResult hit = cachedPipeline.compile(name, source);

            assertEquals(CacheStatus.NOT_USED, uncached.accelerationMetrics().orElseThrow().cacheStatus(), name);
            assertEquals(CacheStatus.MISS, miss.accelerationMetrics().orElseThrow().cacheStatus(), name);
            assertEquals(CacheStatus.HIT, hit.accelerationMetrics().orElseThrow().cacheStatus(), name);

            assertEquals(miss, hit, name + ": the hit is the very result the miss stored");
            for (CompilationResult cached : List.of(miss, hit)) {
                // every observable part of the output, including the generated assembly byte for byte
                CompilationAssertions.assertSameOutput(uncached, cached, name);
            }
            if (hit.assembly().isPresent()) {
                assertSame(miss.assembly().get(), hit.assembly().get(), name + ": a hit hands out the stored assembly itself");
            }
        }
    }

    @Test
    void invalidExamplesAreCachedTooAndStayInvalid() throws IOException {
        CompilerPipeline pipeline = new CompilerPipeline(new CompilationCache());
        int invalid = 0;
        for (Path file : examples()) {
            String name = file.getFileName().toString();
            if (!name.contains("invalid")) continue;
            String source = Files.readString(file);
            CompilationResult first = pipeline.compile(name, source);
            CompilationResult second = pipeline.compile(name, source);
            assertFalse(first.success(), name);
            assertEquals(CacheStatus.HIT, second.accelerationMetrics().orElseThrow().cacheStatus(), name);
            assertEquals(first.diagnostics(), second.diagnostics(), name);
            invalid++;
        }
        assertTrue(invalid >= 3, "expected the invalid_* examples to be present");
    }

    // ------------------------------------------------------------------ in-process compile: first call vs warm vs cache hit

    @Test
    void printsFirstCompileVersusWarmVersusCachedForEveryExample() throws IOException {
        System.out.println();
        System.out.println("=== In-process compilation: first compile vs warm vs cache hit (microseconds) ===");
        System.out.printf("%-44s %12s %14s %12s %9s%n", "example", "first (miss)", "warm uncached", "cache hit", "speed-up");
        List<Double> speedups = new ArrayList<>();
        CompilationMetrics lastMetrics = null;
        for (Path file : examples()) {
            String name = file.getFileName().toString();
            String source = Files.readString(file);

            CompilationCache cache = new CompilationCache();
            CompilerPipeline cached = new CompilerPipeline(cache);
            long t0 = System.nanoTime();
            CompilationResult first = cached.compile(name, source);
            long firstNanos = System.nanoTime() - t0;

            CompilerPipeline plain = new CompilerPipeline();
            for (int i = 0; i < WARM_ITERATIONS; i++) plain.compile(name, source);          // warm up the JIT
            long[] warm = new long[WARM_ITERATIONS];
            for (int i = 0; i < WARM_ITERATIONS; i++) {
                long s = System.nanoTime();
                plain.compile(name, source);
                warm[i] = System.nanoTime() - s;
            }
            for (int i = 0; i < HIT_ITERATIONS; i++) cached.compile(name, source);          // warm up the hit path
            long[] hits = new long[HIT_ITERATIONS];
            for (int i = 0; i < HIT_ITERATIONS; i++) {
                long s = System.nanoTime();
                CompilationResult r = cached.compile(name, source);
                hits[i] = System.nanoTime() - s;
                assertEquals(CacheStatus.HIT, r.accelerationMetrics().orElseThrow().cacheStatus());
            }
            double warmMicros = medianMicros(warm), hitMicros = medianMicros(hits);
            speedups.add(warmMicros / hitMicros);
            System.out.printf("%-44s %12.1f %14.1f %12.2f %8.0fx%n", name, firstNanos / 1_000.0, warmMicros, hitMicros, warmMicros / hitMicros);
            assertTrue(hitMicros < warmMicros, name + ": a cache hit must be faster than recompiling (" + hitMicros + " vs " + warmMicros + " us)");
            lastMetrics = first.accelerationMetrics().orElseThrow();
        }
        System.out.printf("(median speed-up of a cache hit over a warm recompile: %.0fx)%n", speedups.stream().sorted().skip(speedups.size() / 2).findFirst().orElse(0.0));
        System.out.println();
        System.out.println("=== What Studio's benchmark panel gets from CompilationResult.accelerationMetrics() for the last example ===");
        System.out.print(lastMetrics.toTable());
        System.out.println(lastMetrics.toJson());
        System.out.println();
    }

    // ------------------------------------------------------------------ native toolchain detection: fresh vs cached

    @Test
    void printsToolchainDetectionFreshVersusCached() {
        long[] fresh = new long[7];
        for (int i = 0; i < fresh.length; i++) {
            long s = System.nanoTime();
            new NativeToolchainDetector().detect();
            fresh[i] = System.nanoTime() - s;
        }
        CachedToolchainDetector cached = new CachedToolchainDetector(() -> new NativeToolchainDetector().detect());
        cached.get();                                                                      // the one real detection
        long[] hits = new long[10_000];
        for (int i = 0; i < hits.length; i++) {
            long s = System.nanoTime();
            cached.get();
            hits[i] = System.nanoTime() - s;
        }
        double freshMs = medianMillis(fresh), cachedMs = medianMillis(hits);
        System.out.println();
        System.out.println("=== Native toolchain detection (what `new NativeExecutionService()` used to pay every time) ===");
        System.out.printf("fresh detect(): median %.2f ms   cached get(): median %.4f ms   (%.0fx)   real detections: %d%n",
                freshMs, cachedMs, freshMs / cachedMs, cached.detectionCount());
        System.out.println("(on Windows every probe is a separate `wsl -e ...` process, so the fresh figure is much larger there)");
        assertEquals(1, cached.detectionCount(), "10,000 cached lookups cost exactly one detection");
        assertTrue(cachedMs < freshMs, "serving the cached value must be faster than detecting");
    }

    // ------------------------------------------------------------------ native assemble/link: no cache vs cold vs warm

    @Test
    void printsNativeBuildNoCacheVersusColdVersusWarmAndChecksIdenticalOutput() throws IOException {
        ToolchainAvailability toolchain = CachedToolchainDetector.shared().get();
        assumeTrue(toolchain.available(), "needs nasm and ld (or WSL) on this machine");
        NativeExecutionService plain = new NativeExecutionService();
        NativeExecutionService cached = plain.withBuildCache(new NativeBuildCache(tmp.resolve("native-cache")));
        CompilerPipeline pipeline = new CompilerPipeline();

        System.out.println();
        System.out.println("=== Native assemble + link + run: no cache vs cache miss vs cache hit (milliseconds, total) ===");
        System.out.printf("%-44s %10s %12s %12s %12s%n", "example", "no cache", "cache miss", "cache hit", "saved (hit)");
        double sumPlain = 0, sumHit = 0;
        int ran = 0;
        for (Path file : examples()) {
            String name = file.getFileName().toString();
            CompilationResult compiled = pipeline.compile(name, Files.readString(file));
            if (!compiled.success()) continue;
            String program = name.replaceAll("[^A-Za-z0-9_-]", "_");
            AssemblyExecutionRequest request = new AssemblyExecutionRequest(program, compiled.assembly().orElseThrow());

            AssemblyExecutionResult p = plain.execute(request);
            AssemblyExecutionResult miss = cached.execute(request);
            AssemblyExecutionResult hit = cached.execute(request);

            assertTrue(p.assembled() && miss.assembled() && hit.assembled(), name);
            assertTrue(miss.assembleResult().isPresent() && miss.linkResult().isPresent(), name + ": the miss built the program");
            assertTrue(hit.assembleResult().isEmpty() && hit.linkResult().isEmpty(), name + ": the hit skipped assemble and link");
            ProcessExecutionResult expected = p.runResult().orElseThrow(), actual = hit.runResult().orElseThrow();
            assertEquals(expected.exitCode(), actual.exitCode(), name + ": exit code");
            assertEquals(expected.stdout(), actual.stdout(), name + ": stdout");
            assertEquals(expected.stderr(), actual.stderr(), name + ": stderr");

            double plainMs = p.totalDuration().toNanos() / 1e6, missMs = miss.totalDuration().toNanos() / 1e6, hitMs = hit.totalDuration().toNanos() / 1e6;
            sumPlain += plainMs;
            sumHit += hitMs;
            ran++;
            System.out.printf("%-44s %10.1f %12.1f %12.1f %11.0f%%%n", name, plainMs, missMs, hitMs, 100 * (plainMs - hitMs) / plainMs);
            CompilationMetrics m = compiled.accelerationMetrics().orElseThrow().withNative(hit);
            assertEquals(CompilationMetrics.NOT_MEASURED, m.nativeAssembleNanos(), "skipped steps stay unmeasured");
            assertTrue(m.nativeRunNanos() > 0);
        }
        assertTrue(ran > 0);
        System.out.printf("total: no cache %.1f ms, cache hits %.1f ms (%.0f%% less)%n", sumPlain, sumHit, 100 * (sumPlain - sumHit) / sumPlain);
        System.out.println();
        assertNotEquals(0, ran);
    }
}
