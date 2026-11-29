package rkcc.studio.app;

import javafx.application.Application;

/**
 * Standard JVM entry point delegating to {@link StudioApplication}.
 */
public final class StudioLauncher {

    private StudioLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(StudioApplication.class, args);
    }
}
