package rkcc.studio.settings;

import rkcc.studio.app.StudioMetadata;

/**
 * Application configuration defaults and validated runtime settings.
 */
public record StudioSettings(
    String themeName,
    double defaultWidth,
    double defaultHeight,
    double minimumWidth,
    double minimumHeight,
    int maxRecentEntries
) {

    public StudioSettings {
        if (themeName == null || themeName.isBlank()) {
            throw new IllegalArgumentException("themeName must not be blank");
        }
        if (defaultWidth < minimumWidth || defaultHeight < minimumHeight) {
            throw new IllegalArgumentException("Default dimensions cannot be smaller than minimum dimensions");
        }
        if (minimumWidth <= 0 || minimumHeight <= 0) {
            throw new IllegalArgumentException("Minimum dimensions must be positive");
        }
        if (maxRecentEntries < 1) {
            throw new IllegalArgumentException("maxRecentEntries must be at least 1");
        }
    }

    public static StudioSettings defaults() {
        return new StudioSettings(
            StudioMetadata.THEME_NAME,
            StudioMetadata.DEFAULT_WIDTH,
            StudioMetadata.DEFAULT_HEIGHT,
            StudioMetadata.MIN_WIDTH,
            StudioMetadata.MIN_HEIGHT,
            10
        );
    }
}
