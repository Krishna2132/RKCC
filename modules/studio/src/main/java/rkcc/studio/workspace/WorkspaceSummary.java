package rkcc.studio.workspace;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Snapshot metadata for an opened workspace directory.
 */
public record WorkspaceSummary(
    Path rootPath,
    String name,
    int immediateFileCount,
    int immediateDirectoryCount
) {

    public WorkspaceSummary {
        Objects.requireNonNull(rootPath, "rootPath must not be null");
        Objects.requireNonNull(name, "name must not be null");
        if (immediateFileCount < 0 || immediateDirectoryCount < 0) {
            throw new IllegalArgumentException("Counts cannot be negative");
        }
    }
}
