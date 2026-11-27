package rkcc.studio.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Lightweight RichTextFX document surface supporting Milestone 01 New File and Open File actions.
 */
public final class QuickDocumentView extends BorderPane {

    private final CodeArea codeArea = new CodeArea();
    private final Label fileNameLabel = new Label();
    private final Label dirtyLabel = new Label("●");
    private final Label pathLabel = new Label();

    private Path currentFile;
    private String savedSnapshot = "";
    private boolean dirty;
    private Runnable onBackToWelcome;

    public QuickDocumentView(
        Runnable onBackToWelcome,
        Runnable onSave,
        Runnable onSaveAs,
        BiConsumer<Integer, Integer> onCaretMoved
    ) {
        this.onBackToWelcome = Objects.requireNonNull(onBackToWelcome, "onBackToWelcome must not be null");
        Objects.requireNonNull(onSave, "onSave must not be null");
        Objects.requireNonNull(onSaveAs, "onSaveAs must not be null");
        Objects.requireNonNull(onCaretMoved, "onCaretMoved must not be null");

        HBox toolbar = new HBox(10);
        toolbar.getStyleClass().add("document-toolbar");
        toolbar.setAlignment(Pos.CENTER_LEFT);

        Button backButton = new Button("Back to Welcome");
        backButton.setGraphic(new FontIcon(Codicons.ARROW_LEFT));
        backButton.getStyleClass().add("header-action-button");
        backButton.setOnAction(e -> this.onBackToWelcome.run());

        fileNameLabel.getStyleClass().add("document-filename");
        dirtyLabel.getStyleClass().add("dirty-indicator");
        pathLabel.getStyleClass().add("document-path");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button saveButton = new Button("Save");
        saveButton.setGraphic(new FontIcon(Codicons.SAVE));
        saveButton.getStyleClass().add("primary-button");
        saveButton.setOnAction(e -> onSave.run());

        Button saveAsButton = new Button("Save As...");
        saveAsButton.setGraphic(new FontIcon(Codicons.SAVE_AS));
        saveAsButton.getStyleClass().add("header-action-button");
        saveAsButton.setOnAction(e -> onSaveAs.run());

        toolbar.getChildren().addAll(
            backButton,
            fileNameLabel,
            dirtyLabel,
            pathLabel,
            spacer,
            saveButton,
            saveAsButton
        );

        codeArea.getStyleClass().add("studio-code-area");
        codeArea.setParagraphGraphicFactory(LineNumberFactory.get(codeArea));

        codeArea.textProperty().addListener((obs, oldVal, newVal) -> {
            updateDirtyState(!Objects.equals(savedSnapshot, newVal));
        });

        codeArea.caretPositionProperty().addListener((obs, oldPos, newPos) -> {
            int line = codeArea.getCurrentParagraph() + 1;
            int col = codeArea.getCaretColumn() + 1;
            onCaretMoved.accept(line, col);
        });

        VirtualizedScrollPane<CodeArea> scrollPane = new VirtualizedScrollPane<>(codeArea);
        setTop(toolbar);
        setCenter(scrollPane);
    }

    public void openNewBuffer(String untitledName) {
        this.currentFile = null;
        this.savedSnapshot = "";
        codeArea.replaceText("");
        fileNameLabel.setText(untitledName);
        pathLabel.setText("Unsaved buffer");
        updateDirtyState(false);
        codeArea.requestFocus();
    }

    public void openExistingFile(Path file, String content) {
        this.currentFile = file.toAbsolutePath().normalize();
        this.savedSnapshot = content != null ? content : "";
        codeArea.replaceText(this.savedSnapshot);
        codeArea.moveTo(0);
        Path name = this.currentFile.getFileName();
        fileNameLabel.setText(name != null ? name.toString() : this.currentFile.toString());
        pathLabel.setText(this.currentFile.toString());
        updateDirtyState(false);
        codeArea.requestFocus();
    }

    public void markSaved(Path savedPath) {
        this.currentFile = savedPath.toAbsolutePath().normalize();
        this.savedSnapshot = codeArea.getText();
        Path name = this.currentFile.getFileName();
        fileNameLabel.setText(name != null ? name.toString() : this.currentFile.toString());
        pathLabel.setText(this.currentFile.toString());
        updateDirtyState(false);
    }

    public Path currentFile() {
        return currentFile;
    }

    public String text() {
        return codeArea.getText();
    }

    public boolean isDirty() {
        return dirty;
    }

    public int currentLine() {
        return codeArea.getCurrentParagraph() + 1;
    }

    public int currentColumn() {
        return codeArea.getCaretColumn() + 1;
    }

    public void focusEditor() {
        codeArea.requestFocus();
    }

    private void updateDirtyState(boolean isDirty) {
        this.dirty = isDirty;
        dirtyLabel.setVisible(isDirty);
        dirtyLabel.setManaged(isDirty);
    }
}
