package rkcc.compiler.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import rkcc.compiler.integration.CompilationRequest;
import rkcc.compiler.integration.CompilationResult;

class CompilationCacheTest {

    private static CompilationResult result(String tag) {
        return new CompilationResult(true, "n.java", "x86_64-nasm-proposed", Optional.empty(), List.of(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("asm-" + tag), List.of());
    }

    private static CacheKey key(String name) {
        return CacheKey.of(CompilationRequest.of(name, "int a = 1;"));
    }

    @Test
    void evictsTheLeastRecentlyUsedEntry() {
        CompilationCache cache = new CompilationCache(2);
        cache.put(key("a"), result("a"));
        cache.put(key("b"), result("b"));
        assertTrue(cache.peek(key("a")).isPresent());          // touching "a" makes "b" the eldest
        cache.put(key("c"), result("c"));
        assertTrue(cache.peek(key("a")).isPresent());
        assertFalse(cache.peek(key("b")).isPresent(), "b was least recently used");
        assertTrue(cache.peek(key("c")).isPresent());
        assertEquals(2, cache.size());
        assertEquals(1, cache.stats().evictions());
    }

    @Test
    void getOrComputeComputesOnceThenHits() {
        CompilationCache cache = new CompilationCache();
        AtomicInteger computations = new AtomicInteger();
        CompilationResult first = cache.getOrCompute(key("a"), () -> { computations.incrementAndGet(); return result("a"); }).result();
        CompilationCache.Lookup second = cache.getOrCompute(key("a"), () -> { computations.incrementAndGet(); return result("zzz"); });
        assertEquals(1, computations.get());
        assertTrue(second.hit());
        assertSame(first, second.result(), "cached results are shared, not copied");
        CacheStats stats = cache.stats();
        assertEquals(1, stats.hits());
        assertEquals(1, stats.misses());
        assertEquals(0.5, stats.hitRate(), 1e-9);
    }

    @Test
    void concurrentRequestsForTheSameKeyShareOneComputation() throws Exception {
        CompilationCache cache = new CompilationCache();
        int threads = 16;
        AtomicInteger computations = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<CompilationCache.Lookup>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return cache.getOrCompute(key("shared"), () -> {
                        computations.incrementAndGet();
                        sleep(200);
                        return result("shared");
                    });
                }));
            }
            start.countDown();
            CompilationResult reference = null;
            int misses = 0;
            for (Future<CompilationCache.Lookup> f : futures) {
                CompilationCache.Lookup lookup = f.get(10, TimeUnit.SECONDS);
                if (reference == null) reference = lookup.result();
                assertSame(reference, lookup.result(), "every caller gets the same result");
                if (!lookup.hit()) misses++;
            }
            assertEquals(1, computations.get(), "the compile ran exactly once");
            assertEquals(1, misses);
            assertEquals(threads - 1, cache.stats().hits());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void unexpectedExceptionsAreNotCachedAndReachTheCaller() {
        CompilationCache cache = new CompilationCache();
        assertThrows(IllegalStateException.class, () -> cache.getOrCompute(key("x"), () -> { throw new IllegalStateException("boom"); }));
        assertEquals(0, cache.size());
        CompilationCache.Lookup retry = cache.getOrCompute(key("x"), () -> result("x"));
        assertFalse(retry.hit(), "a failed compute leaves no entry, so the next call computes again");
    }

    @Test
    void waitersSeeTheSameExceptionAsTheComputingThread() throws Exception {
        CompilationCache cache = new CompilationCache();
        CountDownLatch inCompute = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> owner = pool.submit(() -> cache.getOrCompute(key("e"), () -> {
                inCompute.countDown();
                await(release);
                throw new IllegalArgumentException("compute failed");
            }));
            assertTrue(inCompute.await(5, TimeUnit.SECONDS));
            Future<?> waiter = pool.submit(() -> cache.getOrCompute(key("e"), () -> result("never runs")));
            sleep(100);
            release.countDown();
            assertTrue(assertThrows(java.util.concurrent.ExecutionException.class, () -> owner.get(5, TimeUnit.SECONDS)).getCause() instanceof IllegalArgumentException);
            assertTrue(assertThrows(java.util.concurrent.ExecutionException.class, () -> waiter.get(5, TimeUnit.SECONDS)).getCause() instanceof IllegalArgumentException);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void heavyConcurrentUseKeepsTheCacheConsistent() throws Exception {
        CompilationCache cache = new CompilationCache(20);
        int threads = 8, opsPerThread = 5_000, keys = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int seed = t;
                futures.add(pool.submit(() -> {
                    java.util.Random random = new java.util.Random(seed);
                    for (int i = 0; i < opsPerThread; i++) {
                        String name = "k" + random.nextInt(keys);
                        CompilationResult r = cache.getOrCompute(key(name), () -> result(name)).result();
                        assertEquals("asm-" + name, r.assembly().orElseThrow());
                    }
                }));
            }
            for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        CacheStats stats = cache.stats();
        assertTrue(stats.size() <= 20, "never exceeds capacity: " + stats.size());
        assertEquals((long) threads * opsPerThread, stats.lookups(), "every lookup is counted exactly once");
        assertTrue(stats.evictions() > 0, "50 keys through 20 slots must evict");
    }

    @Test
    void clearEmptiesTheCache() {
        CompilationCache cache = new CompilationCache();
        cache.put(key("a"), result("a"));
        cache.clear();
        assertEquals(0, cache.size());
        assertFalse(cache.peek(key("a")).isPresent());
    }

    @Test
    void clearDuringInFlightCompilationPreventsStaleRepopulation() throws Exception {
        CompilationCache cache = new CompilationCache();
        CountDownLatch inFlight = new CountDownLatch(1);
        CountDownLatch allowFinish = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<CompilationCache.Lookup> pending = pool.submit(() -> cache.getOrCompute(key("stale"), () -> {
                inFlight.countDown();
                await(allowFinish);
                return result("old-build");
            }));
            assertTrue(inFlight.await(5, TimeUnit.SECONDS));
            cache.clear();
            allowFinish.countDown();
            CompilationCache.Lookup completed = pending.get(5, TimeUnit.SECONDS);
            assertFalse(completed.hit());
            assertEquals("asm-old-build", completed.result().assembly().orElseThrow());
            assertEquals(0, cache.size(), "Cleared cache must not be repopulated by an obsolete in-flight build");
            assertTrue(cache.peek(key("stale")).isEmpty());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new CompilationCache(0));
        CompilationCache cache = new CompilationCache();
        assertThrows(NullPointerException.class, () -> cache.put(null, result("a")));
        assertThrows(NullPointerException.class, () -> cache.put(key("a"), null));
        assertThrows(NullPointerException.class, () -> cache.getOrCompute(key("a"), () -> null));
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static void await(CountDownLatch latch) {
        try { latch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
