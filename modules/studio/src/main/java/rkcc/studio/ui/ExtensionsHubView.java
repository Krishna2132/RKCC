package rkcc.studio.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.app.StudioMetadata;
import rkcc.studio.extensions.ExtensionCatalogService;
import rkcc.studio.extensions.ExtensionEntry;
import rkcc.studio.services.NotificationService;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * Dedicated Extensions Hub foundation interface. Presents honest empty/pending states without
 * fabricated extensions, ratings, or download counts, and supports local VSIX manifest inspection.
 */
public final class ExtensionsHubView extends BorderPane {

    private final ExtensionCatalogService catalogService;
    private final NotificationService notificationService;

    private final TextField searchField = new TextField();
    private final ToggleGroup categoryGroup = new ToggleGroup();
    private final VBox listContainer = new VBox(8);
    private final VBox detailsContainer = new VBox(12);

    private ExtensionEntry.Status activeCategory = ExtensionEntry.Status.AVAILABLE;
    private ExtensionCatalogService.VsixInspectionResult lastInspectedVsix;

    public ExtensionsHubView(
        ExtensionCatalogService catalogService,
        NotificationService notificationService
    ) {
        this.catalogService = Objects.requireNonNull(catalogService, "catalogService must not be null");
        this.notificationService = Objects.requireNonNull(
            notificationService, "notificationService must not be null");

        getStyleClass().add("hub-view");
        setTop(buildHeader());
        setCenter(buildBody());

        selectCategory(ExtensionEntry.Status.AVAILABLE);
    }

    public void selectCategory(ExtensionEntry.Status category) {
        this.activeCategory = Objects.requireNonNull(category, "category must not be null");
        for (var toggle : categoryGroup.getToggles()) {
            if (toggle.getUserData() == category) {
                toggle.setSelected(true);
                break;
            }
        }
        refreshList();
        renderDetails();
    }

    public void triggerInstallFromVsix() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Inspect VSIX Package — " + StudioMetadata.APP_NAME);
        chooser.getExtensionFilters().add(
            new FileChooser.ExtensionFilter("VSIX Extension Package (*.vsix)", "*.vsix"));
        File selected = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
        if (selected == null) {
            return;
        }
        try {
            lastInspectedVsix = catalogService.inspectVsixArchive(selected.toPath());
            notificationService.notify(
                NotificationService.Level.INFO,
                "Inspected VSIX manifest: " + lastInspectedVsix.name() + " (" + lastInspectedVsix.version() + ")"
            );
            renderDetails();
        } catch (IOException ex) {
            notificationService.notify(
                NotificationService.Level.ERROR,
                "Failed to inspect VSIX: " + ex.getMessage()
            );
        }
    }

    private VBox buildHeader() {
        FontIcon icon = new FontIcon(Codicons.EXTENSIONS);
        icon.getStyleClass().add("action-row-icon");

        Label title = new Label("Extensions Hub");
        title.getStyleClass().add("welcome-title");
        title.setStyle("-fx-font-size: 20px;");

        Label subtitle = new Label(
            "Modular extension ecosystem foundation — local VSIX inspection & future JavaFX host runtime.");
        subtitle.getStyleClass().add("welcome-subtitle");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button vsixBtn = new Button("Install from VSIX...");
        vsixBtn.setGraphic(new FontIcon(Codicons.NEW_FILE));
        vsixBtn.getStyleClass().add("primary-button");
        vsixBtn.setOnAction(e -> triggerInstallFromVsix());

        Button updatesBtn = new Button("Check for Updates");
        updatesBtn.getStyleClass().add("header-action-button");
        updatesBtn.setOnAction(e -> selectCategory(ExtensionEntry.Status.UPDATE_AVAILABLE));

        HBox topBar = new HBox(12, icon, new VBox(2, title, subtitle), spacer, updatesBtn, vsixBtn);
        topBar.setAlignment(Pos.CENTER_LEFT);

        searchField.setPromptText("Search extensions by name, id, or capability...");
        searchField.getStyleClass().add("studio-input");
        searchField.textProperty().addListener((obs, o, n) -> refreshList());

        HBox tabsRow = new HBox(
            6,
            categoryTab("Installed", ExtensionEntry.Status.INSTALLED),
            categoryTab("Available", ExtensionEntry.Status.AVAILABLE),
            categoryTab("Recommended", ExtensionEntry.Status.RECOMMENDED),
            categoryTab("Updates", ExtensionEntry.Status.UPDATE_AVAILABLE)
        );
        tabsRow.setAlignment(Pos.CENTER_LEFT);

        VBox header = new VBox(12, topBar, searchField, tabsRow);
        header.getStyleClass().add("hub-header");
        header.setPadding(new Insets(20, 24, 14, 24));
        return header;
    }

    private HBox buildBody() {
        ScrollPane listScroll = new ScrollPane(listContainer);
        listScroll.getStyleClass().add("welcome-scroll");
        listScroll.setFitToWidth(true);
        listScroll.setPrefWidth(400);
        listScroll.setMinWidth(300);
        listContainer.setPadding(new Insets(16, 16, 16, 24));

        ScrollPane detailsScroll = new ScrollPane(detailsContainer);
        detailsScroll.getStyleClass().add("welcome-scroll");
        detailsScroll.setFitToWidth(true);
        HBox.setHgrow(detailsScroll, Priority.ALWAYS);
        detailsContainer.setPadding(new Insets(16, 24, 16, 16));

        HBox body = new HBox(0, listScroll, detailsScroll);
        return body;
    }

    private ToggleButton categoryTab(String label, ExtensionEntry.Status status) {
        ToggleButton btn = new ToggleButton(label);
        btn.setToggleGroup(categoryGroup);
        btn.setUserData(status);
        btn.getStyleClass().add("hub-category-tab");
        btn.setOnAction(e -> selectCategory(status));
        return btn;
    }

    private void refreshList() {
        listContainer.getChildren().clear();
        List<ExtensionEntry> entries = catalogService.entriesForCategory(
            activeCategory, searchField.getText());
        if (entries.isEmpty()) {
            VBox emptyPanel = new VBox(8);
            emptyPanel.getStyleClass().add("surface-panel");

            Label title = new Label(emptyTitleForCategory(activeCategory));
            title.getStyleClass().add("empty-state-title");

            Label body = new Label(emptyBodyForCategory(activeCategory));
            body.getStyleClass().add("empty-state-body");
            body.setWrapText(true);

            emptyPanel.getChildren().addAll(title, body);
            listContainer.getChildren().add(emptyPanel);
            return;
        }
        for (ExtensionEntry entry : entries) {
            VBox card = new VBox(4);
            card.getStyleClass().add("surface-panel");
            Label name = new Label(entry.displayName() + "  v" + entry.version());
            name.getStyleClass().add("action-row-title");
            Label desc = new Label(entry.description());
            desc.getStyleClass().add("action-row-subtitle");
            desc.setWrapText(true);
            card.getChildren().addAll(name, desc);
            listContainer.getChildren().add(card);
        }
    }

    private void renderDetails() {
        detailsContainer.getChildren().clear();

        VBox overview = new VBox(10);
        overview.getStyleClass().add("surface-panel");

        if (lastInspectedVsix != null) {
            Label title = new Label("Inspected VSIX: " + lastInspectedVsix.name());
            title.getStyleClass().add("welcome-heading");

            Label meta = new Label(
                "Publisher: " + lastInspectedVsix.publisher()
                    + "  ·  Version: " + lastInspectedVsix.version()
                    + "\nArchive: " + lastInspectedVsix.vsixPath());
            meta.getStyleClass().add("recent-entry-path");
            meta.setWrapText(true);

            Label desc = new Label(lastInspectedVsix.description());
            desc.getStyleClass().add("empty-state-body");
            desc.setWrapText(true);

            overview.getChildren().addAll(title, meta, desc);
        } else {
            Label title = new Label("Extension Details & Architecture Status");
            title.getStyleClass().add("welcome-heading");

            Label desc = new Label(
                "No extensions are installed or fabricated in Milestone 02. "
                    + "Select \"Install from VSIX...\" to inspect an existing .vsix manifest locally.");
            desc.getStyleClass().add("empty-state-body");
            desc.setWrapText(true);
            overview.getChildren().addAll(title, desc);
        }

        // Action controls (honestly disabled pending Milestone 05 extension host)
        HBox controlsRow = new HBox(8);
        controlsRow.getChildren().addAll(
            disabledActionButton("Install (Milestone 05)"),
            disabledActionButton("Uninstall (Milestone 05)"),
            disabledActionButton("Enable (Milestone 05)"),
            disabledActionButton("Disable (Milestone 05)")
        );

        VBox compatibilityBox = new VBox(6);
        compatibilityBox.getStyleClass().add("surface-panel");
        Label compatTitle = new Label("Compatibility & Capture Pipeline");
        compatTitle.getStyleClass().add("section-heading");
        Label compatBody = new Label(
            "• VS Code extensions cannot execute natively inside JavaFX.\n"
                + "• Supervisor Requirement: A dedicated script for capturing VS Code extensions and translating/bridging compatible manifests is planned for Milestone 05.\n"
                + "• Local Extension Directory: " + catalogService.extensionsDirectory());
        compatBody.getStyleClass().add("empty-state-body");
        compatBody.setWrapText(true);
        compatibilityBox.getChildren().addAll(compatTitle, compatBody);

        VBox settingsBox = new VBox(6);
        settingsBox.getStyleClass().add("surface-panel");
        Label settingsTitle = new Label("Extension Settings");
        settingsTitle.getStyleClass().add("section-heading");
        Label settingsBody = new Label(
            "Per-extension configuration schemas (Jackson JSON) will appear here once extension manifest loading is implemented in Milestone 05.");
        settingsBody.getStyleClass().add("empty-state-body");
        settingsBody.setWrapText(true);
        settingsBox.getChildren().addAll(settingsTitle, settingsBody);

        detailsContainer.getChildren().addAll(overview, controlsRow, compatibilityBox, settingsBox);
    }

    private static Button disabledActionButton(String label) {
        Button btn = new Button(label);
        btn.getStyleClass().add("header-action-button");
        btn.setDisable(true);
        return btn;
    }

    private static String emptyTitleForCategory(ExtensionEntry.Status status) {
        return switch (status) {
            case INSTALLED -> "No Installed Extensions";
            case AVAILABLE -> "Extension Catalog Pending (Milestone 05)";
            case RECOMMENDED -> "No Recommended Extensions";
            case UPDATE_AVAILABLE -> "No Extension Updates Available";
        };
    }

    private static String emptyBodyForCategory(ExtensionEntry.Status status) {
        return switch (status) {
            case INSTALLED -> "Extensions installed into your local RKCC Studio extensions directory will appear here.";
            case AVAILABLE -> "Marketplace and captured extension manifests are planned for Milestone 05. RKCC Studio never displays fabricated publishers, ratings, or download counts.";
            case RECOMMENDED -> "Language recommendations for Java, C/C++, and Python will appear once the Milestone 05 extension registry is connected.";
            case UPDATE_AVAILABLE -> "Everything is up to date — no installed extensions require updates.";
        };
    }
}
