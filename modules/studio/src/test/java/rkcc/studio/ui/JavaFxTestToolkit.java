package rkcc.studio.ui;

import javafx.application.Platform;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Shared JavaFX toolkit bootstrap for Studio UI integration tests.
 * Disables implicit exit so closing temporary test stages does not terminate
 * the shared FX Application Thread across Surefire test classes.
 */
public final class JavaFxTestToolkit {

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private JavaFxTestToolkit() {
    }

    public static void ensureStarted() throws Exception {
        if (INITIALIZED.compareAndSet(false, true)) {
            CompletableFuture<Void> ready = new CompletableFuture<>();
            try {
                Platform.startup(() -> {
                    Platform.setImplicitExit(false);
                    ready.complete(null);
                });
            } catch (IllegalStateException alreadyRunning) {
                Platform.setImplicitExit(false);
                ready.complete(null);
            }
            ready.get(15, TimeUnit.SECONDS);
        } else {
            Platform.setImplicitExit(false);
        }
    }
}
