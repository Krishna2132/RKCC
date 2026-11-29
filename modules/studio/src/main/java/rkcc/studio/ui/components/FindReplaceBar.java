package rkcc.studio.ui.components;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.editor.EditorSurface;
import rkcc.studio.editor.SearchEngine;

import java.util.List;
import java.util.function.Consumer;

/**
 * Compact Find and Replace bar for the active editor surface.
 */
public final class FindReplaceBar extends VBox {

    private final TextField findField = new TextField();
    private final TextField replaceField = new TextField();
    private final ToggleButton caseSensitiveToggle = new ToggleButton("Aa");
    private final ToggleButton expandReplaceToggle = new ToggleButton();
    private final Label matchCountLabel = new Label("No results");
    private final HBox replaceRow = new HBox(6);

    private EditorSurface targetSurface;
    private List<SearchEngine.SearchMatch> currentMatches = List.of();
    private int activeIndex = -1;
    private final Consumer<String> onFeedback;

    public FindReplaceBar(Consumer<String> onFeedback) {
        this.onFeedback = onFeedback;
        getStyleClass().add("find-replace-bar");
        setSpacing(6);
        setVisible(false);
        setManaged(false);

        expandReplaceToggle.setGraphic(new FontIcon(Codicons.CHEVRON_RIGHT));
        expandReplaceToggle.getStyleClass().add("icon-toggle-button");
        expandReplaceToggle.setTooltip(new Tooltip("Toggle Replace"));
        expandReplaceToggle.selectedProperty().addListener((obs, o, show) -> {
            replaceRow.setVisible(show);
            replaceRow.setManaged(show);
            expandReplaceToggle.setGraphic(
                new FontIcon(show ? Codicons.CHEVRON_DOWN : Codicons.CHEVRON_RIGHT));
        });

        findField.setPromptText("Find");
        findField.getStyleClass().add("studio-input");
        findField.setPrefWidth(220);

        caseSensitiveToggle.getStyleClass().add("text-toggle-button");
        caseSensitiveToggle.setTooltip(new Tooltip("Match Case"));

        matchCountLabel.getStyleClass().add("find-match-label");
        matchCountLabel.setMinWidth(74);

        Button prevBtn = iconButton(Codicons.ARROW_UP, "Previous Match", this::findPrevious);
        Button nextBtn = iconButton(Codicons.ARROW_DOWN, "Next Match (Enter)", this::findNext);
        Button closeBtn = iconButton(Codicons.CLOSE, "Close (Escape)", this::hideBar);

        HBox findRow = new HBox(
            6,
            expandReplaceToggle,
            findField,
            caseSensitiveToggle,
            matchCountLabel,
            prevBtn,
            nextBtn,
            closeBtn
        );
        findRow.setAlignment(Pos.CENTER_LEFT);

        replaceField.setPromptText("Replace");
        replaceField.getStyleClass().add("studio-input");
        replaceField.setPrefWidth(220);

        Button replaceBtn = new Button("Replace");
        replaceBtn.getStyleClass().add("header-action-button");
        replaceBtn.setOnAction(e -> replaceCurrent());

        Button replaceAllBtn = new Button("Replace All");
        replaceAllBtn.getStyleClass().add("header-action-button");
        replaceAllBtn.setOnAction(e -> replaceAll());

        replaceRow.getChildren().addAll(replaceField, replaceBtn, replaceAllBtn);
        replaceRow.setAlignment(Pos.CENTER_LEFT);
        replaceRow.setPadding(new javafx.geometry.Insets(0, 0, 0, 30));
        replaceRow.setVisible(false);
        replaceRow.setManaged(false);

        getChildren().addAll(findRow, replaceRow);

        findField.textProperty().addListener((obs, o, n) -> refreshMatches(true));
        caseSensitiveToggle.selectedProperty().addListener((obs, o, n) -> refreshMatches(true));

        findField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                if (e.isShiftDown()) {
                    findPrevious();
                } else {
                    findNext();
                }
                e.consume();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                hideBar();
                e.consume();
            }
        });
        replaceField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                replaceCurrent();
                e.consume();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                hideBar();
                e.consume();
            }
        });
    }

    public void open(EditorSurface surface, boolean withReplace) {
        this.targetSurface = surface;
        if (surface == null) {
            return;
        }
        expandReplaceToggle.setSelected(withReplace);
        setVisible(true);
        setManaged(true);
        String existingSelection = "";
        if (surface.hasSelection()) {
            String text = surface.text();
            int start = Math.max(0, surface.selectionStart());
            int end = Math.min(text.length(), surface.selectionEnd());
            String selected = text.substring(start, end);
            if (!selected.contains("\n")) {
                existingSelection = selected;
            }
        }
        if (!existingSelection.isEmpty()) {
            findField.setText(existingSelection);
        }
        refreshMatches(true);
        findField.requestFocus();
        findField.selectAll();
    }

    public void hideBar() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        setManaged(false);
        if (targetSurface != null) {
            targetSurface.clearSearchHighlights();
            targetSurface.requestEditorFocus();
        }
        currentMatches = List.of();
        activeIndex = -1;
    }

    public void updateTarget(EditorSurface surface) {
        if (this.targetSurface != null && this.targetSurface != surface) {
            this.targetSurface.clearSearchHighlights();
        }
        this.targetSurface = surface;
        if (isVisible()) {
            if (surface == null) {
                hideBar();
            } else {
                refreshMatches(false);
            }
        }
    }

    public void refreshIfVisible() {
        if (isVisible() && targetSurface != null) {
            refreshMatches(false);
        }
    }

    private void refreshMatches(boolean selectClosest) {
        if (targetSurface == null) {
            return;
        }
        String query = findField.getText();
        if (query == null || query.isEmpty()) {
            currentMatches = List.of();
            activeIndex = -1;
            matchCountLabel.setText("No results");
            targetSurface.clearSearchHighlights();
            return;
        }
        currentMatches = SearchEngine.findAll(
            targetSurface.text(), query, caseSensitiveToggle.isSelected());
        if (currentMatches.isEmpty()) {
            activeIndex = -1;
            matchCountLabel.setText("No results");
            targetSurface.clearSearchHighlights();
            return;
        }
        if (selectClosest || activeIndex < 0 || activeIndex >= currentMatches.size()) {
            activeIndex = SearchEngine.findNextIndex(currentMatches, targetSurface.caretOffset());
        }
        applyMatchSelection(selectClosest);
    }

    public void findNext() {
        if (targetSurface == null || currentMatches.isEmpty()) {
            refreshMatches(true);
            return;
        }
        activeIndex = (activeIndex + 1) % currentMatches.size();
        applyMatchSelection(true);
    }

    public void findPrevious() {
        if (targetSurface == null || currentMatches.isEmpty()) {
            refreshMatches(true);
            return;
        }
        activeIndex = (activeIndex - 1 + currentMatches.size()) % currentMatches.size();
        applyMatchSelection(true);
    }

    private void replaceCurrent() {
        if (targetSurface == null || currentMatches.isEmpty()) {
            return;
        }
        if (activeIndex < 0 || activeIndex >= currentMatches.size()) {
            activeIndex = 0;
        }
        SearchEngine.SearchMatch match = currentMatches.get(activeIndex);
        String replacement = replaceField.getText() != null ? replaceField.getText() : "";
        targetSurface.replaceRange(match.start(), match.end(), replacement);
        refreshMatches(true);
        if (onFeedback != null) {
            onFeedback.accept("Replaced match");
        }
    }

    private void replaceAll() {
        if (targetSurface == null) {
            return;
        }
        String query = findField.getText();
        if (query == null || query.isEmpty()) {
            return;
        }
        String replacement = replaceField.getText() != null ? replaceField.getText() : "";
        var result = SearchEngine.replaceAll(
            targetSurface.text(), query, replacement, caseSensitiveToggle.isSelected());
        if (result.replacedCount() == 0) {
            return;
        }
        targetSurface.replaceRange(0, targetSurface.text().length(), result.updatedText());
        refreshMatches(false);
        if (onFeedback != null) {
            onFeedback.accept("Replaced " + result.replacedCount() + " occurrence(s)");
        }
    }

    private void applyMatchSelection(boolean scrollToMatch) {
        if (activeIndex < 0 || activeIndex >= currentMatches.size()) {
            matchCountLabel.setText("No results");
            return;
        }
        SearchEngine.SearchMatch match = currentMatches.get(activeIndex);
        matchCountLabel.setText((activeIndex + 1) + " of " + currentMatches.size());
        targetSurface.highlightSearchMatches(currentMatches, activeIndex);
        if (scrollToMatch) {
            targetSurface.selectRange(match.start(), match.end());
        }
    }

    private static Button iconButton(Codicons icon, String tooltip, Runnable action) {
        Button btn = new Button();
        btn.setGraphic(new FontIcon(icon));
        btn.getStyleClass().add("icon-action-button");
        btn.setTooltip(new Tooltip(tooltip));
        btn.setOnAction(e -> action.run());
        return btn;
    }
}
