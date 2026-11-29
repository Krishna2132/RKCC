package rkcc.studio.ui.editor;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import org.fxmisc.richtext.util.UndoUtils;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.commands.StudioCommands;
import rkcc.studio.editor.DocumentModel;
import rkcc.studio.editor.EditorSurface;
import rkcc.studio.editor.LineEnding;
import rkcc.studio.editor.SearchEngine;
import rkcc.studio.editor.TextEditOperations;
import rkcc.studio.settings.EditorPreferences;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * RichTextFX-backed implementation of {@link EditorSurface} bound to a {@link DocumentModel}.
 */
public final class RichTextEditorSurface implements EditorSurface {

    private final DocumentModel document;
    private final EditorPreferences preferences;
    private final CodeArea codeArea = new CodeArea();
    private final VirtualizedScrollPane<CodeArea> scrollPane = new VirtualizedScrollPane<>(codeArea);
    private final BooleanProperty hasSelectionProp = new SimpleBooleanProperty(false);
    private final BooleanProperty undoAvailableProp = new SimpleBooleanProperty(false);
    private final BooleanProperty redoAvailableProp = new SimpleBooleanProperty(false);

    private int expandLevel;
    private int savedBeforeExpandAnchor;
    private int savedBeforeExpandCaret;

    public RichTextEditorSurface(
        DocumentModel document,
        EditorPreferences preferences,
        CommandRegistry commandRegistry,
        Runnable onStateChanged,
        Runnable onFocusLost
    ) {
        this.document = Objects.requireNonNull(document, "document must not be null");
        this.preferences = Objects.requireNonNull(preferences, "preferences must not be null");
        Objects.requireNonNull(commandRegistry, "commandRegistry must not be null");

        codeArea.getStyleClass().add("studio-code-area");
        codeArea.setParagraphGraphicFactory(LineNumberFactory.get(codeArea));
        @SuppressWarnings("unchecked")
        var plainUndo = (org.fxmisc.undo.UndoManager<java.util.List<org.fxmisc.richtext.model.RichTextChange<java.util.Collection<String>, String, java.util.Collection<String>>>>)
            (org.fxmisc.undo.UndoManager<?>) UndoUtils.plainTextUndoManager(codeArea);
        codeArea.setUndoManager(plainUndo);

        if (!document.currentText().isEmpty()) {
            codeArea.replaceText(document.currentText());
        }
        codeArea.getUndoManager().forgetHistory();

        int safeAnchor = Math.min(document.anchorOffset(), codeArea.getLength());
        int safeCaret = Math.min(document.caretOffset(), codeArea.getLength());
        codeArea.selectRange(safeAnchor, safeCaret);

        applyFontSize(preferences.fontSize());
        codeArea.setWrapText(preferences.isWordWrap());

        preferences.fontSizeProperty().addListener((obs, o, n) -> applyFontSize(n.doubleValue()));
        preferences.wordWrapProperty().addListener((obs, o, n) -> codeArea.setWrapText(n));

        codeArea.textProperty().addListener((obs, oldText, newText) -> {
            document.updateText(newText);
            expandLevel = 0;
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });

        codeArea.selectionProperty().addListener((obs, oldSel, newSel) -> {
            hasSelectionProp.set(newSel != null && newSel.getLength() > 0);
            document.updateSelection(codeArea.getAnchor(), codeArea.getCaretPosition());
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });

        codeArea.caretPositionProperty().addListener((obs, oldPos, newPos) -> {
            document.updateSelection(codeArea.getAnchor(), codeArea.getCaretPosition());
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });

        codeArea.getUndoManager().undoAvailableProperty().addListener((obs, o, n) -> {
            undoAvailableProp.set(Boolean.TRUE.equals(n));
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });
        codeArea.getUndoManager().redoAvailableProperty().addListener((obs, o, n) -> {
            redoAvailableProp.set(Boolean.TRUE.equals(n));
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });

        codeArea.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (Boolean.FALSE.equals(isFocused) && onFocusLost != null) {
                onFocusLost.run();
            }
        });

        installEditingKeyHandlers();
        installContextMenu(commandRegistry);
    }

    public DocumentModel document() {
        return document;
    }

    public VirtualizedScrollPane<CodeArea> viewNode() {
        return scrollPane;
    }

    public CodeArea codeArea() {
        return codeArea;
    }

    public boolean isEditorFocused() {
        return codeArea.isFocused();
    }

    public int currentLine() {
        return codeArea.getCurrentParagraph() + 1;
    }

    public int currentColumn() {
        return codeArea.getCaretColumn() + 1;
    }

    public int selectedCharacterCount() {
        return codeArea.getSelection().getLength();
    }

    private void installEditingKeyHandlers() {
        codeArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.TAB && !event.isControlDown() && !event.isAltDown()) {
                if (event.isShiftDown()) {
                    unindentSelectionOrLine();
                } else {
                    indentSelectionOrLine();
                }
                event.consume();
                return;
            }
            if (event.getCode() == KeyCode.ENTER && !event.isControlDown() && !event.isAltDown() && !event.isShiftDown()) {
                String indent = TextEditOperations.computeAutoIndentForNewline(
                    codeArea.getText(),
                    codeArea.getSelection().getStart(),
                    preferences.tabWidth(),
                    preferences.isInsertSpaces()
                );
                codeArea.replaceSelection("\n" + indent);
                codeArea.requestFollowCaret();
                event.consume();
            }
        });
    }

    private void installContextMenu(CommandRegistry registry) {
        ContextMenu menu = new ContextMenu();
        menu.getStyleClass().add("studio-context-menu");

        MenuItem undoItem = menuItem("Undo", Codicons.DISCARD, () -> registry.execute(StudioCommands.UNDO));
        undoItem.disableProperty().bind(undoAvailableProp.not());

        MenuItem redoItem = menuItem("Redo", Codicons.REDO, () -> registry.execute(StudioCommands.REDO));
        redoItem.disableProperty().bind(redoAvailableProp.not());

        MenuItem cutItem = menuItem("Cut", Codicons.DIFF_REMOVED, () -> registry.execute(StudioCommands.CUT));
        cutItem.disableProperty().bind(hasSelectionProp.not());

        MenuItem copyItem = menuItem("Copy", Codicons.FILES, () -> registry.execute(StudioCommands.COPY));
        copyItem.disableProperty().bind(hasSelectionProp.not());

        MenuItem pasteItem = menuItem("Paste", Codicons.CLIPPY, () -> registry.execute(StudioCommands.PASTE));

        MenuItem selectAllItem = menuItem("Select All", Codicons.LIST_SELECTION, () -> registry.execute(StudioCommands.SELECT_ALL));
        selectAllItem.disableProperty().bind(Bindings.createBooleanBinding(
            () -> codeArea.getLength() == 0, codeArea.lengthProperty()));

        MenuItem findItem = menuItem("Find", Codicons.SEARCH, () -> registry.execute(StudioCommands.FIND));
        MenuItem replaceItem = menuItem("Replace", Codicons.REPLACE, () -> registry.execute(StudioCommands.REPLACE));
        MenuItem goToLineItem = menuItem("Go to Line...", Codicons.ARROW_RIGHT, () -> registry.execute(StudioCommands.GO_TO_LINE));
        MenuItem wordWrapItem = menuItem("Toggle Word Wrap", Codicons.WORD_WRAP, () -> registry.execute(StudioCommands.TOGGLE_WORD_WRAP));

        menu.setOnShowing(e -> {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            pasteItem.setDisable(!clipboard.hasString() || clipboard.getString() == null || clipboard.getString().isEmpty());
        });

        menu.getItems().addAll(
            undoItem,
            redoItem,
            new SeparatorMenuItem(),
            cutItem,
            copyItem,
            pasteItem,
            new SeparatorMenuItem(),
            selectAllItem,
            new SeparatorMenuItem(),
            findItem,
            replaceItem,
            goToLineItem,
            new SeparatorMenuItem(),
            wordWrapItem
        );

        codeArea.setContextMenu(menu);
        codeArea.setOnMousePressed(e -> {
            if (e.getButton() == MouseButton.SECONDARY) {
                codeArea.requestFocus();
            }
        });
    }

    private static MenuItem menuItem(String label, Codicons icon, Runnable action) {
        MenuItem item = new MenuItem(label);
        FontIcon graphic = new FontIcon(icon);
        graphic.getStyleClass().add("menu-icon");
        item.setGraphic(graphic);
        item.setOnAction(e -> action.run());
        return item;
    }

    @Override
    public void cut() {
        String selected = codeArea.getSelectedText();
        if (selected == null || selected.isEmpty()) {
            return;
        }
        writeSystemClipboard(selected);
        codeArea.replaceSelection("");
        codeArea.requestFollowCaret();
    }

    @Override
    public void copy() {
        String selected = codeArea.getSelectedText();
        if (selected == null || selected.isEmpty()) {
            return;
        }
        writeSystemClipboard(selected);
    }

    @Override
    public void paste() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        if (!clipboard.hasString()) {
            return;
        }
        String raw = clipboard.getString();
        if (raw == null || raw.isEmpty()) {
            return;
        }
        String normalized = LineEnding.normalizeToLf(raw);
        codeArea.replaceSelection(normalized);
        codeArea.requestFollowCaret();
    }

    private static void writeSystemClipboard(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    @Override
    public void selectAll() {
        codeArea.selectAll();
    }

    @Override
    public void undo() {
        if (canUndo()) {
            codeArea.undo();
            codeArea.requestFollowCaret();
        }
    }

    @Override
    public void redo() {
        if (canRedo()) {
            codeArea.redo();
            codeArea.requestFollowCaret();
        }
    }

    @Override
    public boolean canUndo() {
        return codeArea.isUndoAvailable();
    }

    @Override
    public boolean canRedo() {
        return codeArea.isRedoAvailable();
    }

    @Override
    public boolean hasSelection() {
        return codeArea.getSelection().getLength() > 0;
    }

    @Override
    public void indentSelectionOrLine() {
        var sel = codeArea.getSelection();
        var result = TextEditOperations.indentLines(
            codeArea.getText(),
            sel.getStart(),
            sel.getEnd(),
            preferences.tabWidth(),
            preferences.isInsertSpaces()
        );
        applyWholeTextOperation(result);
    }

    @Override
    public void unindentSelectionOrLine() {
        var sel = codeArea.getSelection();
        var result = TextEditOperations.unindentLines(
            codeArea.getText(),
            sel.getStart(),
            sel.getEnd(),
            preferences.tabWidth()
        );
        applyWholeTextOperation(result);
    }

    @Override
    public void duplicateCurrentLine() {
        var result = TextEditOperations.duplicateLine(codeArea.getText(), codeArea.getCaretPosition());
        applyWholeTextOperation(result);
    }

    @Override
    public void moveLineUp() {
        var result = TextEditOperations.moveLineUp(codeArea.getText(), codeArea.getCaretPosition());
        applyWholeTextOperation(result);
    }

    @Override
    public void moveLineDown() {
        var result = TextEditOperations.moveLineDown(codeArea.getText(), codeArea.getCaretPosition());
        applyWholeTextOperation(result);
    }

    @Override
    public void expandSelection() {
        var sel = codeArea.getSelection();
        String text = codeArea.getText();
        if (text.isEmpty()) {
            return;
        }
        if (expandLevel == 0) {
            savedBeforeExpandAnchor = codeArea.getAnchor();
            savedBeforeExpandCaret = codeArea.getCaretPosition();
            if (sel.getLength() == 0) {
                codeArea.selectWord();
                expandLevel = 1;
                return;
            }
        }
        int lineStart = TextEditOperations.lineStart(text, sel.getStart());
        int lineEnd = TextEditOperations.lineEnd(text, sel.getEnd());
        if (sel.getStart() > lineStart || sel.getEnd() < lineEnd) {
            codeArea.selectRange(lineStart, lineEnd);
            expandLevel = 2;
            return;
        }
        codeArea.selectAll();
        expandLevel = 3;
    }

    @Override
    public void shrinkSelection() {
        if (expandLevel <= 0) {
            return;
        }
        if (expandLevel == 3) {
            String text = codeArea.getText();
            int lineStart = TextEditOperations.lineStart(text, savedBeforeExpandCaret);
            int lineEnd = TextEditOperations.lineEnd(text, savedBeforeExpandCaret);
            codeArea.selectRange(lineStart, lineEnd);
            expandLevel = 2;
        } else if (expandLevel == 2) {
            codeArea.selectRange(savedBeforeExpandAnchor, savedBeforeExpandCaret);
            codeArea.selectWord();
            expandLevel = 1;
        } else {
            codeArea.selectRange(savedBeforeExpandAnchor, savedBeforeExpandCaret);
            expandLevel = 0;
        }
    }

    @Override
    public void toggleLineComment() {
        String prefix = document.languageMode().lineCommentPrefix();
        if (prefix == null) {
            prefix = "//";
        }
        var sel = codeArea.getSelection();
        var result = TextEditOperations.toggleLineComment(
            codeArea.getText(),
            sel.getStart(),
            sel.getEnd(),
            prefix
        );
        applyWholeTextOperation(result);
    }

    private void applyWholeTextOperation(TextEditOperations.TextChangeResult result) {
        if (Objects.equals(result.text(), codeArea.getText())) {
            return;
        }
        codeArea.getUndoManager().preventMerge();
        codeArea.replaceText(0, codeArea.getLength(), result.text());
        int safeStart = Math.min(result.selectionStart(), codeArea.getLength());
        int safeEnd = Math.min(result.selectionEnd(), codeArea.getLength());
        codeArea.selectRange(safeStart, safeEnd);
        codeArea.requestFollowCaret();
        codeArea.getUndoManager().preventMerge();
    }

    @Override
    public void toggleWordWrap() {
        setWordWrap(!isWordWrap());
    }

    @Override
    public boolean isWordWrap() {
        return codeArea.isWrapText();
    }

    @Override
    public void setWordWrap(boolean wrap) {
        preferences.setWordWrap(wrap);
        codeArea.setWrapText(wrap);
    }

    @Override
    public void setEditorFontSize(double fontSize) {
        applyFontSize(fontSize);
    }

    private void applyFontSize(double fontSize) {
        codeArea.setStyle("-fx-font-size: " + fontSize + "px;");
    }

    @Override
    public void goToLine(int oneBasedLine, int oneBasedColumn) {
        int targetOffset = TextEditOperations.offsetForLineColumn(
            codeArea.getText(), oneBasedLine, oneBasedColumn);
        codeArea.moveTo(targetOffset);
        codeArea.requestFollowCaret();
        codeArea.requestFocus();
    }

    @Override
    public void selectRange(int startOffset, int endOffset) {
        int safeStart = Math.max(0, Math.min(startOffset, codeArea.getLength()));
        int safeEnd = Math.max(safeStart, Math.min(endOffset, codeArea.getLength()));
        codeArea.selectRange(safeStart, safeEnd);
        codeArea.requestFollowCaret();
    }

    @Override
    public void replaceRange(int startOffset, int endOffset, String replacement) {
        int safeStart = Math.max(0, Math.min(startOffset, codeArea.getLength()));
        int safeEnd = Math.max(safeStart, Math.min(endOffset, codeArea.getLength()));
        codeArea.getUndoManager().preventMerge();
        codeArea.replaceText(safeStart, safeEnd, replacement != null ? replacement : "");
        codeArea.getUndoManager().preventMerge();
    }

    @Override
    public void highlightSearchMatches(List<SearchEngine.SearchMatch> matches, int activeIndex) {
        int length = codeArea.getLength();
        if (length == 0 || matches == null || matches.isEmpty()) {
            clearSearchHighlights();
            return;
        }
        StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
        int cursor = 0;
        for (int i = 0; i < matches.size(); i++) {
            SearchEngine.SearchMatch match = matches.get(i);
            int start = Math.max(cursor, Math.min(match.start(), length));
            int end = Math.max(start, Math.min(match.end(), length));
            if (start > cursor) {
                builder.add(Collections.emptyList(), start - cursor);
            }
            if (end > start) {
                String styleClass = (i == activeIndex) ? "search-match-active" : "search-match";
                builder.add(Collections.singleton(styleClass), end - start);
            }
            cursor = end;
        }
        if (cursor < length) {
            builder.add(Collections.emptyList(), length - cursor);
        }
        codeArea.setStyleSpans(0, builder.create());
    }

    @Override
    public void clearSearchHighlights() {
        if (codeArea.getLength() > 0) {
            codeArea.setStyle(0, codeArea.getLength(), Collections.emptyList());
        }
    }

    @Override
    public String text() {
        return codeArea.getText();
    }

    @Override
    public int caretOffset() {
        return codeArea.getCaretPosition();
    }

    @Override
    public int selectionStart() {
        return codeArea.getSelection().getStart();
    }

    @Override
    public int selectionEnd() {
        return codeArea.getSelection().getEnd();
    }

    @Override
    public void requestEditorFocus() {
        Platform.runLater(codeArea::requestFocus);
    }

    @Override
    public void reloadExternalContent(String newText) {
        String safeText = newText != null ? newText : "";
        int previousCaret = Math.max(0, Math.min(codeArea.getCaretPosition(), safeText.length()));
        codeArea.replaceText(safeText);
        codeArea.getUndoManager().forgetHistory();
        codeArea.getUndoManager().mark();
        codeArea.moveTo(previousCaret);
        codeArea.requestFollowCaret();
    }

    public void markSavedSnapshot() {
        codeArea.getUndoManager().mark();
    }
}
