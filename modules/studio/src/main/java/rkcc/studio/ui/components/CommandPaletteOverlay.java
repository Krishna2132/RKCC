package rkcc.studio.ui.components;

import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.commands.StudioCommand;

import java.util.List;
import java.util.Objects;

/**
 * Centered searchable Command Palette overlay backed by {@link CommandRegistry}.
 */
public final class CommandPaletteOverlay extends StackPane {

    private final CommandRegistry commandRegistry;
    private final TextField searchField = new TextField();
    private final ListView<StudioCommand> resultsList = new ListView<>();
    private Runnable onClosed;

    public CommandPaletteOverlay(CommandRegistry commandRegistry, Runnable onClosed) {
        this.commandRegistry = Objects.requireNonNull(commandRegistry, "commandRegistry must not be null");
        this.onClosed = onClosed;

        getStyleClass().add("command-palette-backdrop");
        setVisible(false);
        setManaged(false);
        setAlignment(Pos.TOP_CENTER);
        setPadding(new javafx.geometry.Insets(58, 24, 24, 24));

        setOnMouseClicked(e -> {
            if (e.getTarget() == this) {
                hidePalette();
            }
        });

        searchField.setPromptText("Type a command name or category...");
        searchField.getStyleClass().add("command-palette-input");

        resultsList.getStyleClass().add("command-palette-list");
        resultsList.setPrefHeight(340);
        resultsList.setCellFactory(list -> new CommandCell());

        VBox card = new VBox(8, searchField, resultsList);
        card.getStyleClass().add("command-palette-box");
        card.setMaxWidth(620);
        card.setMaxHeight(410);

        getChildren().add(card);

        searchField.textProperty().addListener((obs, o, query) -> refreshResults(query));
        searchField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                hidePalette();
                e.consume();
            } else if (e.getCode() == KeyCode.DOWN) {
                if (!resultsList.getItems().isEmpty()) {
                    int next = Math.min(
                        resultsList.getItems().size() - 1,
                        resultsList.getSelectionModel().getSelectedIndex() + 1);
                    resultsList.getSelectionModel().select(next);
                    resultsList.scrollTo(next);
                }
                e.consume();
            } else if (e.getCode() == KeyCode.UP) {
                if (!resultsList.getItems().isEmpty()) {
                    int prev = Math.max(0, resultsList.getSelectionModel().getSelectedIndex() - 1);
                    resultsList.getSelectionModel().select(prev);
                    resultsList.scrollTo(prev);
                }
                e.consume();
            } else if (e.getCode() == KeyCode.ENTER) {
                executeSelected();
                e.consume();
            }
        });

        resultsList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 1 || e.getClickCount() == 2) {
                executeSelected();
            }
        });
        resultsList.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                executeSelected();
                e.consume();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                hidePalette();
                e.consume();
            }
        });
    }

    public void openPalette() {
        searchField.clear();
        refreshResults("");
        setVisible(true);
        setManaged(true);
        searchField.requestFocus();
    }

    public void hidePalette() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        setManaged(false);
        if (onClosed != null) {
            onClosed.run();
        }
    }

    private void refreshResults(String query) {
        List<StudioCommand> matches = commandRegistry.search(query);
        resultsList.setItems(FXCollections.observableArrayList(matches));
        if (!matches.isEmpty()) {
            resultsList.getSelectionModel().selectFirst();
        }
    }

    private void executeSelected() {
        StudioCommand selected = resultsList.getSelectionModel().getSelectedItem();
        if (selected == null || !selected.isAvailableNow()) {
            return;
        }
        hidePalette();
        commandRegistry.execute(selected.id());
    }

    private static final class CommandCell extends ListCell<StudioCommand> {
        @Override
        protected void updateItem(StudioCommand cmd, boolean empty) {
            super.updateItem(cmd, empty);
            if (empty || cmd == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label categoryLabel = new Label(cmd.category() + ": ");
            categoryLabel.getStyleClass().add("command-category-label");

            Label titleLabel = new Label(cmd.title());
            titleLabel.getStyleClass().add("command-title-label");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            HBox row = new HBox(4, categoryLabel, titleLabel, spacer);
            row.setAlignment(Pos.CENTER_LEFT);
            if (!cmd.implemented()) {
                Label pending = new Label(
                    cmd.plannedMilestone() != null ? cmd.plannedMilestone() : "Pending");
                pending.getStyleClass().add("pending-badge");
                row.getChildren().add(pending);
                row.setOpacity(0.58);
            } else if (!cmd.isAvailableNow()) {
                Label unavailable = new Label("Unavailable");
                unavailable.getStyleClass().add("shortcut-badge");
                row.getChildren().add(unavailable);
                row.setOpacity(0.58);
            } else if (!cmd.shortcutHint().isBlank()) {
                row.getChildren().add(new ShortcutBadge(cmd.shortcutHint()));
            }
            setGraphic(row);
        }
    }
}
