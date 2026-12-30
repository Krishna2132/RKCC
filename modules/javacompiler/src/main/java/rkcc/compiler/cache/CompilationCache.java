package rkcc.compiler.cache;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import rkcc.compiler.integration.CompilationResult;

/**
 * Thread-safe in-memory LRU cache of {@link CompilationResult}s.
 *
 * <ul>
 *   <li><b>LRU:</b> a read or write marks an entry most recently used; beyond {@code maxEntries} the least recently used
 *       entry is evicted.</li>
 *   <li><b>Single flight:</b> if several threads ask for the same missing key at once, one compiles and the others wait for
 *       and share its result (no duplicated work, no stampede when a UI recompiles on every keystroke).</li>
 *   <li><b>Failures are cached too:</b> a compilation that fails with diagnostics is a normal, deterministic result.
 *       Only an unexpected exception from the compute function is not cached, and is propagated to every waiter.</li>
 * </ul>
 *
 * <p><b>Sharing contract:</b> cached results are handed out as the same instance, not copied. That is safe because the
 * result, its tokens, AST records and semantic result are immutable; callers must not mutate them (or any collection
 * they return).
 */
public final class CompilationCache {

    /** Default capacity: results are a few KB, so this stays well under a few MB. */
    public static final int DEFAULT_MAX_ENTRIES = 256;

    /** Outcome of {@link #getOrCompute}: the result and whether it was served without running the compute function. */
    public record Lookup(CompilationResult result, boolean hit) {}

    private final int maxEntries;
    private final Object lock = new Object();
    private final LinkedHashMap<CacheKey, CompilationResult> entries;
    private long generation = 0L;
    private final ConcurrentHashMap<CacheKey, CompletableFuture<CompilationResult>> inFlight = new ConcurrentHashMap<>();
    private final LongAdder hits = new LongAdder();
    private final LongAdder misses = new LongAdder();
    private final LongAdder evictions = new LongAdder();
    private final LongAdder coalesced = new LongAdder();

    public CompilationCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public CompilationCache(int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.maxEntries = maxEntries;
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {          // access order = LRU
            @Override
            protected boolean removeEldestEntry(Map.Entry<CacheKey, CompilationResult> eldest) {
                if (size() > CompilationCache.this.maxEntries) {
                    evictions.increment();
                    return true;
                }
                return false;
            }
        };
    }

    /** Cached result for the key, marking it most recently used. Does not touch hit/miss counters. */
    public Optional<CompilationResult> peek(CacheKey key) {
        synchronized (lock) {
            return Optional.ofNullable(entries.get(key));
        }
    }

    public void put(CacheKey key, CompilationResult result) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(result, "result must not be null");
        synchronized (lock) {
            entries.put(key, result);
        }
    }

    /**
     * Returns the cached result, or runs {@code compute} (at most once per key at a time), stores and returns its result.
     */
    public Lookup getOrCompute(CacheKey key, Supplier<CompilationResult> compute) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(compute, "compute must not be null");

        CompilationResult cached = peekLocked(key);
        if (cached != null) {
            hits.increment();
            return new Lookup(cached, true);
        }

        CompletableFuture<CompilationResult> mine = new CompletableFuture<>();
        CompletableFuture<CompilationResult> running = inFlight.putIfAbsent(key, mine);
        if (running != null) {
            return awaitOther(running);
        }
        try {
            long startGeneration;
            synchronized (lock) {
                cached = entries.get(key);
                if (cached != null) {
                    mine.complete(cached);
                    hits.increment();
                    return new Lookup(cached, true);
                }
                startGeneration = generation;
            }
            misses.increment();
            CompilationResult computed = compute.get();
            Objects.requireNonNull(computed, "compute returned null");
            putIfSameGeneration(key, computed, startGeneration);
            mine.complete(computed);
            return new Lookup(computed, false);
        } catch (RuntimeException | Error e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, mine);
        }
    }

    private Lookup awaitOther(CompletableFuture<CompilationResult> running) {
        try {
            CompilationResult shared = running.join();
            coalesced.increment();
            hits.increment();
            return new Lookup(shared, true);
        } catch (CompletionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) throw re;
            if (cause instanceof Error err) throw err;
            throw e;
        }
    }

    private void putIfSameGeneration(CacheKey key, CompilationResult result, long expectedGeneration) {
        synchronized (lock) {
            if (generation == expectedGeneration) {
                entries.put(key, result);
            }
        }
    }

    private CompilationResult peekLocked(CacheKey key) {
        synchronized (lock) {
            return entries.get(key);
        }
    }

    public void clear() {
        synchronized (lock) {
            entries.clear();
            generation++;
        }
    }

    public int size() {
        synchronized (lock) {
            return entries.size();
        }
    }

    public CacheStats stats() {
        return new CacheStats(hits.sum(), misses.sum(), evictions.sum(), coalesced.sum(), size(), maxEntries);
    }
}
