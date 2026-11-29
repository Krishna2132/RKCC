package rkcc.studio.ui.components;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Reusable action row control displaying an icon, title, subtitle, and shortcut or pending badge.
 */
public final class ActionRowButton extends Button {

    public ActionRowButton(
        Ikon icon,
        String title,
        String subtitle,
        String rightBadgeText,
        boolean implemented,
        Runnable onAction
    ) {
        setMaxWidth(Double.MAX_VALUE);
        getStyleClass().add(implemented ? "action-row" : "action-row-pending");

        FontIcon fontIcon = new FontIcon(icon);
        fontIcon.getStyleClass().add("action-row-icon");

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("action-row-title");

        Label subtitleLabel = new Label(subtitle);
        subtitleLabel.getStyleClass().add("action-row-subtitle");

        VBox textColumn = new VBox(2, titleLabel, subtitleLabel);
        textColumn.setAlignment(Pos.CENTER_LEFT);
        textColumn.setMinWidth(0);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(12, fontIcon, textColumn, spacer);
        row.setAlignment(Pos.CENTER_LEFT);

        if (implemented) {
            if (rightBadgeText != null && !rightBadgeText.isBlank()) {
                row.getChildren().add(new ShortcutBadge(rightBadgeText));
            }
            if (onAction != null) {
                setOnAction(event -> onAction.run());
            }
        } else {
            Label pendingBadge = new Label(
                rightBadgeText != null && !rightBadgeText.isBlank() ? rightBadgeText : "Pending");
            pendingBadge.getStyleClass().add("pending-badge");
            pendingBadge.setMinWidth(Region.USE_PREF_SIZE);
            row.getChildren().add(pendingBadge);
            setFocusTraversable(false);
        }

        setGraphic(row);
    }
}
