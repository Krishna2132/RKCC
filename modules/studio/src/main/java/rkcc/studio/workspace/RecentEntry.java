package rkcc.studio.workspace;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;

/**
 * Represents a recently opened file or workspace folder.
 */
public record RecentEntry(Path path, EntryKind kind, Instant lastOpened) {

    public enum EntryKind {
        FILE,
        FOLDER
    }

    public RecentEntry {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(kind, "kind must not be null");
        Objects.requireNonNull(lastOpened, "lastOpened must not be null");
        path = path.toAbsolutePath().normalize();
    }

    public String displayName() {
        Path fileName = path.getFileName();
        return fileName != null ? fileName.toString() : path.toString();
    }
}
