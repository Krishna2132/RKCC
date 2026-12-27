package rkcc.compiler.cache;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ToolchainAvailability;

/**
 * Remembers the result of native toolchain detection instead of spawning {@code nasm}, {@code ld}, {@code gcc} (and on
 * Windows several {@code wsl} processes) every time.
 *
 * <ul>
 *   <li>An <b>available</b> toolchain is trusted for {@link #DEFAULT_AVAILABLE_TTL}.</li>
 *   <li>An <b>unavailable</b> one is re-checked after only {@link #DEFAULT_UNAVAILABLE_TTL}, so installing a missing tool
 *       is noticed quickly without restarting the application.</li>
 *   <li>{@link #invalidate()} forces re-detection (e.g. a "re-check toolchain" button).</li>
 *   <li>Thread-safe; concurrent callers share one detection (the others wait instead of spawning duplicate processes).</li>
 * </ul>
 */
public final class CachedToolchainDetector {

    public static final Duration DEFAULT_AVAILABLE_TTL = Duration.ofMinutes(10);
    public static final Duration DEFAULT_UNAVAILABLE_TTL = Duration.ofSeconds(30);

    private static final CachedToolchainDetector SHARED =
            new CachedToolchainDetector(() -> new NativeToolchainDetector().detect());

    private record Snapshot(ToolchainAvailability value, long detectedAtNanos, long ttlNanos) {}

    private final Supplier<ToolchainAvailability> detector;
    private final LongSupplier nanoClock;
    private final long availableTtlNanos;
    private final long unavailableTtlNanos;
    private final Object lock = new Object();
    private final AtomicInteger detections = new AtomicInteger();
    private volatile Snapshot snapshot;

    /** Process-wide instance used by {@code NativeExecutionService()}. */
    public static CachedToolchainDetector shared() {
        return SHARED;
    }

    public CachedToolchainDetector(Supplier<ToolchainAvailability> detector) {
        this(detector, DEFAULT_AVAILABLE_TTL, DEFAULT_UNAVAILABLE_TTL, System::nanoTime);
    }

    /** Full constructor; the clock is injectable so TTL behaviour can be tested without sleeping. */
    public CachedToolchainDetector(Supplier<ToolchainAvailability> detector, Duration availableTtl,
                                   Duration unavailableTtl, LongSupplier nanoClock) {
        this.detector = Objects.requireNonNull(detector, "detector must not be null");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock must not be null");
        this.availableTtlNanos = Objects.requireNonNull(availableTtl, "availableTtl must not be null").toNanos();
        this.unavailableTtlNanos = Objects.requireNonNull(unavailableTtl, "unavailableTtl must not be null").toNanos();
    }

    /** The cached availability, running detection only if nothing valid is cached. */
    public ToolchainAvailability get() {
        Snapshot current = snapshot;
        if (isFresh(current)) {
            return current.value();
        }
        synchronized (lock) {
            current = snapshot;
            if (isFresh(current)) {
                return current.value();                   // another thread detected while we waited
            }
            ToolchainAvailability detected = detector.get();
            Objects.requireNonNull(detected, "detector returned null");
            detections.incrementAndGet();
            long ttl = detected.available() ? availableTtlNanos : unavailableTtlNanos;
            snapshot = new Snapshot(detected, nanoClock.getAsLong(), ttl);
            return detected;
        }
    }

    /** Forget the cached value; the next {@link #get()} detects again. */
    public void invalidate() {
        snapshot = null;
    }

    /** How many real detections happened (for tests and diagnostics). */
    public int detectionCount() {
        return detections.get();
    }

    private boolean isFresh(Snapshot s) {
        return s != null && nanoClock.getAsLong() - s.detectedAtNanos() < s.ttlNanos();
    }
}
