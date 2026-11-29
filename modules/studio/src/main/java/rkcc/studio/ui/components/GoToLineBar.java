package rkcc.studio.ui.components;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.editor.EditorSurface;

/**
 * Compact inline Go to Line bar supporting line or line:column jumps.
 */
public final class GoToLineBar extends HBox {

    private final TextField inputField = new TextField();
    private final Label hintLabel = new Label();
    private EditorSurface targetSurface;
    private int maxLineCount = 1;

    public GoToLineBar() {
        super(8);
        getStyleClass().add("find-replace-bar");
        setAlignment(Pos.CENTER_LEFT);
        setVisible(false);
        setManaged(false);

        Label title = new Label("Go to Line:");
        title.getStyleClass().add("document-filename");

        inputField.setPromptText("line or line:column");
        inputField.getStyleClass().add("studio-input");
        inputField.setPrefWidth(160);

        hintLabel.getStyleClass().add("find-match-label");

        Button goButton = new Button("Go");
        goButton.getStyleClass().add("primary-button");
        goButton.setOnAction(e -> submit());

        Button closeButton = new Button();
        closeButton.setGraphic(new FontIcon(Codicons.CLOSE));
        closeButton.getStyleClass().add("icon-action-button");
        closeButton.setOnAction(e -> hideBar());

        getChildren().addAll(title, inputField, hintLabel, goButton, closeButton);

        inputField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                submit();
                e.consume();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                hideBar();
                e.consume();
            }
        });
    }

    public void open(EditorSurface surface, int totalLines) {
        this.targetSurface = surface;
        this.maxLineCount = Math.max(1, totalLines);
        if (surface == null) {
            return;
        }
        hintLabel.setText("(1–" + maxLineCount + ")");
        inputField.clear();
        setVisible(true);
        setManaged(true);
        inputField.requestFocus();
    }

    public void hideBar() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        setManaged(false);
        if (targetSurface != null) {
            targetSurface.requestEditorFocus();
        }
    }

    private void submit() {
        if (targetSurface == null) {
            return;
        }
        String raw = inputField.getText();
        if (raw == null || raw.isBlank()) {
            return;
        }
        String[] parts = raw.trim().split(":", 2);
        try {
            int line = Integer.parseInt(parts[0].trim());
            int col = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 1;
            if (line < 1 || line > maxLineCount || col < 1) {
                hintLabel.setText("Enter 1–" + maxLineCount);
                return;
            }
            targetSurface.goToLine(line, col);
            hideBar();
        } catch (NumberFormatException ex) {
            hintLabel.setText("Invalid number");
        }
    }
}
