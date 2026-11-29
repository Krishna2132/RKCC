package rkcc.studio.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Snapshot of persisted desktop IDE session layout, workspace roots, open files, and preferences.
 */
public record SessionState(
    List<Path> workspaceFolders,
    List<Path> openFiles,
    Path activeFile,
    Map<String, Integer> cursorOffsets,
    boolean sidebarVisible,
    double sidebarWidth,
    boolean dockVisible,
    double windowWidth,
    double windowHeight,
    boolean windowMaximized,
    double fontSize,
    boolean wordWrap,
    int tabWidth,
    boolean insertSpaces,
    boolean autoSave,
    boolean showHiddenFiles
) {

    public static SessionState defaults(StudioSettings studioDefaults) {
        return new SessionState(
            List.of(),
            List.of(),
            null,
            Map.of(),
            true,
            270.0,
            false,
            studioDefaults.defaultWidth(),
            studioDefaults.defaultHeight(),
            false,
            EditorPreferences.DEFAULT_FONT_SIZE,
            false,
            4,
            true,
            false,
            false
        );
    }
}
