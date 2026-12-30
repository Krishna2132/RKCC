package rkcc.compiler.metrics;

/** Whether a compilation was served from the {@code CompilationCache}. */
public enum CacheStatus {
    /** No cache is configured for this pipeline. */
    NOT_USED,
    /** A cache is configured but had no entry, so the full pipeline ran (and the result was stored). */
    MISS,
    /** The result came from the cache; no compiler stage ran. */
    HIT
}
