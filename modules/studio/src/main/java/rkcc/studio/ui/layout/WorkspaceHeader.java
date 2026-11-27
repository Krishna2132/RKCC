package rkcc.studio.ui.layout;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.codicons.Codicons;
import org.kordamp.ikonli.javafx.FontIcon;
import rkcc.studio.app.StudioMetadata;
import rkcc.studio.ui.components.StudioLogo;

/**
 * Top application bar presenting branding, active workspace status, and quick navigation.
 */
public final class WorkspaceHeader extends HBox {

    private final HBox workspacePill = new HBox(6);
    private final Label workspaceNameLabel = new Label();
    private final Button welcomeButton = new Button("Welcome");

    public WorkspaceHeader(Runnable onReturnToWelcome, Runnable onCloseWorkspace) {
        getStyleClass().add("workspace-header");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(10);

        StudioLogo smallLogo = new StudioLogo(20);

        Label brandTitle = new Label(StudioMetadata.APP_NAME);
        brandTitle.getStyleClass().add("header-brand-title");

        Label versionTag = new Label("v" + StudioMetadata.APP_VERSION);
        versionTag.getStyleClass().add("header-version-tag");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        FontIcon folderIcon = new FontIcon(Codicons.FOLDER_OPENED);
        folderIcon.getStyleClass().add("recent-entry-icon");
        workspaceNameLabel.getStyleClass().add("header-workspace-label");

        Button closeWorkspaceButton = new Button();
        closeWorkspaceButton.setGraphic(new FontIcon(Codicons.CLOSE));
        closeWorkspaceButton.getStyleClass().add("subtle-link-button");
        closeWorkspaceButton.setOnAction(e -> onCloseWorkspace.run());

        workspacePill.getStyleClass().add("header-workspace-pill");
        workspacePill.setAlignment(Pos.CENTER_LEFT);
        workspacePill.getChildren().addAll(folderIcon, workspaceNameLabel, closeWorkspaceButton);
        setWorkspaceName(null);

        welcomeButton.setGraphic(new FontIcon(Codicons.ARROW_LEFT));
        welcomeButton.getStyleClass().add("header-action-button");
        welcomeButton.setOnAction(e -> onReturnToWelcome.run());
        setShowingDocument(false);

        getChildren().addAll(smallLogo, brandTitle, versionTag, spacer, workspacePill, welcomeButton);
    }

    public void setWorkspaceName(String name) {
        boolean visible = name != null && !name.isBlank();
        workspaceNameLabel.setText(visible ? name : "");
        workspacePill.setVisible(visible);
        workspacePill.setManaged(visible);
    }

    public void setShowingDocument(boolean showingDocument) {
        welcomeButton.setVisible(showingDocument);
        welcomeButton.setManaged(showingDocument);
    }
}
