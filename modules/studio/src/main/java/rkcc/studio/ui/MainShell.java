package rkcc.studio.ui;

import javafx.geometry.Orientation;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import rkcc.studio.app.StudioApplication;
import rkcc.studio.app.StudioMetadata;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.commands.StudioCommand;
import rkcc.studio.commands.StudioCommands;
import rkcc.studio.editor.DocumentManager;
import rkcc.studio.editor.DocumentModel;
import rkcc.studio.extensions.ExtensionEntry;
import rkcc.studio.services.NotificationService;
import rkcc.studio.services.ServiceRegistry;
import rkcc.studio.ui.components.CommandPaletteOverlay;
import rkcc.studio.ui.components.StatusBar;
import rkcc.studio.ui.editor.RichTextEditorSurface;
import rkcc.studio.ui.layout.ActivityRail;
import rkcc.studio.ui.layout.DeveloperDock;
import rkcc.studio.ui.layout.SidebarPane;
import rkcc.studio.ui.layout.StudioMenuBar;
import rkcc.studio.ui.layout.WorkspaceHeader;
import rkcc.studio.workspace.RecentEntry;
import rkcc.studio.workspace.WorkspaceSummary;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Complete Midnight Violet IDE shell coordinating menus, activity rail, collapsible/resizable
 * sidebar & developer dock, multi-tab RichTextFX workspace, Command Palette, and StatusBar.
 */
public final class MainShell extends StackPane {

    private final Stage stage;
    private final ServiceRegistry services;
    private final DocumentManager documentManager;
    private final NotificationService notifications;

    private final StudioMenuBar menuBar;
    private final WorkspaceHeader header;
    private final ActivityRail activityRail;
    private final SidebarPane sidebarPane;
    private final DeveloperDock developerDock;
    private final EditorWorkspacePane editorWorkspace;
    private final WelcomeView welcomeView;
    private final ExtensionsHubView extensionsHubView;
    private final SettingsView settingsView;
    private final StatusBar statusBar;
    private final CommandPaletteOverlay commandPalette;

    private final SplitPane horizontalSplit = new SplitPane();
    private final SplitPane verticalSplit = new SplitPane();

    private boolean sidebarVisible = true;
    private boolean dockVisible = false;
    private double savedSidebarDivider = 0.22;
    private double savedDockDivider = 0.76;

    public MainShell(Stage stage, ServiceRegistry services) {
        this.stage = stage;
        this.services = services;
        this.documentManager = services.documentManager();
        this.notifications = services.notificationService();

        getStyleClass().add("studio-shell");

        this.statusBar = new StatusBar();
        notifications.setStatusSink((level, msg) -> statusBar.setStatus(mapLevel(level), msg));

        this.welcomeView = new WelcomeView(
            this::newFileAction,
            this::openFileAction,
            this::openFolderAction,
            this::closeActiveFolder,
            this::clearRecentProjects,
            this::openRecentEntry
        );
        this.extensionsHubView = new ExtensionsHubView(
            services.extensionCatalogService(),
            notifications
        );
        this.settingsView = new SettingsView(services.preferences());

        this.editorWorkspace = new EditorWorkspacePane(
            documentManager,
            services.preferences(),
            services.commandRegistry(),
            this::syncShellState,
            this::saveDocument,
            this::handleAutoSaveOnFocusLoss,
            msg -> notifications.notify(NotificationService.Level.INFO, msg)
        );

        this.sidebarPane = new SidebarPane(
            services.workspaceService(),
            documentManager,
            services.commandRegistry(),
            services.preferences(),
            editorWorkspace::openOrSelectDocument,
            this::openFilePath,
            this::toggleSidebar
        );
        this.developerDock = new DeveloperDock(notifications, this::toggleDeveloperDock);
        this.activityRail = new ActivityRail(this::handleActivityRailSelection);

        this.menuBar = new StudioMenuBar(
            services.commandRegistry(),
            services.shortcutManager(),
            services.workspaceService(),
            services.preferences(),
            this::openRecentEntry
        );
        this.header = new WorkspaceHeader(
            menuBar,
            this::openCommandPalette,
            this::toggleSidebar,
            this::toggleDeveloperDock,
            this::closeActiveFolder
        );
        this.commandPalette = new CommandPaletteOverlay(
            services.commandRegistry(),
            () -> editorWorkspace.activeEditorSurface().ifPresent(RichTextEditorSurface::requestEditorFocus)
        );

        verticalSplit.setOrientation(Orientation.VERTICAL);
        verticalSplit.getStyleClass().add("studio-split-pane");
        verticalSplit.getItems().add(editorWorkspace);

        horizontalSplit.setOrientation(Orientation.HORIZONTAL);
        horizontalSplit.getStyleClass().add("studio-split-pane");
        horizontalSplit.getItems().addAll(sidebarPane, verticalSplit);
        horizontalSplit.setDividerPositions(savedSidebarDivider);
        SplitPane.setResizableWithParent(sidebarPane, false);

        HBox workbenchRow = new HBox(activityRail, horizontalSplit);
        HBox.setHgrow(horizontalSplit, Priority.ALWAYS);

        BorderPane mainLayout = new BorderPane();
        mainLayout.setTop(header);
        mainLayout.setCenter(workbenchRow);
        mainLayout.setBottom(statusBar);

        getChildren().addAll(mainLayout, commandPalette);

        registerAllCommands();
        bindPreferenceListeners();
        editorWorkspace.attachSpecialViews(welcomeView, extensionsHubView, settingsView);
        refreshRecentProjects();
        syncShellState();
        notifications.notify(
            NotificationService.Level.SUCCESS,
            StudioMetadata.APP_NAME + " " + StudioMetadata.APP_VERSION + " ready"
        );
    }

    public ServiceRegistry services() {
        return services;
    }

    public boolean isEditorFocused() {
        return editorWorkspace.activeEditorSurface()
            .map(RichTextEditorSurface::isEditorFocused)
            .orElse(false);
    }

    public boolean confirmWindowClose() {
        return editorWorkspace.closeAllDocuments(stage);
    }

    public void onChordArmed() {
        statusBar.setStatus(StatusBar.StatusLevel.WARNING, "(Ctrl+K) was pressed. Waiting for second key of chord...");
    }

    public void onChordCleared() {
        statusBar.setStatus(StatusBar.StatusLevel.READY, "Ready");
    }

    private void bindPreferenceListeners() {
        services.preferences().focusModeProperty().addListener((obs, oldVal, focus) -> {
            if (Boolean.TRUE.equals(focus)) {
                setSidebarVisible(false);
                setDockVisible(false);
                notifications.notify(NotificationService.Level.INFO, "Focus Mode enabled");
            } else {
                setSidebarVisible(true);
                notifications.notify(NotificationService.Level.INFO, "Focus Mode disabled");
            }
            syncShellState();
        });
        services.preferences().tabWidthProperty().addListener((obs, o, n) -> syncShellState());
        services.preferences().insertSpacesProperty().addListener((obs, o, n) -> syncShellState());
    }

    private void registerAllCommands() {
        CommandRegistry reg = services.commandRegistry();
        var shortcuts = services.shortcutManager();

        // File commands
        reg.register(cmd(StudioCommands.NEW_FILE, "File", "New File", "Create a new untitled editing buffer",
            shortcuts.displayTextFor(StudioCommands.NEW_FILE), () -> true, this::newFileAction));
        reg.register(cmd(StudioCommands.NEW_WINDOW, "File", "New Window", "Open an additional RKCC Studio window",
            "", () -> true, StudioApplication::openNewWindow));
        reg.register(cmd(StudioCommands.OPEN_FILE, "File", "Open File...", "Open a UTF-8 file from disk",
            shortcuts.displayTextFor(StudioCommands.OPEN_FILE), () -> true, this::openFileAction));
        reg.register(cmd(StudioCommands.OPEN_FOLDER, "File", "Open Folder...", "Open a workspace directory",
            shortcuts.displayTextFor(StudioCommands.OPEN_FOLDER), () -> true, this::openFolderAction));
        reg.register(cmd(StudioCommands.SAVE, "File", "Save", "Save the active document",
            shortcuts.displayTextFor(StudioCommands.SAVE),
            () -> activeEditorDoc().isPresent(), this::saveActiveDocument));
        reg.register(cmd(StudioCommands.SAVE_AS, "File", "Save As...", "Save the active document to a new path",
            shortcuts.displayTextFor(StudioCommands.SAVE_AS),
            () -> activeEditorDoc().isPresent(), this::saveActiveDocumentAs));
        reg.register(cmd(StudioCommands.SAVE_ALL, "File", "Save All", "Save all modified file-backed documents",
            "Ctrl+K, S",
            () -> documentManager.openDocuments().stream().anyMatch(DocumentModel::isDirty),
            this::saveAllDocuments));
        reg.register(cmd(StudioCommands.TOGGLE_AUTO_SAVE, "File", "Toggle Auto Save", "Automatically save file-backed buffers on focus loss",
            "", () -> true, () -> {
                services.preferences().setAutoSave(!services.preferences().isAutoSave());
                syncShellState();
            }));
        reg.register(cmd(StudioCommands.CLOSE_EDITOR, "File", "Close Editor", "Close the active editor tab",
            shortcuts.displayTextFor(StudioCommands.CLOSE_EDITOR),
            () -> activeEditorDoc().isPresent(),
            () -> activeEditorDoc().ifPresent(doc -> editorWorkspace.closeDocumentWithConfirmation(doc, stage))));
        reg.register(cmd(StudioCommands.CLOSE_FOLDER, "File", "Close Folder", "Close the active workspace folder",
            "", () -> services.workspaceService().activeWorkspace().isPresent(), this::closeActiveFolder));
        reg.register(cmd(StudioCommands.EXIT, "File", "Exit", "Close RKCC Studio",
            "", () -> true, () -> {
                if (confirmWindowClose()) {
                    stage.close();
                }
            }));

        // Edit & Selection commands
        reg.register(cmd(StudioCommands.UNDO, "Edit", "Undo", "Undo the last text edit",
            shortcuts.displayTextFor(StudioCommands.UNDO),
            () -> activeSurface().map(RichTextEditorSurface::canUndo).orElse(false),
            () -> activeSurface().ifPresent(RichTextEditorSurface::undo)));
        reg.register(cmd(StudioCommands.REDO, "Edit", "Redo", "Redo the last undone edit",
            "Ctrl+Y",
            () -> activeSurface().map(RichTextEditorSurface::canRedo).orElse(false),
            () -> activeSurface().ifPresent(RichTextEditorSurface::redo)));
        reg.register(cmd(StudioCommands.CUT, "Edit", "Cut", "Cut selection to system clipboard",
            shortcuts.displayTextFor(StudioCommands.CUT),
            () -> activeSurface().map(RichTextEditorSurface::hasSelection).orElse(false),
            () -> activeSurface().ifPresent(RichTextEditorSurface::cut)));
        reg.register(cmd(StudioCommands.COPY, "Edit", "Copy", "Copy selection to system clipboard",
            shortcuts.displayTextFor(StudioCommands.COPY),
            () -> activeSurface().map(RichTextEditorSurface::hasSelection).orElse(false),
            () -> activeSurface().ifPresent(RichTextEditorSurface::copy)));
        reg.register(cmd(StudioCommands.PASTE, "Edit", "Paste", "Paste text from system clipboard",
            shortcuts.displayTextFor(StudioCommands.PASTE),
            () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::paste)));
        reg.register(cmd(StudioCommands.SELECT_ALL, "Edit", "Select All", "Select all text in active editor",
            shortcuts.displayTextFor(StudioCommands.SELECT_ALL),
            () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::selectAll)));
        reg.register(cmd(StudioCommands.FIND, "Edit", "Find", "Search within the active document",
            shortcuts.displayTextFor(StudioCommands.FIND),
            () -> activeSurface().isPresent(), () -> editorWorkspace.openFind(false)));
        reg.register(cmd(StudioCommands.REPLACE, "Edit", "Replace", "Find and replace within the active document",
            shortcuts.displayTextFor(StudioCommands.REPLACE),
            () -> activeSurface().isPresent(), () -> editorWorkspace.openFind(true)));
        reg.register(cmd(StudioCommands.TOGGLE_LINE_COMMENT, "Edit", "Toggle Line Comment", "Comment or uncomment selected lines",
            shortcuts.displayTextFor(StudioCommands.TOGGLE_LINE_COMMENT),
            () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::toggleLineComment)));

        reg.register(cmd(StudioCommands.EXPAND_SELECTION, "Selection", "Expand Selection", "Expand selection to word, line, or document",
            "", () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::expandSelection)));
        reg.register(cmd(StudioCommands.SHRINK_SELECTION, "Selection", "Shrink Selection", "Shrink expanded selection",
            "", () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::shrinkSelection)));
        reg.register(cmd(StudioCommands.DUPLICATE_LINE, "Selection", "Duplicate Line", "Duplicate current line below",
            shortcuts.displayTextFor(StudioCommands.DUPLICATE_LINE),
            () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::duplicateCurrentLine)));
        reg.register(cmd(StudioCommands.MOVE_LINE_UP, "Selection", "Move Line Up", "Move current line up one row",
            shortcuts.displayTextFor(StudioCommands.MOVE_LINE_UP),
            () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::moveLineUp)));
        reg.register(cmd(StudioCommands.MOVE_LINE_DOWN, "Selection", "Move Line Down", "Move current line down one row",
            shortcuts.displayTextFor(StudioCommands.MOVE_LINE_DOWN),
            () -> activeSurface().isPresent(),
            () -> activeSurface().ifPresent(RichTextEditorSurface::moveLineDown)));

        // View, Go & Layout commands
        reg.register(cmd(StudioCommands.COMMAND_PALETTE, "View", "Command Palette", "Search and execute Studio commands",
            shortcuts.displayTextFor(StudioCommands.COMMAND_PALETTE), () -> true, this::openCommandPalette));
        reg.register(cmd(StudioCommands.TOGGLE_SIDEBAR, "View", "Toggle Sidebar", "Show or hide the left sidebar",
            shortcuts.displayTextFor(StudioCommands.TOGGLE_SIDEBAR), () -> true, this::toggleSidebar));
        reg.register(cmd(StudioCommands.TOGGLE_DOCK, "View", "Toggle Developer Dock", "Show or hide the bottom developer dock",
            shortcuts.displayTextFor(StudioCommands.TOGGLE_DOCK), () -> true, this::toggleDeveloperDock));
        reg.register(cmd(StudioCommands.VIEW_EXPLORER, "View", "Show Explorer", "Focus Explorer in sidebar",
            "", () -> true, () -> openSidebarSection(ActivityRail.Section.EXPLORER)));
        reg.register(cmd(StudioCommands.VIEW_SEARCH, "View", "Show Search", "Focus Search in sidebar",
            "", () -> true, () -> openSidebarSection(ActivityRail.Section.SEARCH)));
        reg.register(cmd(StudioCommands.VIEW_SOURCE_CONTROL, "View", "Show Source Control", "Focus Source Control in sidebar",
            "", () -> true, () -> openSidebarSection(ActivityRail.Section.SOURCE_CONTROL)));
        reg.register(cmd(StudioCommands.VIEW_RUN_DEBUG, "View", "Show Run and Debug", "Focus Run and Debug in sidebar",
            "", () -> true, () -> openSidebarSection(ActivityRail.Section.RUN_DEBUG)));
        reg.register(cmd(StudioCommands.OPEN_EXTENSIONS, "View", "Open Extensions", "Open the Extensions Hub",
            shortcuts.displayTextFor(StudioCommands.OPEN_EXTENSIONS), () -> true,
            () -> openExtensionsTab(ExtensionEntry.Status.AVAILABLE)));
        reg.register(cmd(StudioCommands.OPEN_SETTINGS, "View", "Open Settings", "Open RKCC Studio Settings",
            "", () -> true, () -> editorWorkspace.showSpecialView(EditorWorkspacePane.SpecialViewKind.SETTINGS)));
        reg.register(cmd(StudioCommands.DOCK_TERMINAL, "View", "Show Terminal Panel", "Open Terminal tab in developer dock",
            "", () -> true, () -> openDockTab(DeveloperDock.DockTab.TERMINAL)));
        reg.register(cmd(StudioCommands.DOCK_PROBLEMS, "View", "Show Problems Panel", "Open Problems tab in developer dock",
            "", () -> true, () -> openDockTab(DeveloperDock.DockTab.PROBLEMS)));
        reg.register(cmd(StudioCommands.DOCK_OUTPUT, "View", "Show Output Panel", "Open Output tab in developer dock",
            "", () -> true, () -> openDockTab(DeveloperDock.DockTab.OUTPUT)));
        reg.register(cmd(StudioCommands.DOCK_DEBUG_CONSOLE, "View", "Show Debug Console", "Open Debug Console tab in developer dock",
            "", () -> true, () -> openDockTab(DeveloperDock.DockTab.DEBUG_CONSOLE)));
        reg.register(cmd(StudioCommands.FOCUS_MODE, "View", "Focus Mode", "Toggle distraction-free focus mode",
            "", () -> true, () -> services.preferences().setFocusMode(!services.preferences().isFocusMode())));
        reg.register(cmd(StudioCommands.FULL_SCREEN, "View", "Toggle Full Screen", "Toggle full screen window mode",
            "F11", () -> true, () -> {
                stage.setFullScreen(!stage.isFullScreen());
                syncShellState();
            }));
        reg.register(cmd(StudioCommands.TOGGLE_WORD_WRAP, "View", "Toggle Word Wrap", "Wrap or unwrap long lines in editor",
            "", () -> true, () -> {
                services.preferences().setWordWrap(!services.preferences().isWordWrap());
                notifications.notify(
                    NotificationService.Level.INFO,
                    "Word Wrap " + (services.preferences().isWordWrap() ? "enabled" : "disabled")
                );
            }));
        reg.register(cmd(StudioCommands.ZOOM_IN, "View", "Zoom In", "Increase editor font size",
            "Ctrl+=", () -> true, () -> {
                services.preferences().zoomIn();
                notifications.notify(NotificationService.Level.INFO, "Editor font size: " + (int) services.preferences().fontSize() + "px");
            }));
        reg.register(cmd(StudioCommands.ZOOM_OUT, "View", "Zoom Out", "Decrease editor font size",
            "Ctrl+-", () -> true, () -> {
                services.preferences().zoomOut();
                notifications.notify(NotificationService.Level.INFO, "Editor font size: " + (int) services.preferences().fontSize() + "px");
            }));
        reg.register(cmd(StudioCommands.ZOOM_RESET, "View", "Reset Zoom", "Reset editor font size to 14px",
            "Ctrl+0", () -> true, () -> {
                services.preferences().resetZoom();
                notifications.notify(NotificationService.Level.INFO, "Editor font size reset to 14px");
            }));

        reg.register(cmd(StudioCommands.GO_TO_LINE, "Go", "Go to Line...", "Jump cursor to a specific line number",
            shortcuts.displayTextFor(StudioCommands.GO_TO_LINE),
            () -> activeSurface().isPresent(), editorWorkspace::openGoToLine));
        reg.register(cmd(StudioCommands.SWITCH_DOCUMENT, "Go", "Switch Document", "Cycle to the next open document tab",
            "Ctrl+Tab", () -> documentManager.openDocuments().size() > 1, editorWorkspace::switchNextDocument));
        reg.register(cmd(StudioCommands.CLOSE_POPUP, "View", "Close Active Popup", "Close Command Palette or Find/Go to Line overlay",
            "Escape", this::hasActivePopup, this::closeActivePopups));

        // Extensions
        reg.register(cmd(StudioCommands.EXTENSIONS_BROWSE, "Extensions", "Browse Extensions", "Browse Extensions Hub",
            "", () -> true, () -> openExtensionsTab(ExtensionEntry.Status.AVAILABLE)));
        reg.register(cmd(StudioCommands.EXTENSIONS_INSTALLED, "Extensions", "Installed Extensions", "View installed extensions",
            "", () -> true, () -> openExtensionsTab(ExtensionEntry.Status.INSTALLED)));
        reg.register(cmd(StudioCommands.EXTENSIONS_RECOMMENDED, "Extensions", "Recommended Extensions", "View recommended extensions",
            "", () -> true, () -> openExtensionsTab(ExtensionEntry.Status.RECOMMENDED)));
        reg.register(cmd(StudioCommands.EXTENSIONS_UPDATES, "Extensions", "Check Extension Updates", "Check extension updates",
            "", () -> true, () -> openExtensionsTab(ExtensionEntry.Status.UPDATE_AVAILABLE)));
        reg.register(cmd(StudioCommands.EXTENSIONS_INSTALL_VSIX, "Extensions", "Install from VSIX...", "Inspect a local .vsix extension package",
            "", () -> true, () -> {
                openExtensionsTab(ExtensionEntry.Status.INSTALLED);
                extensionsHubView.triggerInstallFromVsix();
            }));

        // Help
        reg.register(cmd(StudioCommands.HELP_WELCOME, "Help", "Welcome", "Open Welcome screen",
            "", () -> true, () -> editorWorkspace.showSpecialView(EditorWorkspacePane.SpecialViewKind.WELCOME)));
        reg.register(cmd(StudioCommands.HELP_GETTING_STARTED, "Help", "Getting Started", "Show RKCC Studio getting started guide",
            "", () -> true, this::showGettingStartedDialog));
        reg.register(cmd(StudioCommands.HELP_KEYBOARD_SHORTCUTS, "Help", "Keyboard Shortcuts", "View supported keyboard shortcuts",
            "", () -> true, this::showShortcutsDialog));
        reg.register(cmd(StudioCommands.HELP_DOCUMENTATION, "Help", "Documentation", "Open studio documentation overview",
            "", () -> true, this::showDocumentationDialog));
        reg.register(cmd(StudioCommands.HELP_REPORT_ISSUE, "Help", "Report an Issue", "View RKCC repository issue reporting info",
            "", () -> true, this::showReportIssueDialog));
        reg.register(cmd(StudioCommands.HELP_ABOUT, "Help", "About RKCC Studio", "Show RKCC Studio version and environment info",
            "", () -> true, this::showAboutDialog));

        // Documented pending commands for Command Palette visibility
        reg.register(pendingCmd("studio.git.clone", "Source Control", "Clone Git Repository", "Milestone 05"));
        reg.register(pendingCmd("studio.neovim.connect", "Editor", "Connect Neovim Runtime", "Future Milestone"));
        reg.register(pendingCmd("studio.edit.findInFiles", "Edit", "Find in Files", "Milestone 03"));
        reg.register(pendingCmd("studio.view.splitEditor", "View", "Split Editor", "Milestone 03"));
        reg.register(pendingCmd("studio.run.withoutDebug", "Run", "Run Without Debugging", "Milestone 04"));
        reg.register(pendingCmd("studio.terminal.new", "Terminal", "New Terminal", "Milestone 04"));
    }

    private static StudioCommand cmd(
        String id,
        String category,
        String title,
        String description,
        String shortcutHint,
        java.util.function.BooleanSupplier enabledWhen,
        Runnable action
    ) {
        return new StudioCommand(id, category, title, description, shortcutHint, true, null, enabledWhen, action);
    }

    private static StudioCommand pendingCmd(String id, String category, String title, String milestone) {
        return new StudioCommand(id, category, title, "Planned for " + milestone, "", false, milestone, () -> false, null);
    }

    private Optional<DocumentModel> activeEditorDoc() {
        return editorWorkspace.activeSpecialView().isPresent()
            ? Optional.empty()
            : documentManager.activeDocument();
    }

    private Optional<RichTextEditorSurface> activeSurface() {
        return editorWorkspace.activeEditorSurface();
    }

    public void newFileAction() {
        DocumentModel doc = documentManager.createUntitled();
        editorWorkspace.openOrSelectDocument(doc);
        notifications.notify(NotificationService.Level.INFO, "Created new buffer: " + doc.displayName());
    }

    public void openFileAction() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Open File — " + StudioMetadata.APP_NAME);
        services.workspaceService().activeWorkspace()
            .map(WorkspaceSummary::rootPath)
            .map(Path::toFile)
            .filter(File::isDirectory)
            .ifPresent(chooser::setInitialDirectory);

        File selected = chooser.showOpenDialog(stage);
        if (selected != null) {
            openFilePath(selected.toPath());
        }
    }

    public void openFolderAction() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Open Folder — " + StudioMetadata.APP_NAME);
        services.workspaceService().activeWorkspace()
            .map(WorkspaceSummary::rootPath)
            .map(Path::toFile)
            .filter(File::isDirectory)
            .ifPresent(chooser::setInitialDirectory);

        File selected = chooser.showDialog(stage);
        if (selected != null) {
            openFolderPath(selected.toPath());
        }
    }

    public void openFilePath(Path filePath) {
        try {
            DocumentModel doc = documentManager.openFile(filePath);
            editorWorkspace.openOrSelectDocument(doc);
            refreshRecentProjects();
            notifications.notify(NotificationService.Level.INFO, "Opened file: " + doc.filePath());
        } catch (IOException ex) {
            reportError("Unable to open file", ex);
        }
    }

    public void openFolderPath(Path folderPath) {
        try {
            WorkspaceSummary summary = services.workspaceService().openFolder(folderPath);
            welcomeView.setActiveWorkspace(summary);
            header.setWorkspaceName(summary.name());
            statusBar.setWorkspaceName(summary.name());
            refreshRecentProjects();
            openSidebarSection(ActivityRail.Section.EXPLORER);
            syncShellState();
            notifications.notify(NotificationService.Level.INFO, "Opened folder: " + summary.rootPath());
        } catch (IOException ex) {
            reportError("Unable to open folder", ex);
        }
    }

    public boolean saveActiveDocument() {
        Optional<DocumentModel> active = activeEditorDoc();
        return active.map(this::saveDocument).orElse(false);
    }

    public boolean saveActiveDocumentAs() {
        Optional<DocumentModel> active = activeEditorDoc();
        return active.map(this::saveDocumentAs).orElse(false);
    }

    private boolean saveDocument(DocumentModel doc) {
        if (doc.filePath() == null) {
            return saveDocumentAs(doc);
        }
        try {
            documentManager.saveDocument(doc);
            editorWorkspace.markDocumentSaved(doc);
            refreshRecentProjects();
            notifications.notify(NotificationService.Level.SUCCESS, "Saved file: " + doc.filePath());
            return true;
        } catch (IOException ex) {
            reportError("Unable to save file", ex);
            return false;
        }
    }

    private boolean saveDocumentAs(DocumentModel doc) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save File As — " + StudioMetadata.APP_NAME);
        if (doc.filePath() != null && doc.filePath().getParent() != null) {
            chooser.setInitialDirectory(doc.filePath().getParent().toFile());
            chooser.setInitialFileName(doc.displayName());
        } else {
            services.workspaceService().activeWorkspace()
                .map(WorkspaceSummary::rootPath)
                .map(Path::toFile)
                .filter(File::isDirectory)
                .ifPresent(chooser::setInitialDirectory);
            chooser.setInitialFileName(doc.displayName() + ".txt");
        }

        File selected = chooser.showSaveDialog(stage);
        if (selected == null) {
            return false;
        }
        Path target = selected.toPath().toAbsolutePath().normalize();
        if (Files.exists(target) && !target.equals(doc.filePath())) {
            Alert confirm = new Alert(
                Alert.AlertType.CONFIRMATION,
                "Overwrite existing file " + target.getFileName() + "?",
                ButtonType.YES,
                ButtonType.NO
            );
            confirm.initOwner(stage);
            confirm.setTitle(StudioMetadata.APP_NAME);
            confirm.setHeaderText("Confirm Overwrite");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                return false;
            }
        }
        try {
            documentManager.saveDocumentAs(doc, target);
            editorWorkspace.markDocumentSaved(doc);
            refreshRecentProjects();
            notifications.notify(NotificationService.Level.SUCCESS, "Saved file: " + target);
            return true;
        } catch (IOException ex) {
            reportError("Unable to save file", ex);
            return false;
        }
    }

    private void saveAllDocuments() {
        try {
            int savedCount = documentManager.saveAll().size();
            for (DocumentModel doc : documentManager.openDocuments()) {
                if (doc.isDirty() && doc.filePath() == null) {
                    if (saveDocumentAs(doc)) {
                        savedCount++;
                    }
                }
            }
            editorWorkspace.refreshTabs();
            syncShellState();
            notifications.notify(NotificationService.Level.SUCCESS, "Saved " + savedCount + " document(s)");
        } catch (IOException ex) {
            reportError("Unable to save all files", ex);
        }
    }

    private void handleAutoSaveOnFocusLoss() {
        if (!services.preferences().isAutoSave()) {
            return;
        }
        activeEditorDoc().ifPresent(doc -> {
            if (doc.isDirty() && doc.filePath() != null) {
                saveDocument(doc);
            }
        });
    }

    private void openRecentEntry(RecentEntry entry) {
        if (entry.kind() == RecentEntry.EntryKind.FOLDER) {
            openFolderPath(entry.path());
        } else {
            openFilePath(entry.path());
        }
    }

    private void closeActiveFolder() {
        services.workspaceService().closeWorkspace();
        welcomeView.setActiveWorkspace(null);
        header.setWorkspaceName(null);
        statusBar.setWorkspaceName(null);
        syncShellState();
        notifications.notify(NotificationService.Level.INFO, "Closed active folder");
    }

    private void clearRecentProjects() {
        try {
            services.workspaceService().clearRecentEntries();
            refreshRecentProjects();
            notifications.notify(NotificationService.Level.INFO, "Cleared recent projects history");
        } catch (IOException ex) {
            reportError("Unable to clear recent projects", ex);
        }
    }

    private void refreshRecentProjects() {
        welcomeView.setRecentEntries(services.workspaceService().recentEntries());
    }

    private void handleActivityRailSelection(ActivityRail.Section section) {
        if (section == ActivityRail.Section.EXTENSIONS) {
            openExtensionsTab(ExtensionEntry.Status.AVAILABLE);
        } else if (section == ActivityRail.Section.SETTINGS) {
            editorWorkspace.showSpecialView(EditorWorkspacePane.SpecialViewKind.SETTINGS);
        }
        if (sidebarVisible && activityRail.activeSection() == section) {
            setSidebarVisible(false);
        } else {
            openSidebarSection(section);
        }
    }

    private void openSidebarSection(ActivityRail.Section section) {
        setSidebarVisible(true);
        sidebarPane.showSection(section);
        activityRail.setActiveSection(section, true);
    }

    private void toggleSidebar() {
        setSidebarVisible(!sidebarVisible);
    }

    private void setSidebarVisible(boolean visible) {
        if (visible == sidebarVisible) {
            return;
        }
        if (visible) {
            if (!horizontalSplit.getItems().contains(sidebarPane)) {
                horizontalSplit.getItems().add(0, sidebarPane);
                horizontalSplit.setDividerPositions(savedSidebarDivider);
            }
        } else {
            if (!horizontalSplit.getDividers().isEmpty()) {
                savedSidebarDivider = horizontalSplit.getDividers().get(0).getPosition();
            }
            horizontalSplit.getItems().remove(sidebarPane);
        }
        sidebarVisible = visible;
        activityRail.setActiveSection(activityRail.activeSection(), sidebarVisible);
    }

    private void toggleDeveloperDock() {
        setDockVisible(!dockVisible);
    }

    private void openDockTab(DeveloperDock.DockTab tab) {
        setDockVisible(true);
        developerDock.selectTab(tab);
    }

    private void setDockVisible(boolean visible) {
        if (visible == dockVisible) {
            return;
        }
        if (visible) {
            if (!verticalSplit.getItems().contains(developerDock)) {
                verticalSplit.getItems().add(developerDock);
                verticalSplit.setDividerPositions(savedDockDivider);
            }
        } else {
            if (!verticalSplit.getDividers().isEmpty()) {
                savedDockDivider = verticalSplit.getDividers().get(0).getPosition();
            }
            verticalSplit.getItems().remove(developerDock);
        }
        dockVisible = visible;
    }

    private void openExtensionsTab(ExtensionEntry.Status category) {
        extensionsHubView.selectCategory(category);
        editorWorkspace.showSpecialView(EditorWorkspacePane.SpecialViewKind.EXTENSIONS);
        if (sidebarVisible) {
            sidebarPane.showSection(ActivityRail.Section.EXTENSIONS);
        }
        activityRail.setActiveSection(ActivityRail.Section.EXTENSIONS, sidebarVisible);
    }

    private void openCommandPalette() {
        commandPalette.openPalette();
    }

    private boolean hasActivePopup() {
        return commandPalette.isVisible() || editorWorkspace.activeEditorSurface().isPresent();
    }

    private boolean closeActivePopups() {
        if (commandPalette.isVisible()) {
            commandPalette.hidePalette();
            return true;
        }
        return editorWorkspace.closeActivePopup();
    }

    private void syncShellState() {
        if (menuBar == null || sidebarPane == null) {
            return;
        }
        menuBar.syncStates(stage.isFullScreen());
        sidebarPane.refresh();

        Optional<RichTextEditorSurface> activeSurface = editorWorkspace.activeEditorSurface();
        if (activeSurface.isPresent()) {
            RichTextEditorSurface surface = activeSurface.get();
            DocumentModel doc = surface.document();
            statusBar.updateDocumentMetrics(
                doc,
                surface.currentLine(),
                surface.currentColumn(),
                surface.selectedCharacterCount(),
                services.preferences().indentationSummary()
            );
            String dirtyPrefix = doc.isDirty() ? "* " : "";
            stage.setTitle(dirtyPrefix + doc.displayName() + " — " + StudioMetadata.APP_NAME);
        } else {
            statusBar.clearDocumentMetrics();
            String context = editorWorkspace.activeSpecialView()
                .map(kind -> switch (kind) {
                    case WELCOME -> "Welcome";
                    case EXTENSIONS -> "Extensions Hub";
                    case SETTINGS -> "Settings";
                })
                .orElseGet(() -> services.workspaceService().activeWorkspace()
                    .map(WorkspaceSummary::name)
                    .orElse(null));
            stage.setTitle(context != null ? context + " — " + StudioMetadata.APP_NAME : StudioMetadata.APP_NAME);
        }
    }

    private void showGettingStartedDialog() {
        showInfoDialog(
            "Getting Started — " + StudioMetadata.APP_NAME,
            "1. Create a file with Ctrl+N or open one with Ctrl+O.\n"
                + "2. Open a workspace folder with Ctrl+Shift+O to browse root entries in Explorer.\n"
                + "3. Use Ctrl+F / Ctrl+H for Find & Replace and Ctrl+G for Go to Line.\n"
                + "4. Press Ctrl+Shift+P anytime to open the Command Palette."
        );
    }

    private void showShortcutsDialog() {
        showInfoDialog(
            "Keyboard Shortcuts — " + StudioMetadata.APP_NAME,
            "Ctrl+N: New File\n"
                + "Ctrl+O: Open File\n"
                + "Ctrl+Shift+O: Open Folder\n"
                + "Ctrl+S / Ctrl+Shift+S: Save / Save As\n"
                + "Ctrl+K, S: Save All\n"
                + "Ctrl+W / Ctrl+Tab: Close / Switch Document\n"
                + "Ctrl+Z / Ctrl+Y / Ctrl+Shift+Z: Undo / Redo\n"
                + "Ctrl+X / Ctrl+C / Ctrl+V / Ctrl+A: Cut / Copy / Paste / Select All\n"
                + "Ctrl+F / Ctrl+H / Ctrl+G: Find / Replace / Go to Line\n"
                + "Ctrl+B / Ctrl+J: Toggle Sidebar / Developer Dock\n"
                + "Ctrl+Shift+P / Ctrl+Shift+X: Command Palette / Extensions Hub\n"
                + "Escape: Close Active Popup"
        );
    }

    private void showDocumentationDialog() {
        Path docsPath = Path.of("modules/studio/README.md").toAbsolutePath().normalize();
        if (Files.isRegularFile(docsPath)) {
            openFilePath(docsPath);
        } else {
            showInfoDialog(
                "Documentation",
                "Module documentation is located under modules/studio/docs/ (ARCHITECTURE.md, UI_DESIGN_SYSTEM.md, FEATURE_MATRIX.md, ROADMAP.md)."
            );
        }
    }

    private void showReportIssueDialog() {
        showInfoDialog(
            "Report an Issue",
            "Track RKCC Studio issues on your repository remotes:\n"
                + "• Origin: https://github.com/Krishna2132/RKCC.git\n"
                + "• Upstream: https://github.com/RKCC-Red-King-Technology/RKCC.git"
        );
    }

    private void showAboutDialog() {
        showInfoDialog(
            "About " + StudioMetadata.APP_NAME,
            StudioMetadata.APP_NAME + " v" + StudioMetadata.APP_VERSION + "\n"
                + "Theme: " + StudioMetadata.THEME_NAME + "\n"
                + "Stack: Java 21, JavaFX 21.0.8, RichTextFX 0.11.7, Ikonli 12.4.0\n"
                + "Milestone 02: Core Text Editing Engine & IDE Navigation"
        );
    }

    private void showInfoDialog(String headerText, String bodyText) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(stage);
        alert.setTitle(StudioMetadata.APP_NAME);
        alert.setHeaderText(headerText);
        alert.setContentText(bodyText);
        alert.showAndWait();
    }

    private void reportError(String heading, IOException ex) {
        String detail = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        notifications.notify(NotificationService.Level.ERROR, heading + ": " + detail);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle(StudioMetadata.APP_NAME);
        alert.setHeaderText(heading);
        alert.setContentText(detail);
        alert.showAndWait();
    }

    private static StatusBar.StatusLevel mapLevel(NotificationService.Level level) {
        return switch (level) {
            case ERROR -> StatusBar.StatusLevel.ERROR;
            case WARNING -> StatusBar.StatusLevel.WARNING;
            case INFO, SUCCESS -> StatusBar.StatusLevel.READY;
        };
    }
}
