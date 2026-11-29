package rkcc.studio.settings;

import org.junit.jupiter.api.Test;
import rkcc.studio.app.StudioMetadata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StudioSettingsTest {

    @Test
    void defaultsMatchMilestoneWindowAndThemeSpecification() {
        StudioSettings defaults = StudioSettings.defaults();

        assertEquals("Midnight Violet", defaults.themeName());
        assertEquals(1440.0, defaults.defaultWidth());
        assertEquals(900.0, defaults.defaultHeight());
        assertEquals(1000.0, defaults.minimumWidth());
        assertEquals(650.0, defaults.minimumHeight());
        assertEquals(StudioMetadata.DEFAULT_WIDTH, defaults.defaultWidth());
        assertEquals(StudioMetadata.MIN_HEIGHT, defaults.minimumHeight());
    }

    @Test
    void rejectsInvalidDimensionsOrBlankTheme() {
        assertThrows(
            IllegalArgumentException.class,
            () -> new StudioSettings(" ", 1440, 900, 1000, 650, 10)
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> new StudioSettings("Midnight Violet", 900, 900, 1000, 650, 10)
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> new StudioSettings("Midnight Violet", 1440, 900, 1000, 650, 0)
        );
    }
}
