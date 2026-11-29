package rkcc.studio.settings;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Persists and restores user-local RKCC Studio session state without touching repository files.
 */
public final class SessionPersistenceService {

    private static final String DELIM = "\t";
    private final Path sessionFilePath;

    public SessionPersistenceService() {
        this(defaultSessionPath());
    }

    public SessionPersistenceService(Path sessionFilePath) {
        this.sessionFilePath = Objects.requireNonNull(sessionFilePath, "sessionFilePath must not be null");
    }

    public static Path defaultSessionPath() {
        return Path.of(System.getProperty("user.home"), ".rkcc-studio", "session.properties");
    }

    public Path sessionFilePath() {
        return sessionFilePath;
    }

    public SessionState load(StudioSettings defaults) {
        SessionState fallback = SessionState.defaults(defaults);
        if (!Files.isRegularFile(sessionFilePath)) {
            return fallback;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(sessionFilePath, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException ex) {
            return fallback;
        }

        List<Path> workspaces = parsePaths(props.getProperty("workspace.roots", ""));
        List<Path> openFiles = parsePaths(props.getProperty("open.files", ""));
        String activeRaw = props.getProperty("active.file", "").trim();
        Path activeFile = activeRaw.isEmpty() ? null : Path.of(activeRaw).toAbsolutePath().normalize();

        Map<String, Integer> cursors = new LinkedHashMap<>();
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("cursor.")) {
                String pathKey = key.substring("cursor.".length());
                try {
                    cursors.put(pathKey, Math.max(0, Integer.parseInt(props.getProperty(key))));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        return new SessionState(
            workspaces,
            openFiles,
            activeFile,
            cursors,
            Boolean.parseBoolean(props.getProperty("sidebar.visible", String.valueOf(fallback.sidebarVisible()))),
            parseDouble(props.getProperty("sidebar.width"), fallback.sidebarWidth(), 180.0, 600.0),
            Boolean.parseBoolean(props.getProperty("dock.visible", String.valueOf(fallback.dockVisible()))),
            parseDouble(props.getProperty("window.width"), fallback.windowWidth(), defaults.minimumWidth(), 4096.0),
            parseDouble(props.getProperty("window.height"), fallback.windowHeight(), defaults.minimumHeight(), 2160.0),
            Boolean.parseBoolean(props.getProperty("window.maximized", "false")),
            parseDouble(props.getProperty("pref.fontSize"), fallback.fontSize(),
                EditorPreferences.MIN_FONT_SIZE, EditorPreferences.MAX_FONT_SIZE),
            Boolean.parseBoolean(props.getProperty("pref.wordWrap", "false")),
            (int) parseDouble(props.getProperty("pref.tabWidth"), fallback.tabWidth(), 2, 8),
            Boolean.parseBoolean(props.getProperty("pref.insertSpaces", "true")),
            Boolean.parseBoolean(props.getProperty("pref.autoSave", "false")),
            Boolean.parseBoolean(props.getProperty("pref.showHiddenFiles", "false"))
        );
    }

    public void save(SessionState state) throws IOException {
        Objects.requireNonNull(state, "state must not be null");
        Path parent = sessionFilePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties props = new Properties();
        props.setProperty("workspace.roots", joinPaths(state.workspaceFolders()));
        props.setProperty("open.files", joinPaths(state.openFiles()));
        props.setProperty("active.file", state.activeFile() != null ? state.activeFile().toString() : "");
        props.setProperty("sidebar.visible", String.valueOf(state.sidebarVisible()));
        props.setProperty("sidebar.width", String.valueOf(state.sidebarWidth()));
        props.setProperty("dock.visible", String.valueOf(state.dockVisible()));
        props.setProperty("window.width", String.valueOf(state.windowWidth()));
        props.setProperty("window.height", String.valueOf(state.windowHeight()));
        props.setProperty("window.maximized", String.valueOf(state.windowMaximized()));
        props.setProperty("pref.fontSize", String.valueOf(state.fontSize()));
        props.setProperty("pref.wordWrap", String.valueOf(state.wordWrap()));
        props.setProperty("pref.tabWidth", String.valueOf(state.tabWidth()));
        props.setProperty("pref.insertSpaces", String.valueOf(state.insertSpaces()));
        props.setProperty("pref.autoSave", String.valueOf(state.autoSave()));
        props.setProperty("pref.showHiddenFiles", String.valueOf(state.showHiddenFiles()));

        for (var entry : state.cursorOffsets().entrySet()) {
            props.setProperty("cursor." + entry.getKey(), String.valueOf(entry.getValue()));
        }

        try (Writer writer = Files.newBufferedWriter(sessionFilePath, StandardCharsets.UTF_8)) {
            props.store(writer, "RKCC Studio local session state");
        }
    }

    private static List<Path> parsePaths(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<Path> paths = new ArrayList<>();
        for (String token : raw.split(DELIM)) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                paths.add(Path.of(trimmed).toAbsolutePath().normalize());
            }
        }
        return paths;
    }

    private static String joinPaths(List<Path> paths) {
        if (paths == null || paths.isEmpty()) {
            return "";
        }
        return paths.stream().map(Path::toString).reduce((a, b) -> a + DELIM + b).orElse("");
    }

    private static double parseDouble(String raw, double fallback, double min, double max) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? Math.max(min, Math.min(max, v)) : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
