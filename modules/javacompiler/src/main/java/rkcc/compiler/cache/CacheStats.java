package rkcc.compiler.cache;

/** Point-in-time counters of a cache. {@code coalesced} counts callers that waited for an identical in-flight compile. */
public record CacheStats(long hits, long misses, long evictions, long coalesced, int size, int maxEntries) {

    public long lookups() {
        return hits + misses;
    }

    /** Fraction of lookups served from the cache, 0.0 when there were none. */
    public double hitRate() {
        long total = lookups();
        return total == 0 ? 0.0 : (double) hits / total;
    }
}
