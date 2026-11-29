package rkcc.studio.settings;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;

/**
 * Observable runtime preferences shared across menus, editor surfaces, and settings UI.
 */
public final class EditorPreferences {

    public static final double DEFAULT_FONT_SIZE = 14.0;
    public static final double MIN_FONT_SIZE = 10.0;
    public static final double MAX_FONT_SIZE = 28.0;

    private final DoubleProperty fontSize = new SimpleDoubleProperty(DEFAULT_FONT_SIZE);
    private final BooleanProperty wordWrap = new SimpleBooleanProperty(false);
    private final IntegerProperty tabWidth = new SimpleIntegerProperty(4);
    private final BooleanProperty insertSpaces = new SimpleBooleanProperty(true);
    private final BooleanProperty autoSave = new SimpleBooleanProperty(false);
    private final BooleanProperty focusMode = new SimpleBooleanProperty(false);
    private final BooleanProperty showHiddenFiles = new SimpleBooleanProperty(false);

    public DoubleProperty fontSizeProperty() {
        return fontSize;
    }

    public double fontSize() {
        return fontSize.get();
    }

    public void setFontSize(double value) {
        double clamped = Math.max(MIN_FONT_SIZE, Math.min(MAX_FONT_SIZE, value));
        fontSize.set(clamped);
    }

    public void zoomIn() {
        setFontSize(fontSize() + 1.0);
    }

    public void zoomOut() {
        setFontSize(fontSize() - 1.0);
    }

    public void resetZoom() {
        setFontSize(DEFAULT_FONT_SIZE);
    }

    public BooleanProperty wordWrapProperty() {
        return wordWrap;
    }

    public boolean isWordWrap() {
        return wordWrap.get();
    }

    public void setWordWrap(boolean wrap) {
        wordWrap.set(wrap);
    }

    public IntegerProperty tabWidthProperty() {
        return tabWidth;
    }

    public int tabWidth() {
        return tabWidth.get();
    }

    public void setTabWidth(int width) {
        tabWidth.set(Math.max(2, Math.min(8, width)));
    }

    public BooleanProperty insertSpacesProperty() {
        return insertSpaces;
    }

    public boolean isInsertSpaces() {
        return insertSpaces.get();
    }

    public void setInsertSpaces(boolean spaces) {
        insertSpaces.set(spaces);
    }

    public BooleanProperty autoSaveProperty() {
        return autoSave;
    }

    public boolean isAutoSave() {
        return autoSave.get();
    }

    public void setAutoSave(boolean enabled) {
        autoSave.set(enabled);
    }

    public BooleanProperty focusModeProperty() {
        return focusMode;
    }

    public boolean isFocusMode() {
        return focusMode.get();
    }

    public void setFocusMode(boolean enabled) {
        focusMode.set(enabled);
    }

    public BooleanProperty showHiddenFilesProperty() {
        return showHiddenFiles;
    }

    public boolean isShowHiddenFiles() {
        return showHiddenFiles.get();
    }

    public void setShowHiddenFiles(boolean show) {
        showHiddenFiles.set(show);
    }

    public String indentationSummary() {
        return (isInsertSpaces() ? "Spaces: " : "Tabs: ") + tabWidth();
    }
}
