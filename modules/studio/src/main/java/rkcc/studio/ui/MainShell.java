package rkcc.studio.ui;

import javafx.scene.control.Alert;
import javafx.scene.layout.BorderPane;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import rkcc.studio.app.StudioMetadata;
import rkcc.studio.commands.StudioCommand;
import rkcc.studio.services.ServiceRegistry;
import rkcc.studio.ui.components.StatusBar;
import rkcc.studio.ui.layout.WorkspaceHeader;
import rkcc.studio.workspace.RecentEntry;
import rkcc.studio.workspace.WorkspaceSummary;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Primary JavaFX application shell connecting header navigation, center view switching,
 * workspace dialogs, command registration, and the status bar.
 */
public final class MainShell extends BorderPane {

    public static final String CMD_NEW_FILE = "studio.file.new";
    public static final String CMD_OPEN_FILE = "studio.file.open";
    public static final String CMD_OPEN_FOLDER = "studio.workspace.openFolder";
    public static final String CMD_SAVE_DOCUMENT = "studio.file.save";
    public static final String CMD_RETURN_WELCOME = "studio.view.welcome";

    private final Stage stage;
    private final ServiceRegistry services;
    private final WorkspaceHeader header;
    private final StatusBar statusBar;
    private final WelcomeView welcomeView;
    private final QuickDocumentView documentView;

    private int untitledCounter = 1;
    private boolean showingDocument;

    public MainShell(Stage stage, ServiceRegistry services) {
        this.stage = Objects.requireNonNull(stage, "stage must not be null");
        this.services = Objects.requireNonNull(services, "services must not be null");

        getStyleClass().add("studio-shell");

        this.header = new WorkspaceHeader(this::showWelcomeView, this::closeActiveFolder);
        this.statusBar = new StatusBar();
        this.welcomeView = new WelcomeView(
            this::newFileAction,
            this::openFileAction,
            this::openFolderAction,
            this::closeActiveFolder,
            this::clearRecentProjects,
            this::openRecentEntry
        );
        this.documentView = new QuickDocumentView(
            this::showWelcomeView,
            this::saveCurrentDocument,
            this::saveCurrentDocumentAs,
            statusBar::setCaretPosition
        );

        setTop(header);
        setCenter(welcomeView);
        setBottom(statusBar);

        registerCommands();
        refreshRecentProjects();
        updateWindowTitle(null);
    }

    private void registerCommands() {
        var registry = services.commandRegistry();
        registry.register(new StudioCommand(
            CMD_NEW_FILE,
            "New File",
            "Create a new untitled editing buffer",
            "Ctrl+N",
            true,
            this::newFileAction
        ));
        registry.register(new StudioCommand(
            CMD_OPEN_FILE,
            "Open File...",
            "Open a local file into the quick document buffer",
            "Ctrl+O",
            true,
            this::openFileAction
        ));
        registry.register(new StudioCommand(
            CMD_OPEN_FOLDER,
            "Open Folder...",
            "Select an active workspace folder",
            "Ctrl+Shift+O",
            true,
            this::openFolderAction
        ));
        registry.register(new StudioCommand(
            CMD_SAVE_DOCUMENT,
            "Save Document",
            "Save the active document buffer",
            "Ctrl+S",
            true,
            () -> {
                if (showingDocument) {
                    saveCurrentDocument();
                }
            }
        ));
        registry.register(new StudioCommand(
            CMD_RETURN_WELCOME,
            "Return to Welcome",
            "Return from quick document buffer to the welcome screen",
            "Esc",
            true,
            () -> {
                if (showingDocument) {
                    showWelcomeView();
                }
            }
        ));
        registry.register(new StudioCommand(
            "studio.git.clone",
            "Clone Git Repository",
            "Planned JGit repository integration",
            "Pending",
            false,
            null
        ));
        registry.register(new StudioCommand(
            "studio.neovim.connect",
            "Connect Neovim Runtime",
            "Planned Neovim RPC integration",
            "Pending",
            false,
            null
        ));
    }

    public void newFileAction() {
        String name = "Untitled-" + untitledCounter++;
        documentView.openNewBuffer(name);
        showDocumentView(name);
        statusBar.setStatus(StatusBar.StatusLevel.READY, "Created new buffer: " + name);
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
        if (selected == null) {
            return;
        }
        openFilePath(selected.toPath());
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
        if (selected == null) {
            return;
        }
        openFolderPath(selected.toPath());
    }

    public void openFilePath(Path filePath) {
        try {
            String content = services.workspaceService().readFile(filePath);
            documentView.openExistingFile(filePath, content);
            Path fileName = filePath.getFileName();
            String label = fileName != null ? fileName.toString() : filePath.toString();
            showDocumentView(label);
            refreshRecentProjects();
            statusBar.setStatus(StatusBar.StatusLevel.READY, "Opened file: " + filePath.toAbsolutePath());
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
            showWelcomeView();
            statusBar.setStatus(StatusBar.StatusLevel.READY, "Opened folder: " + summary.rootPath());
            updateWindowTitle(summary.name());
        } catch (IOException ex) {
            reportError("Unable to open folder", ex);
        }
    }

    public void saveCurrentDocument() {
        Path target = documentView.currentFile();
        if (target == null) {
            saveCurrentDocumentAs();
            return;
        }
        writeDocumentToPath(target);
    }

    public void saveCurrentDocumentAs() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save File — " + StudioMetadata.APP_NAME);
        services.workspaceService().activeWorkspace()
            .map(WorkspaceSummary::rootPath)
            .map(Path::toFile)
            .filter(File::isDirectory)
            .ifPresent(chooser::setInitialDirectory);

        File selected = chooser.showSaveDialog(stage);
        if (selected == null) {
            return;
        }
        writeDocumentToPath(selected.toPath());
    }

    private void writeDocumentToPath(Path target) {
        try {
            services.workspaceService().writeFile(target, documentView.text());
            documentView.markSaved(target);
            refreshRecentProjects();
            Path name = target.getFileName();
            String label = name != null ? name.toString() : target.toString();
            updateWindowTitle(label);
            statusBar.setStatus(StatusBar.StatusLevel.READY, "Saved file: " + target.toAbsolutePath());
        } catch (IOException ex) {
            reportError("Unable to save file", ex);
        }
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
        if (!showingDocument) {
            updateWindowTitle(null);
        }
        statusBar.setStatus(StatusBar.StatusLevel.READY, "Closed active folder");
    }

    private void clearRecentProjects() {
        try {
            services.workspaceService().clearRecentEntries();
            refreshRecentProjects();
            statusBar.setStatus(StatusBar.StatusLevel.READY, "Cleared recent projects history");
        } catch (IOException ex) {
            reportError("Unable to clear recent projects", ex);
        }
    }

    private void refreshRecentProjects() {
        welcomeView.setRecentEntries(services.workspaceService().recentEntries());
    }

    public void showWelcomeView() {
        showingDocument = false;
        header.setShowingDocument(false);
        statusBar.clearCaretPosition();
        setCenter(welcomeView);
        String activeWorkspaceName = services.workspaceService().activeWorkspace()
            .map(WorkspaceSummary::name)
            .orElse(null);
        updateWindowTitle(activeWorkspaceName);
    }

    private void showDocumentView(String documentTitle) {
        showingDocument = true;
        header.setShowingDocument(true);
        setCenter(documentView);
        statusBar.setCaretPosition(documentView.currentLine(), documentView.currentColumn());
        updateWindowTitle(documentTitle);
        documentView.focusEditor();
    }

    private void updateWindowTitle(String contextName) {
        if (contextName == null || contextName.isBlank()) {
            stage.setTitle(StudioMetadata.APP_NAME);
        } else {
            stage.setTitle(contextName + " — " + StudioMetadata.APP_NAME);
        }
    }

    private void reportError(String heading, IOException ex) {
        String detail = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        statusBar.setStatus(StatusBar.StatusLevel.ERROR, heading + ": " + detail);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle(StudioMetadata.APP_NAME);
        alert.setHeaderText(heading);
        alert.setContentText(detail);
        alert.showAndWait();
    }
}
