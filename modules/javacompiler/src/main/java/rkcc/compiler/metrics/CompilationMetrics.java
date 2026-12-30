package rkcc.compiler.metrics;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import rkcc.compiler.codegen.AssemblyExecutionResult;

/**
 * Lightweight, immutable timing facts about one compilation, measured with {@link System#nanoTime()}
 * (monotonic, nanosecond resolution; durations are never wall-clock deltas).
 *
 * <p>Every duration is in <b>nanoseconds</b>. {@link #NOT_MEASURED} (-1) means the stage did not run or was not measured
 * (for example the semantic stage when lexing failed, or native stages before {@link #withNative} was applied).
 *
 * <p>On a cache {@link CacheStatus#HIT} no compiler stage ran: all stage fields are {@link #NOT_MEASURED},
 * {@link #totalNanos()} is the time the lookup took, and {@link #originalTotalNanos()} is what the cached compilation
 * originally cost, so a UI can show "saved about X".
 *
 * <p>Metrics are deliberately <b>excluded</b> from {@code CompilationResult.equals}, so timing noise never makes two
 * otherwise identical results unequal.
 */
public record CompilationMetrics(
        long lexNanos,
        long parseNanos,
        long astFormatNanos,
        long semanticNanos,
        long tacGenNanos,
        long cfgGenNanos,
        long depGraphNanos,
        long callGraphNanos,
        long tacOptNanos,
        long semanticOptNanos,
        long codegenNanos,
        long totalNanos,
        CacheStatus cacheStatus,
        long cacheLookupNanos,
        long originalTotalNanos,
        long nativeAssembleNanos,
        long nativeLinkNanos,
        long nativeRunNanos) {

    public static final long NOT_MEASURED = -1L;

    private static final CompilationMetrics NONE = new CompilationMetrics(
            NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
            NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
            NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
            CacheStatus.NOT_USED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED);

    public CompilationMetrics {
        Objects.requireNonNull(cacheStatus, "cacheStatus must not be null");
    }

    /** Backward-compatible 12-argument constructor leaving TAC, graph, and optimization stages unmeasured. */
    public CompilationMetrics(
            long lexNanos,
            long parseNanos,
            long astFormatNanos,
            long semanticNanos,
            long codegenNanos,
            long totalNanos,
            CacheStatus cacheStatus,
            long cacheLookupNanos,
            long originalTotalNanos,
            long nativeAssembleNanos,
            long nativeLinkNanos,
            long nativeRunNanos) {
        this(
                lexNanos, parseNanos, astFormatNanos, semanticNanos,
                NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
                NOT_MEASURED, NOT_MEASURED, codegenNanos, totalNanos,
                cacheStatus, cacheLookupNanos, originalTotalNanos,
                nativeAssembleNanos, nativeLinkNanos, nativeRunNanos);
    }

    /** Metrics for a result that was produced without any measurement (e.g. built by hand in a test). */
    public static CompilationMetrics none() {
        return NONE;
    }

    /** The same measurements as a cache hit: nothing ran, only the lookup was timed. */
    public CompilationMetrics asCacheHit(long lookupNanos) {
        return new CompilationMetrics(
                NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
                NOT_MEASURED, NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
                NOT_MEASURED, NOT_MEASURED, NOT_MEASURED,
                lookupNanos, CacheStatus.HIT, lookupNanos,
                originalTotalNanos >= 0 ? originalTotalNanos : totalNanos,
                NOT_MEASURED, NOT_MEASURED, NOT_MEASURED);
    }

    /**
     * Copy describing a cache MISS: the stage timings of the compile that just ran, plus how much of this call went into
     * the cache machinery (key hashing, lookup, bookkeeping) and the wall time of the whole call.
     */
    public CompilationMetrics forCacheMiss(long lookupNanos, long callNanos) {
        return new CompilationMetrics(
                lexNanos, parseNanos, astFormatNanos, semanticNanos,
                tacGenNanos, cfgGenNanos, depGraphNanos, callGraphNanos,
                tacOptNanos, semanticOptNanos, codegenNanos,
                callNanos, CacheStatus.MISS, lookupNanos, originalTotalNanos,
                nativeAssembleNanos, nativeLinkNanos, nativeRunNanos);
    }

    /** Copy that also carries the native assemble / link / run durations of {@code execution}. */
    public CompilationMetrics withNative(AssemblyExecutionResult execution) {
        Objects.requireNonNull(execution, "execution must not be null");
        return new CompilationMetrics(
                lexNanos, parseNanos, astFormatNanos, semanticNanos,
                tacGenNanos, cfgGenNanos, depGraphNanos, callGraphNanos,
                tacOptNanos, semanticOptNanos, codegenNanos,
                totalNanos, cacheStatus, cacheLookupNanos, originalTotalNanos,
                execution.assembleResult().map(r -> r.duration().toNanos()).orElse(NOT_MEASURED),
                execution.linkResult().map(r -> r.duration().toNanos()).orElse(NOT_MEASURED),
                execution.runResult().map(r -> r.duration().toNanos()).orElse(NOT_MEASURED));
    }

    /** Sum of the in-process compiler stages that were measured (frontend, IR/graphs, optimization, codegen). */
    public long frontendNanos() {
        long sum = 0;
        for (long v : new long[]{
                lexNanos, parseNanos, astFormatNanos, semanticNanos,
                tacGenNanos, cfgGenNanos, depGraphNanos, callGraphNanos,
                tacOptNanos, semanticOptNanos, codegenNanos}) {
            if (v > 0) sum += v;
        }
        return sum;
    }

    public boolean isCacheHit() {
        return cacheStatus == CacheStatus.HIT;
    }

    public static double toMillis(long nanos) {
        return nanos / 1_000_000.0;
    }

    /** Display name to nanoseconds for every measured stage, in pipeline order (ready for a table or bar chart). */
    public Map<String, Long> stageNanos() {
        Map<String, Long> m = new LinkedHashMap<>();
        put(m, "Lexing", lexNanos);
        put(m, "Parsing", parseNanos);
        put(m, "AST formatting", astFormatNanos);
        put(m, "Semantic analysis", semanticNanos);
        put(m, "TAC generation", tacGenNanos);
        put(m, "CFG construction", cfgGenNanos);
        put(m, "Dependency graph", depGraphNanos);
        put(m, "Call graph", callGraphNanos);
        put(m, "TAC optimization", tacOptNanos);
        put(m, "Semantic AST optimization", semanticOptNanos);
        put(m, "Code generation", codegenNanos);
        put(m, "Native assemble", nativeAssembleNanos);
        put(m, "Native link", nativeLinkNanos);
        put(m, "Native run", nativeRunNanos);
        return m;
    }

    private static void put(Map<String, Long> m, String name, long nanos) {
        if (nanos != NOT_MEASURED) m.put(name, nanos);
    }

    /** Multi-line plain-text table, e.g. for the CLI or a monospaced Studio panel. */
    public String toTable() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Cache: %s%n", cacheStatus));
        for (Map.Entry<String, Long> e : stageNanos().entrySet()) {
            sb.append(String.format("  %-18s %10.3f ms%n", e.getKey(), toMillis(e.getValue())));
        }
        if (totalNanos != NOT_MEASURED) sb.append(String.format("  %-18s %10.3f ms%n", "Total (this call)", toMillis(totalNanos)));
        if (isCacheHit() && originalTotalNanos != NOT_MEASURED) {
            sb.append(String.format("  %-18s %10.3f ms%n", "Original compile", toMillis(originalTotalNanos)));
        }
        return sb.toString();
    }

    /** Stable single-line JSON (keys in a fixed order, integer nanoseconds) for UI/benchmark consumers. */
    public String toJson() {
        StringBuilder sb = new StringBuilder("{\"cache\":\"").append(cacheStatus).append("\",\"stagesNanos\":{");
        boolean first = true;
        for (Map.Entry<String, Long> e : stageNanos().entrySet()) {
            if (!first) sb.append(',');
            sb.append('"').append(e.getKey()).append("\":").append(e.getValue());
            first = false;
        }
        sb.append("},\"totalNanos\":").append(totalNanos)
          .append(",\"cacheLookupNanos\":").append(cacheLookupNanos)
          .append(",\"originalTotalNanos\":").append(originalTotalNanos).append('}');
        return sb.toString();
    }
}
