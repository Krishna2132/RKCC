package rkcc.studio.ui.theme;

import javafx.scene.Scene;

import java.net.URL;
import java.util.Objects;

/**
 * Resolves and applies external CSS theme stylesheets to JavaFX scenes.
 */
public final class ThemeManager {

    private StudioTheme activeTheme;

    public ThemeManager() {
        this(StudioTheme.MIDNIGHT_VIOLET);
    }

    public ThemeManager(StudioTheme initialTheme) {
        this.activeTheme = Objects.requireNonNull(initialTheme, "initialTheme must not be null");
    }

    public StudioTheme activeTheme() {
        return activeTheme;
    }

    public URL resolveStylesheetUrl(StudioTheme theme) {
        Objects.requireNonNull(theme, "theme must not be null");
        URL url = ThemeManager.class.getResource(theme.stylesheetResource());
        if (url == null) {
            throw new IllegalStateException(
                "Stylesheet resource not found: " + theme.stylesheetResource());
        }
        return url;
    }

    public void apply(Scene scene) {
        apply(scene, activeTheme);
    }

    public void apply(Scene scene, StudioTheme theme) {
        Objects.requireNonNull(scene, "scene must not be null");
        URL url = resolveStylesheetUrl(theme);
        String externalForm = url.toExternalForm();
        scene.getStylesheets().clear();
        scene.getStylesheets().add(externalForm);
        this.activeTheme = theme;
    }
}
