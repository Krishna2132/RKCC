package rkcc.studio.commands;

import java.util.Objects;

/**
 * Metadata and execution descriptor for an editor command.
 */
public record StudioCommand(
    String id,
    String title,
    String description,
    String shortcutHint,
    boolean implemented,
    Runnable action
) {

    public StudioCommand {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(shortcutHint, "shortcutHint must not be null");
        if (implemented && action == null) {
            throw new IllegalArgumentException("Implemented commands must provide an action");
        }
    }

    public void execute() {
        if (implemented && action != null) {
            action.run();
        }
    }
}
