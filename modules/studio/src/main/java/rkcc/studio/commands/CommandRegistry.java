package rkcc.studio.commands;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Registry storing all studio commands and dispatching implemented actions by id.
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
        if (command == null || !command.implemented()) {
            return false;
        }
        command.execute();
        return true;
    }

    public Collection<StudioCommand> allCommands() {
        return Collections.unmodifiableCollection(commands.values());
    }
}
