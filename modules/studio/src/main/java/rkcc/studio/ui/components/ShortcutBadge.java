package rkcc.studio.ui.components;

import javafx.scene.control.Label;

/**
 * Compact monospace keycap label displaying a keyboard shortcut hint.
 */
public final class ShortcutBadge extends Label {

    public ShortcutBadge(String shortcutText) {
        super(shortcutText);
        getStyleClass().add("shortcut-badge");
        setMinWidth(USE_PREF_SIZE);
    }
}
