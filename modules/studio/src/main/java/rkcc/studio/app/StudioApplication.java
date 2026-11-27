package rkcc.studio.app;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import rkcc.studio.services.ServiceRegistry;
import rkcc.studio.settings.StudioSettings;
import rkcc.studio.ui.MainShell;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Primary JavaFX Application entry point for RKCC Studio.
 */
public final class StudioApplication extends Application {

    @Override
    public void start(Stage primaryStage) {
        ServiceRegistry services = ServiceRegistry.createDefault();
        StudioSettings settings = services.settings();

        primaryStage.initStyle(StageStyle.DECORATED);
        primaryStage.setTitle(StudioMetadata.APP_NAME);
        primaryStage.setMinWidth(settings.minimumWidth());
        primaryStage.setMinHeight(settings.minimumHeight());

        MainShell shell = new MainShell(primaryStage, services);
        Scene scene = new Scene(shell, settings.defaultWidth(), settings.defaultHeight());
        services.themeManager().apply(scene);

        registerAccelerators(scene, services);

        primaryStage.setScene(scene);
        primaryStage.centerOnScreen();
        primaryStage.show();

        applyStartupParameters(shell, getParameters().getRaw());
    }

    private static void applyStartupParameters(MainShell shell, List<String> rawArgs) {
        if (rawArgs == null || rawArgs.isEmpty()) {
            return;
        }
        String firstArg = rawArgs.get(0);
        Platform.runLater(() -> {
            if ("--new-file".equals(firstArg)) {
                shell.newFileAction();
                return;
            }
            Path candidate = Path.of(firstArg).toAbsolutePath().normalize();
            if (Files.isDirectory(candidate)) {
                shell.openFolderPath(candidate);
            } else if (Files.isRegularFile(candidate)) {
                shell.openFilePath(candidate);
            }
        });
    }

    private static void registerAccelerators(Scene scene, ServiceRegistry services) {
        var commands = services.commandRegistry();
        scene.getAccelerators().put(
            new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN),
            () -> commands.execute(MainShell.CMD_NEW_FILE)
        );
        scene.getAccelerators().put(
            new KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN),
            () -> commands.execute(MainShell.CMD_OPEN_FILE)
        );
        scene.getAccelerators().put(
            new KeyCodeCombination(
                KeyCode.O, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN),
            () -> commands.execute(MainShell.CMD_OPEN_FOLDER)
        );
        scene.getAccelerators().put(
            new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN),
            () -> commands.execute(MainShell.CMD_SAVE_DOCUMENT)
        );
        scene.getAccelerators().put(
            new KeyCodeCombination(KeyCode.ESCAPE),
            () -> commands.execute(MainShell.CMD_RETURN_WELCOME)
        );
    }
}
