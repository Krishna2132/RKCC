package rkcc.benchmark;

/**
 * Non-overlapping elapsed durations measured via {@link System#nanoTime()}.
 * Unavailable or unexecuted stages remain {@code null} (never {@code 0.0}).
 */
public record TimingMetrics(
        Long lexerNanos,
        Long parserAstNanos,
        Long semanticNanos,
        Long tacNanos,
        Long graphNanos,
        Long optNanos,
        Long codegenNanos,
        Long compileTotalNanos,
        Long assembleNanos,
        Long linkNanos,
        Long nativeBuildTotalNanos,
        Long nativeRunNanos) {

    public TimingMetrics(
            Long lexerNanos,
            Long parserAstNanos,
            Long semanticNanos,
            Long tacNanos,
            Long graphNanos,
            Long optNanos,
            Long codegenNanos,
            Long compileTotalNanos,
            Long assembleNanos,
            Long linkNanos,
            Long nativeRunNanos) {
        this(lexerNanos, parserAstNanos, semanticNanos, tacNanos, graphNanos, optNanos,
                codegenNanos, compileTotalNanos, assembleNanos, linkNanos, null, nativeRunNanos);
    }

    public TimingMetrics withNativeTimings(
            Long assembleNs,
            Long linkNs,
            Long buildTotalNs,
            Long runNs) {
        return new TimingMetrics(
                lexerNanos, parserAstNanos, semanticNanos, tacNanos, graphNanos,
                optNanos, codegenNanos, compileTotalNanos,
                assembleNs, linkNs, buildTotalNs, runNs);
    }

    public static Double nanosToMs(Long nanos) {
        return nanos == null ? null : nanos / 1_000_000.0d;
    }

    public Double lexerMs() {
        return nanosToMs(lexerNanos);
    }

    public Double parserAstMs() {
        return nanosToMs(parserAstNanos);
    }

    public Double semanticMs() {
        return nanosToMs(semanticNanos);
    }

    public Double tacMs() {
        return nanosToMs(tacNanos);
    }

    public Double graphMs() {
        return nanosToMs(graphNanos);
    }

    public Double optMs() {
        return nanosToMs(optNanos);
    }

    public Double codegenMs() {
        return nanosToMs(codegenNanos);
    }

    public Double compileTotalMs() {
        return nanosToMs(compileTotalNanos);
    }

    public Double assembleMs() {
        return nanosToMs(assembleNanos);
    }

    public Double linkMs() {
        return nanosToMs(linkNanos);
    }

    public Double nativeBuildTotalMs() {
        return nanosToMs(nativeBuildTotalNanos);
    }

    public Double nativeRunMs() {
        return nanosToMs(nativeRunNanos);
    }
}
