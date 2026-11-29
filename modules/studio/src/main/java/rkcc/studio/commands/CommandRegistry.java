package rkcc.studio.commands;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Central command registry shared across menus, shortcuts, context menus, and Command Palette.
 */
public final class CommandRegistry {

    private final Map<String, StudioCommand> commands = new LinkedHashMap<>();

    public void register(StudioCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        commands.put(command.id(), command);
    }

    public Optional<StudioCommand> find(String id) {
        return Optional.ofNullable(commands.get(id));
    }

    public boolean execute(String id) {
        StudioCommand command = commands.get(id);
        if (command == null || !command.isAvailableNow()) {
            return false;
        }
        command.execute();
        return true;
    }

    public Collection<StudioCommand> allCommands() {
        return Collections.unmodifiableCollection(commands.values());
    }

    public List<StudioCommand> search(String query) {
        if (query == null || query.isBlank()) {
            return List.copyOf(commands.values());
        }
        String needle = query.trim().toLowerCase(Locale.ROOT);
        return commands.values().stream()
            .filter(cmd ->
                cmd.title().toLowerCase(Locale.ROOT).contains(needle)
                    || cmd.category().toLowerCase(Locale.ROOT).contains(needle)
                    || cmd.description().toLowerCase(Locale.ROOT).contains(needle))
            .toList();
    }
}
