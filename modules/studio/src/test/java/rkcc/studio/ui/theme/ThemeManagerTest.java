package rkcc.studio.ui.theme;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThemeManagerTest {

    @Test
    void resolvesMidnightVioletStylesheetAndPaletteTokens() throws IOException {
        ThemeManager manager = new ThemeManager();
        URL url = manager.resolveStylesheetUrl(StudioTheme.MIDNIGHT_VIOLET);
        assertNotNull(url);

        String css;
        try (InputStream stream = url.openStream()) {
            css = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        Map<String, String> tokens = StudioTheme.MIDNIGHT_VIOLET.tokens();
        assertEquals("#111318", tokens.get("editorBackground"));
        assertEquals("#191C23", tokens.get("sidebarBackground"));
        assertEquals("#20232C", tokens.get("toolbarBackground"));
        assertEquals("#252833", tokens.get("elevatedSurface"));
        assertEquals("#A78BFA", tokens.get("primaryAccent"));
        assertEquals("#C4B5FD", tokens.get("secondaryAccent"));
        assertEquals("#E4E4E7", tokens.get("primaryText"));
        assertEquals("#9296A5", tokens.get("secondaryText"));
        assertEquals("#303441", tokens.get("border"));
        assertEquals("#7DD3A5", tokens.get("success"));
        assertEquals("#FBBF24", tokens.get("warning"));
        assertEquals("#F87171", tokens.get("error"));
        assertEquals("#30283E", tokens.get("selection"));

        for (String hexValue : tokens.values()) {
            assertTrue(
                css.contains(hexValue),
                "External CSS must define Midnight Violet color " + hexValue
            );
        }
    }
}
