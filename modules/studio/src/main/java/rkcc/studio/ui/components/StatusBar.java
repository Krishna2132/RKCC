package rkcc.studio.ui.components;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.shape.Circle;
import rkcc.studio.app.StudioMetadata;

/**
 * Minimal IDE status bar displaying readiness, workspace status, caret coordinates, and active theme.
 */
public final class StatusBar extends HBox {

    public enum StatusLevel {
        READY,
        WARNING,
        ERROR
    }

    private final Circle statusDot = new Circle(3.5);
    private final Label statusMessageLabel = new Label("Ready");
    private final Label workspaceLabel = new Label();
    private final Region workspaceSeparator = createSeparator();
    private final Label caretLabel = new Label();
    private final Region caretSeparator = createSeparator();
    private final Label encodingLabel = new Label("UTF-8");
    private final Label themeLabel = new Label(StudioMetadata.THEME_NAME);
    private final Label versionLabel = new Label(StudioMetadata.APP_NAME + " " + StudioMetadata.APP_VERSION);

    public StatusBar() {
        getStyleClass().add("status-bar");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(10);

        statusDot.getStyleClass().add("status-dot-ready");
        statusMessageLabel.getStyleClass().add("status-item");
        workspaceLabel.getStyleClass().add("status-item-accent");
        caretLabel.getStyleClass().add("status-item");
        encodingLabel.getStyleClass().add("status-item");
        themeLabel.getStyleClass().add("status-item-accent");
        versionLabel.getStyleClass().add("status-item");

        setWorkspaceName(null);
        clearCaretPosition();

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(
            statusDot,
            statusMessageLabel,
            workspaceSeparator,
            workspaceLabel,
            spacer,
            caretLabel,
            caretSeparator,
            encodingLabel,
            createSeparator(),
            themeLabel,
            createSeparator(),
            versionLabel
        );
    }

    public void setStatus(StatusLevel level, String message) {
        statusDot.getStyleClass().removeAll("status-dot-ready", "status-dot-warning", "status-dot-error");
        switch (level) {
            case READY -> statusDot.getStyleClass().add("status-dot-ready");
            case WARNING -> statusDot.getStyleClass().add("status-dot-warning");
            case ERROR -> statusDot.getStyleClass().add("status-dot-error");
        }
        statusMessageLabel.setText(message != null ? message : "");
    }

    public void setWorkspaceName(String workspaceName) {
        boolean hasWorkspace = workspaceName != null && !workspaceName.isBlank();
        workspaceLabel.setText(hasWorkspace ? "Workspace: " + workspaceName : "");
        workspaceLabel.setVisible(hasWorkspace);
        workspaceLabel.setManaged(hasWorkspace);
        workspaceSeparator.setVisible(hasWorkspace);
        workspaceSeparator.setManaged(hasWorkspace);
    }

    public void setCaretPosition(int line, int column) {
        caretLabel.setText("Ln " + line + ", Col " + column);
        caretLabel.setVisible(true);
        caretLabel.setManaged(true);
        caretSeparator.setVisible(true);
        caretSeparator.setManaged(true);
    }

    public void clearCaretPosition() {
        caretLabel.setText("");
        caretLabel.setVisible(false);
        caretLabel.setManaged(false);
        caretSeparator.setVisible(false);
        caretSeparator.setManaged(false);
    }

    private static Region createSeparator() {
        Region sep = new Region();
        sep.getStyleClass().add("status-separator");
        return sep;
    }
}
