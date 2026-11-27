package rkcc.studio.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import rkcc.studio.app.StudioMetadata;
import rkcc.studio.settings.EditorPreferences;

import java.util.Objects;

/**
 * Interactive IDE settings panel wired directly to {@link EditorPreferences}.
 */
public final class SettingsView extends ScrollPane {

    public SettingsView(EditorPreferences preferences) {
        Objects.requireNonNull(preferences, "preferences must not be null");
        getStyleClass().add("welcome-scroll");
        setFitToWidth(true);

        VBox content = new VBox(20);
        content.setPadding(new Insets(28, 40, 28, 40));
        content.setMaxWidth(760);

        Label heading = new Label("Settings");
        heading.getStyleClass().add("welcome-title");
        heading.setStyle("-fx-font-size: 22px;");

        Label sub = new Label("Live editor preferences for the current RKCC Studio session.");
        sub.getStyleClass().add("welcome-subtitle");

        // Font size section
        Label fontTitle = new Label("Editor Font Size");
        fontTitle.getStyleClass().add("section-heading");

        Label fontValueLabel = new Label((int) preferences.fontSize() + " px");
        fontValueLabel.getStyleClass().add("shortcut-badge");

        Slider fontSlider = new Slider(
            EditorPreferences.MIN_FONT_SIZE,
            EditorPreferences.MAX_FONT_SIZE,
            preferences.fontSize()
        );
        fontSlider.setMajorTickUnit(2);
        fontSlider.setSnapToTicks(true);
        fontSlider.setPrefWidth(260);
        fontSlider.valueProperty().bindBidirectional(preferences.fontSizeProperty());
        preferences.fontSizeProperty().addListener((obs, o, n) ->
            fontValueLabel.setText(n.intValue() + " px"));

        Button resetFontBtn = new Button("Reset (14 px)");
        resetFontBtn.getStyleClass().add("header-action-button");
        resetFontBtn.setOnAction(e -> preferences.resetZoom());

        HBox fontControls = new HBox(12, fontSlider, fontValueLabel, resetFontBtn);
        fontControls.setAlignment(Pos.CENTER_LEFT);
        VBox fontCard = new VBox(8, fontTitle, fontControls);
        fontCard.getStyleClass().add("surface-panel");

        // Indentation & Editing
        Label editTitle = new Label("Editing & Indentation");
        editTitle.getStyleClass().add("section-heading");

        CheckBox wordWrapBox = new CheckBox("Word Wrap (wrap long lines inside viewport)");
        wordWrapBox.getStyleClass().add("studio-checkbox");
        wordWrapBox.selectedProperty().bindBidirectional(preferences.wordWrapProperty());

        CheckBox insertSpacesBox = new CheckBox("Insert Spaces on Tab");
        insertSpacesBox.getStyleClass().add("studio-checkbox");
        insertSpacesBox.selectedProperty().bindBidirectional(preferences.insertSpacesProperty());

        CheckBox autoSaveBox = new CheckBox("Auto Save file-backed buffers on editor focus loss");
        autoSaveBox.getStyleClass().add("studio-checkbox");
        autoSaveBox.selectedProperty().bindBidirectional(preferences.autoSaveProperty());

        CheckBox focusModeBox = new CheckBox("Focus Mode (collapse sidebar and developer dock)");
        focusModeBox.getStyleClass().add("studio-checkbox");
        focusModeBox.selectedProperty().bindBidirectional(preferences.focusModeProperty());

        ComboBox<Integer> tabSizeBox = new ComboBox<>();
        tabSizeBox.getItems().addAll(2, 4, 8);
        tabSizeBox.setValue(preferences.tabWidth());
        tabSizeBox.getStyleClass().add("studio-combo");
        tabSizeBox.valueProperty().addListener((obs, o, n) -> {
            if (n != null) {
                preferences.setTabWidth(n);
            }
        });
        HBox tabSizeRow = new HBox(10, new Label("Tab Size:"), tabSizeBox);
        tabSizeRow.setAlignment(Pos.CENTER_LEFT);

        VBox editCard = new VBox(10, editTitle, wordWrapBox, insertSpacesBox, tabSizeRow, autoSaveBox, focusModeBox);
        editCard.getStyleClass().add("surface-panel");

        // Appearance
        Label themeTitle = new Label("Appearance");
        themeTitle.getStyleClass().add("section-heading");
        Label themeInfo = new Label(
            "Active Theme: " + StudioMetadata.THEME_NAME
                + " (Persistent JSON settings export via Jackson planned for Milestone 03)");
        themeInfo.getStyleClass().add("empty-state-body");
        themeInfo.setWrapText(true);
        VBox themeCard = new VBox(8, themeTitle, themeInfo);
        themeCard.getStyleClass().add("surface-panel");

        content.getChildren().addAll(heading, sub, fontCard, editCard, themeCard);
        setContent(content);
    }
}
