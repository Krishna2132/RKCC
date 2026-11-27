package rkcc.studio.ui.theme;

import java.util.Map;

/**
 * Design token definitions and stylesheet descriptor for Midnight Violet.
 */
public enum StudioTheme {

    MIDNIGHT_VIOLET(
        "Midnight Violet",
        "/rkcc/studio/theme/midnight-violet.css",
        Map.ofEntries(
            Map.entry("editorBackground", "#111318"),
            Map.entry("sidebarBackground", "#191C23"),
            Map.entry("toolbarBackground", "#20232C"),
            Map.entry("elevatedSurface", "#252833"),
            Map.entry("primaryAccent", "#A78BFA"),
            Map.entry("secondaryAccent", "#C4B5FD"),
            Map.entry("primaryText", "#E4E4E7"),
            Map.entry("secondaryText", "#9296A5"),
            Map.entry("border", "#303441"),
            Map.entry("success", "#7DD3A5"),
            Map.entry("warning", "#FBBF24"),
            Map.entry("error", "#F87171"),
            Map.entry("selection", "#30283E")
        )
    );

    private final String displayName;
    private final String stylesheetResource;
    private final Map<String, String> tokens;

    StudioTheme(String displayName, String stylesheetResource, Map<String, String> tokens) {
        this.displayName = displayName;
        this.stylesheetResource = stylesheetResource;
        this.tokens = tokens;
    }

    public String displayName() {
        return displayName;
    }

    public String stylesheetResource() {
        return stylesheetResource;
    }

    public Map<String, String> tokens() {
        return tokens;
    }
}
