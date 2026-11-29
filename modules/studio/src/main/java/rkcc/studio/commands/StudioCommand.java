package rkcc.studio.commands;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Centralized metadata, availability predicate, and action descriptor for an editor command.
 */
public record StudioCommand(
    String id,
    String category,
    String title,
    String description,
    String shortcutHint,
    boolean implemented,
    String plannedMilestone,
    BooleanSupplier enabledWhen,
    Runnable action
) {

    public StudioCommand(
        String id,
        String title,
        String description,
        String shortcutHint,
        boolean implemented,
        Runnable action
    ) {
        this(id, "General", title, description, shortcutHint, implemented, null, () -> true, action);
    }

    public StudioCommand {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(shortcutHint, "shortcutHint must not be null");
        if (enabledWhen == null) {
            enabledWhen = () -> true;
        }
        if (implemented && action == null) {
            throw new IllegalArgumentException("Implemented commands must provide an action");
        }
    }

    public boolean isAvailableNow() {
        return implemented && enabledWhen.getAsBoolean();
    }

    public void execute() {
        if (isAvailableNow() && action != null) {
            action.run();
        }
    }
}
