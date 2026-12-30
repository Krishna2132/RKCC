package rkcc.compiler.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.codegen.ToolchainAvailability.ToolchainMode;

class CachedToolchainDetectorTest {

    static ToolchainAvailability toolchain(boolean available) {
        return new ToolchainAvailability(available, "Linux",
                available ? ToolchainMode.DIRECT_LINUX : ToolchainMode.UNAVAILABLE,
                available ? Optional.of("NASM 2.16") : Optional.empty(),
                available ? Optional.of("GNU ld 2.42") : Optional.empty(),
                available ? "ready" : "missing", available ? List.of() : List.of("nasm"), List.of(),
                available ? Optional.of("gcc 13") : Optional.empty());
    }

    private final AtomicLong clock = new AtomicLong();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicBoolean available = new AtomicBoolean(true);

    private CachedToolchainDetector detector() {
        return new CachedToolchainDetector(() -> { calls.incrementAndGet(); return toolchain(available.get()); },
                Duration.ofMinutes(10), Duration.ofSeconds(30), clock::get);
    }

    @Test
    void detectsOnceAndServesTheCachedValue() {
        CachedToolchainDetector d = detector();
        ToolchainAvailability first = d.get();
        assertSame(first, d.get());
        assertSame(first, d.get());
        assertEquals(1, calls.get());
        assertEquals(1, d.detectionCount());
    }

    @Test
    void availableToolchainIsTrustedUntilItsTtlExpires() {
        CachedToolchainDetector d = detector();
        d.get();
        clock.set(Duration.ofMinutes(9).toNanos());
        d.get();
        assertEquals(1, calls.get(), "still fresh after 9 minutes");
        clock.set(Duration.ofMinutes(10).toNanos() + 1);
        d.get();
        assertEquals(2, calls.get(), "re-detected after the 10 minute TTL");
    }

    @Test
    void unavailableToolchainIsRecheckedMuchSooner() {
        available.set(false);
        CachedToolchainDetector d = detector();
        assertFalse(d.get().available());
        clock.set(Duration.ofSeconds(29).toNanos());
        d.get();
        assertEquals(1, calls.get());
        available.set(true);                                        // the user installs nasm...
        clock.set(Duration.ofSeconds(31).toNanos());
        assertTrue(d.get().available(), "...and it is noticed within about 30 seconds, without a restart");
        assertEquals(2, calls.get());
    }

    @Test
    void invalidateForcesRedetection() {
        CachedToolchainDetector d = detector();
        d.get();
        d.invalidate();
        d.get();
        assertEquals(2, calls.get());
    }

    @Test
    void aFailingDetectionIsNotCached() {
        AtomicInteger attempts = new AtomicInteger();
        CachedToolchainDetector d = new CachedToolchainDetector(() -> {
            if (attempts.incrementAndGet() == 1) throw new IllegalStateException("probe crashed");
            return toolchain(true);
        });
        assertThrows(IllegalStateException.class, d::get);
        assertTrue(d.get().available());
        assertEquals(2, attempts.get());
    }

    @Test
    void concurrentCallersShareOneDetection() throws Exception {
        CachedToolchainDetector d = new CachedToolchainDetector(() -> {
            calls.incrementAndGet();
            try { Thread.sleep(150); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return toolchain(true);
        });
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Future<ToolchainAvailability>> futures = new ArrayList<>();
            for (int i = 0; i < 16; i++) futures.add(pool.submit(d::get));
            ToolchainAvailability reference = futures.get(0).get(10, TimeUnit.SECONDS);
            for (Future<ToolchainAvailability> f : futures) assertSame(reference, f.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, calls.get(), "16 simultaneous callers spawned the probes only once");
    }

    @Test
    void sharedInstanceIsASingleton() {
        assertSame(CachedToolchainDetector.shared(), CachedToolchainDetector.shared());
    }
}
