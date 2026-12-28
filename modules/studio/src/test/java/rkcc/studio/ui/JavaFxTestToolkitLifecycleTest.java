package rkcc.studio.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Regression test verifying that closing the last temporary test Stage keeps
 * the JavaFX Application Thread alive for subsequent tests.
 */
final class JavaFxTestToolkitLifecycleTest {

    @BeforeAll
    static void initJavaFx() throws Exception {
        JavaFxTestToolkit.ensureStarted();
    }

    @Test
    void closingLastTestStageKeepsJavaFxThreadResponsive() throws Exception {
        assertFalse(Platform.isImplicitExit(), "Test toolkit must disable JavaFX implicitExit");

        CompletableFuture<Void> stageClosed = new CompletableFuture<>();
        Platform.runLater(() -> {
            Stage tempStage = new Stage();
            tempStage.setScene(new Scene(new StackPane(), 300, 200));
            tempStage.setX(-2000);
            tempStage.setY(-2000);
            tempStage.show();
            Platform.runLater(() -> {
                tempStage.close();
                stageClosed.complete(null);
            });
        });
        stageClosed.get(10, TimeUnit.SECONDS);

        CompletableFuture<String> followUp = new CompletableFuture<>();
        Platform.runLater(() -> followUp.complete("fx-alive"));
        assertEquals("fx-alive", followUp.get(10, TimeUnit.SECONDS));
    }
}
