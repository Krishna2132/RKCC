package rkcc.studio.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.app.StudioMetadata;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.commands.StudioCommands;
import rkcc.studio.editor.DocumentManager;
import rkcc.studio.editor.DocumentModel;
import rkcc.studio.editor.LanguageMode;
import rkcc.studio.settings.EditorPreferences;
import rkcc.studio.ui.components.FindReplaceBar;
import rkcc.studio.ui.components.GoToLineBar;
import rkcc.studio.ui.editor.RichTextEditorSurface;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Multi-tab workspace center host managing open documents, special hub tabs (Welcome, Extensions, Settings),
 * Find/Replace, Go to Line, and empty editor state.
 */
public final class EditorWorkspacePane extends BorderPane {

    public enum SpecialViewKind {
        WELCOME,
        EXTENSIONS,
        SETTINGS
    }

    private final DocumentManager documentManager;
    private final EditorPreferences preferences;
    private final CommandRegistry commandRegistry;
    private final Runnable onStateChanged;
    private final Function<DocumentModel, Boolean> saveHandler;
    private final Runnable onAutoSaveFocusLost;

    private final HBox tabStrip = new HBox(0);
    private final ScrollPane tabScroll = new ScrollPane(tabStrip);
    private final StackPane centerContainer = new StackPane();
    private final FindReplaceBar findReplaceBar;
    private final GoToLineBar goToLineBar = new GoToLineBar();
    private final VBox emptyStatePane;

    private final Map<UUID, RichTextEditorSurface> surfacesByDocId = new LinkedHashMap<>();

    private WelcomeView welcomeView;
    private Node extensionsView;
    private Node settingsView;
    private SpecialViewKind activeSpecialView = SpecialViewKind.WELCOME;

    public EditorWorkspacePane(
        DocumentManager documentManager,
        EditorPreferences preferences,
        CommandRegistry commandRegistry,
        Runnable onStateChanged,
        Function<DocumentModel, Boolean> saveHandler,
        Runnable onAutoSaveFocusLost,
        java.util.function.Consumer<String> onFindFeedback
    ) {
        this.documentManager = Objects.requireNonNull(documentManager, "documentManager must not be null");
        this.preferences = Objects.requireNonNull(preferences, "preferences must not be null");
        this.commandRegistry = Objects.requireNonNull(commandRegistry, "commandRegistry must not be null");
        this.onStateChanged = Objects.requireNonNull(onStateChanged, "onStateChanged must not be null");
        this.saveHandler = Objects.requireNonNull(saveHandler, "saveHandler must not be null");
        this.onAutoSaveFocusLost = onAutoSaveFocusLost;
        this.findReplaceBar = new FindReplaceBar(onFindFeedback);
        this.emptyStatePane = buildEmptyStatePane();

        tabStrip.getStyleClass().add("editor-tab-strip");
        tabStrip.setAlignment(Pos.CENTER_LEFT);

        tabScroll.getStyleClass().add("editor-tab-scroll");
        tabScroll.setFitToHeight(true);
        tabScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        tabScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        VBox topOverlayBars = new VBox(4, findReplaceBar, goToLineBar);
        topOverlayBars.setPickOnBounds(false);
        StackPane.setAlignment(topOverlayBars, Pos.TOP_RIGHT);
        StackPane.setMargin(topOverlayBars, new javafx.geometry.Insets(8, 18, 0, 18));

        VBox topContainer = new VBox(tabScroll);
        topContainer.getStyleClass().add("editor-tabs-container");
        setTop(topContainer);

        centerContainer.getChildren().add(emptyStatePane);
        centerContainer.getChildren().add(topOverlayBars);
        setCenter(centerContainer);
    }

    public void attachSpecialViews(WelcomeView welcomeView, Node extensionsView, Node settingsView) {
        this.welcomeView = Objects.requireNonNull(welcomeView, "welcomeView must not be null");
        this.extensionsView = Objects.requireNonNull(extensionsView, "extensionsView must not be null");
        this.settingsView = Objects.requireNonNull(settingsView, "settingsView must not be null");
        showSpecialView(SpecialViewKind.WELCOME);
    }

    public void openOrSelectDocument(DocumentModel doc) {
        Objects.requireNonNull(doc, "doc must not be null");
        surfacesByDocId.computeIfAbsent(doc.id(), id -> new RichTextEditorSurface(
            doc,
            preferences,
            commandRegistry,
            () -> {
                refreshTabs();
                findReplaceBar.refreshIfVisible();
                onStateChanged.run();
            },
            onAutoSaveFocusLost
        ));
        documentManager.setActiveDocument(doc);
        activeSpecialView = null;
        renderActiveContent();
    }

    public void showSpecialView(SpecialViewKind kind) {
        this.activeSpecialView = kind;
        findReplaceBar.hideBar();
        goToLineBar.hideBar();
        renderActiveContent();
    }

    public Optional<SpecialViewKind> activeSpecialView() {
        return Optional.ofNullable(activeSpecialView);
    }

    public Optional<RichTextEditorSurface> activeEditorSurface() {
        if (activeSpecialView != null) {
            return Optional.empty();
        }
        return documentManager.activeDocument().map(doc -> surfacesByDocId.get(doc.id()));
    }

    public void openFind(boolean withReplace) {
        activeEditorSurface().ifPresent(surface -> {
            goToLineBar.hideBar();
            findReplaceBar.open(surface, withReplace);
        });
    }

    public void openGoToLine() {
        activeEditorSurface().ifPresent(surface -> {
            findReplaceBar.hideBar();
            goToLineBar.open(surface, surface.document().lineCount());
        });
    }

    public boolean closeActivePopup() {
        boolean closed = false;
        if (findReplaceBar.isVisible()) {
            findReplaceBar.hideBar();
            closed = true;
        }
        if (goToLineBar.isVisible()) {
            goToLineBar.hideBar();
            closed = true;
        }
        return closed;
    }

    public void markDocumentSaved(DocumentModel doc) {
        RichTextEditorSurface surface = surfacesByDocId.get(doc.id());
        if (surface != null) {
            surface.markSavedSnapshot();
        }
        refreshTabs();
        onStateChanged.run();
    }

    public void attachBreadcrumbBar(rkcc.studio.ui.components.BreadcrumbBar bar) {
        if (getTop() instanceof VBox top && bar != null && !top.getChildren().contains(bar)) {
            top.getChildren().add(bar);
        }
    }

    public void reloadDocumentSurface(DocumentModel doc) {
        if (doc == null) {
            return;
        }
        RichTextEditorSurface surface = surfacesByDocId.get(doc.id());
        if (surface != null) {
            surface.reloadExternalContent(doc.currentText());
        }
        refreshTabs();
        onStateChanged.run();
    }

    public void jumpToLocation(DocumentModel doc, int oneBasedLine, int oneBasedColumn, int matchLength) {
        openOrSelectDocument(doc);
        RichTextEditorSurface surface = surfacesByDocId.get(doc.id());
        if (surface != null) {
            javafx.application.Platform.runLater(() -> {
                surface.goToLine(oneBasedLine, oneBasedColumn);
                if (matchLength > 0) {
                    int start = surface.caretOffset();
                    surface.selectRange(start, start + matchLength);
                }
            });
        }
    }

    public void closeDeletedDocumentsUnder(java.nio.file.Path deletedPath) {
        if (deletedPath == null) {
            return;
        }
        java.nio.file.Path normalized = deletedPath.toAbsolutePath().normalize();
        List<DocumentModel> toClose = documentManager.openDocuments().stream()
            .filter(d -> d.filePath() != null && d.filePath().startsWith(normalized))
            .toList();
        for (DocumentModel doc : toClose) {
            surfacesByDocId.remove(doc.id());
            documentManager.closeDocument(doc);
        }
        renderActiveContent();
    }

    public boolean closeDocumentWithConfirmation(DocumentModel doc, Window owner) {
        if (doc == null) {
            return true;
        }
        if (doc.isDirty()) {
            ButtonType saveBtn = new ButtonType("Save", ButtonBar.ButtonData.YES);
            ButtonType discardBtn = new ButtonType("Don't Save", ButtonBar.ButtonData.NO);
            ButtonType cancelBtn = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);

            Alert alert = new Alert(
                Alert.AlertType.CONFIRMATION,
                "Do you want to save the changes you made to " + doc.displayName() + "?",
                saveBtn,
                discardBtn,
                cancelBtn
            );
            alert.initOwner(owner);
            alert.setTitle(StudioMetadata.APP_NAME);
            alert.setHeaderText("Unsaved Changes");

            Optional<ButtonType> choice = alert.showAndWait();
            if (choice.isEmpty() || choice.get() == cancelBtn) {
                return false;
            }
            if (choice.get() == saveBtn && !Boolean.TRUE.equals(saveHandler.apply(doc))) {
                return false;
            }
        }
        surfacesByDocId.remove(doc.id());
        documentManager.closeDocument(doc);
        if (documentManager.openDocuments().isEmpty() && activeSpecialView == null) {
            activeSpecialView = null;
        }
        renderActiveContent();
        return true;
    }

    public boolean closeOtherDocuments(DocumentModel keep, Window owner) {
        List<DocumentModel> others = documentManager.otherDocuments(keep);
        for (DocumentModel other : others) {
            if (!closeDocumentWithConfirmation(other, owner)) {
                return false;
            }
        }
        return true;
    }

    public boolean closeAllDocuments(Window owner) {
        List<DocumentModel> snapshot = List.copyOf(documentManager.openDocuments());
        for (DocumentModel doc : snapshot) {
            if (!closeDocumentWithConfirmation(doc, owner)) {
                return false;
            }
        }
        return true;
    }

    public void switchNextDocument() {
        if (documentManager.openDocuments().isEmpty()) {
            return;
        }
        documentManager.switchNext().ifPresent(this::openOrSelectDocument);
    }

    public void refreshTabs() {
        tabStrip.getChildren().clear();
        for (DocumentModel doc : documentManager.openDocuments()) {
            boolean isActive = activeSpecialView == null
                && documentManager.activeDocument().map(doc::equals).orElse(false);
            tabStrip.getChildren().add(buildDocumentTab(doc, isActive));
        }

        if (activeSpecialView == SpecialViewKind.EXTENSIONS) {
            tabStrip.getChildren().add(buildSpecialTab("Extensions Hub", Codicons.EXTENSIONS, SpecialViewKind.EXTENSIONS));
        } else if (activeSpecialView == SpecialViewKind.SETTINGS) {
            tabStrip.getChildren().add(buildSpecialTab("Settings", Codicons.SETTINGS_GEAR, SpecialViewKind.SETTINGS));
        } else if (activeSpecialView == SpecialViewKind.WELCOME) {
            tabStrip.getChildren().add(buildSpecialTab("Welcome", Codicons.HOME, SpecialViewKind.WELCOME));
        }

        boolean showStrip = !tabStrip.getChildren().isEmpty();
        tabScroll.setVisible(showStrip);
        tabScroll.setManaged(showStrip);
    }

    private void renderActiveContent() {
        Node mainContent;
        if (activeSpecialView == SpecialViewKind.WELCOME && welcomeView != null) {
            mainContent = welcomeView;
            findReplaceBar.updateTarget(null);
        } else if (activeSpecialView == SpecialViewKind.EXTENSIONS && extensionsView != null) {
            mainContent = extensionsView;
            findReplaceBar.updateTarget(null);
        } else if (activeSpecialView == SpecialViewKind.SETTINGS && settingsView != null) {
            mainContent = settingsView;
            findReplaceBar.updateTarget(null);
        } else {
            Optional<DocumentModel> active = documentManager.activeDocument();
            if (active.isPresent()) {
                RichTextEditorSurface surface = surfacesByDocId.get(active.get().id());
                mainContent = surface != null ? surface.viewNode() : emptyStatePane;
                findReplaceBar.updateTarget(surface);
                if (surface != null) {
                    surface.requestEditorFocus();
                }
            } else {
                mainContent = emptyStatePane;
                findReplaceBar.updateTarget(null);
            }
        }

        if (centerContainer.getChildren().size() >= 2) {
            centerContainer.getChildren().set(0, mainContent);
        }
        refreshTabs();
        onStateChanged.run();
    }

    private HBox buildDocumentTab(DocumentModel doc, boolean active) {
        HBox tab = new HBox(7);
        tab.getStyleClass().addAll("editor-tab", active ? "editor-tab-active" : "editor-tab-inactive");
        tab.setAlignment(Pos.CENTER_LEFT);

        FontIcon icon = new FontIcon(iconForLanguage(doc.languageMode()));
        icon.getStyleClass().add("tab-file-icon");

        String labelText = doc.displayName();
        Label nameLabel = new Label(labelText);
        nameLabel.getStyleClass().add("editor-tab-label");

        Label dirtyDot = new Label("●");
        dirtyDot.getStyleClass().add("tab-dirty-dot");
        dirtyDot.setVisible(doc.isDirty());
        dirtyDot.setManaged(doc.isDirty());

        Button closeBtn = new Button();
        closeBtn.setGraphic(new FontIcon(Codicons.CLOSE));
        closeBtn.getStyleClass().add("tab-close-button");
        closeBtn.setOnAction(e -> {
            e.consume();
            closeDocumentWithConfirmation(doc, getScene() != null ? getScene().getWindow() : null);
        });

        tab.getChildren().addAll(icon, nameLabel, dirtyDot, closeBtn);
        tab.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                openOrSelectDocument(doc);
            } else if (e.getButton() == javafx.scene.input.MouseButton.MIDDLE) {
                closeDocumentWithConfirmation(doc, getScene() != null ? getScene().getWindow() : null);
            }
        });

        ContextMenu tabMenu = new ContextMenu();
        MenuItem closeItem = new MenuItem("Close");
        closeItem.setOnAction(e -> closeDocumentWithConfirmation(doc, getScene() != null ? getScene().getWindow() : null));
        MenuItem closeOthersItem = new MenuItem("Close Others");
        closeOthersItem.setOnAction(e -> closeOtherDocuments(doc, getScene() != null ? getScene().getWindow() : null));
        MenuItem closeAllItem = new MenuItem("Close All");
        closeAllItem.setOnAction(e -> closeAllDocuments(getScene() != null ? getScene().getWindow() : null));
        MenuItem saveItem = new MenuItem("Save");
        saveItem.setOnAction(e -> saveHandler.apply(doc));
        tabMenu.getItems().addAll(closeItem, closeOthersItem, closeAllItem, new SeparatorMenuItem(), saveItem);
        tab.setOnContextMenuRequested(e -> tabMenu.show(tab, e.getScreenX(), e.getScreenY()));
        return tab;
    }

    private HBox buildSpecialTab(String title, Codicons iconCode, SpecialViewKind kind) {
        HBox tab = new HBox(7);
        tab.getStyleClass().addAll("editor-tab", "editor-tab-active");
        tab.setAlignment(Pos.CENTER_LEFT);

        FontIcon icon = new FontIcon(iconCode);
        icon.getStyleClass().add("tab-file-icon");

        Label label = new Label(title);
        label.getStyleClass().add("editor-tab-label");

        Button closeBtn = new Button();
        closeBtn.setGraphic(new FontIcon(Codicons.CLOSE));
        closeBtn.getStyleClass().add("tab-close-button");
        closeBtn.setOnAction(e -> {
            e.consume();
            activeSpecialView = null;
            renderActiveContent();
        });

        tab.getChildren().addAll(icon, label, closeBtn);
        tab.setOnMouseClicked(e -> showSpecialView(kind));
        return tab;
    }

    private VBox buildEmptyStatePane() {
        FontIcon icon = new FontIcon(Codicons.CODE);
        icon.getStyleClass().add("empty-editor-icon");

        Label title = new Label("No Open Editors");
        title.getStyleClass().add("welcome-heading");

        Label subtitle = new Label("Create a new file, open an existing file, or return to the Welcome screen.");
        subtitle.getStyleClass().add("welcome-subtitle");

        Button newBtn = new Button("New File (Ctrl+N)");
        newBtn.getStyleClass().add("primary-button");
        newBtn.setOnAction(e -> commandRegistry.execute(StudioCommands.NEW_FILE));

        Button openBtn = new Button("Open File (Ctrl+O)");
        openBtn.getStyleClass().add("header-action-button");
        openBtn.setOnAction(e -> commandRegistry.execute(StudioCommands.OPEN_FILE));

        Button welcomeBtn = new Button("Open Welcome");
        welcomeBtn.getStyleClass().add("header-action-button");
        welcomeBtn.setOnAction(e -> showSpecialView(SpecialViewKind.WELCOME));

        HBox buttons = new HBox(10, newBtn, openBtn, welcomeBtn);
        buttons.setAlignment(Pos.CENTER);

        VBox box = new VBox(12, icon, title, subtitle, buttons);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("studio-shell");
        return box;
    }

    private static Codicons iconForLanguage(LanguageMode mode) {
        return switch (mode) {
            case JAVA, C, CPP, PYTHON, CSS, SHELL -> Codicons.FILE_CODE;
            case MARKDOWN -> Codicons.BOOK;
            default -> Codicons.FILE;
        };
    }
}
