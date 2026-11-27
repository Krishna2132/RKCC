package rkcc.studio.ui.layout;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.ui.components.StudioLogo;

/**
 * Top application bar integrating branding, the full Studio menu bar, active workspace badge,
 * quick layout toggles, and Command Palette trigger.
 */
public final class WorkspaceHeader extends HBox {

    private final HBox workspacePill = new HBox(6);
    private final Label workspaceNameLabel = new Label();

    public WorkspaceHeader(
        StudioMenuBar menuBar,
        Runnable onCommandPalette,
        Runnable onToggleSidebar,
        Runnable onToggleDock,
        Runnable onCloseWorkspace
    ) {
        getStyleClass().add("workspace-header");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(8);

        StudioLogo smallLogo = new StudioLogo(20);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button paletteBtn = new Button("Commands");
        paletteBtn.setGraphic(new FontIcon(Codicons.SEARCH));
        paletteBtn.getStyleClass().add("header-action-button");
        paletteBtn.setTooltip(new Tooltip("Command Palette (Ctrl+Shift+P)"));
        paletteBtn.setOnAction(e -> onCommandPalette.run());

        Button sidebarBtn = new Button();
        sidebarBtn.setGraphic(new FontIcon(Codicons.FILES));
        sidebarBtn.getStyleClass().add("icon-action-button");
        sidebarBtn.setTooltip(new Tooltip("Toggle Sidebar (Ctrl+B)"));
        sidebarBtn.setOnAction(e -> onToggleSidebar.run());

        Button dockBtn = new Button();
        dockBtn.setGraphic(new FontIcon(Codicons.TERMINAL));
        dockBtn.getStyleClass().add("icon-action-button");
        dockBtn.setTooltip(new Tooltip("Toggle Developer Dock (Ctrl+J)"));
        dockBtn.setOnAction(e -> onToggleDock.run());

        FontIcon folderIcon = new FontIcon(Codicons.FOLDER_OPENED);
        folderIcon.getStyleClass().add("recent-entry-icon");
        workspaceNameLabel.getStyleClass().add("header-workspace-label");

        Button closeWorkspaceButton = new Button();
        closeWorkspaceButton.setGraphic(new FontIcon(Codicons.CLOSE));
        closeWorkspaceButton.getStyleClass().add("subtle-link-button");
        closeWorkspaceButton.setTooltip(new Tooltip("Close Folder"));
        closeWorkspaceButton.setOnAction(e -> onCloseWorkspace.run());

        workspacePill.getStyleClass().add("header-workspace-pill");
        workspacePill.setAlignment(Pos.CENTER_LEFT);
        workspacePill.getChildren().addAll(folderIcon, workspaceNameLabel, closeWorkspaceButton);
        setWorkspaceName(null);

        getChildren().addAll(
            smallLogo,
            menuBar,
            spacer,
            workspacePill,
            paletteBtn,
            sidebarBtn,
            dockBtn
        );
    }

    public void setWorkspaceName(String name) {
        boolean visible = name != null && !name.isBlank();
        workspaceNameLabel.setText(visible ? name : "");
        workspacePill.setVisible(visible);
        workspacePill.setManaged(visible);
    }
}
