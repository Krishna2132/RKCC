package rkcc.studio.commands;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandRegistryTest {

    @Test
    void executesImplementedCommandsAndSkipsPendingOnes() {
        CommandRegistry registry = new CommandRegistry();
        AtomicBoolean invoked = new AtomicBoolean(false);

        registry.register(new StudioCommand(
            "studio.file.new",
            "New File",
            "Create buffer",
            "Ctrl+N",
            true,
            () -> invoked.set(true)
        ));
        registry.register(new StudioCommand(
            "studio.git.clone",
            "Clone Git Repository",
            "Future JGit integration",
            "Pending",
            false,
            null
        ));

        assertEquals(2, registry.allCommands().size());
        assertTrue(registry.execute("studio.file.new"));
        assertTrue(invoked.get());

        assertFalse(registry.execute("studio.git.clone"));
        assertFalse(registry.execute("studio.unknown"));
    }

    @Test
    void implementedCommandRequiresAction() {
        assertThrows(
            IllegalArgumentException.class,
            () -> new StudioCommand("id", "Title", "Desc", "Ctrl+X", true, null)
        );
    }
}
