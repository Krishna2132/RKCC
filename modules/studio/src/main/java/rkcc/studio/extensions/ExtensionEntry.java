package rkcc.studio.extensions;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Extension metadata descriptor for the RKCC Studio Extensions Hub foundation.
 */
public record ExtensionEntry(
    String id,
    String displayName,
    String publisher,
    String version,
    String description,
    Status status,
    boolean enabled,
    String compatibilityNote,
    Path manifestPath
) {

    public enum Status {
        INSTALLED,
        AVAILABLE,
        RECOMMENDED,
        UPDATE_AVAILABLE
    }

    public ExtensionEntry {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(publisher, "publisher must not be null");
        Objects.requireNonNull(version, "version must not be null");
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(compatibilityNote, "compatibilityNote must not be null");
    }
}
