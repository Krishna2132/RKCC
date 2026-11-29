package rkcc.studio.extensions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.commands.ShortcutManager;
import rkcc.studio.commands.StudioCommand;
import rkcc.studio.commands.StudioCommands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShortcutAndExtensionTest {

    @TempDir
    Path tempDir;

    @Test
    void shortcutManagerAndCommandSearchCoverMilestoneShortcuts() {
        ShortcutManager shortcuts = new ShortcutManager();
        assertTrue(shortcuts.bindingFor(StudioCommands.NEW_FILE).isPresent());
        assertTrue(shortcuts.bindingFor(StudioCommands.FIND).isPresent());
        assertTrue(shortcuts.bindingFor(StudioCommands.COMMAND_PALETTE).isPresent());
        assertEquals("Ctrl+K, S", shortcuts.displayTextFor(StudioCommands.SAVE_ALL));

        CommandRegistry registry = new CommandRegistry();
        registry.register(new StudioCommand(
            StudioCommands.NEW_FILE, "File", "New File", "Create buffer", "Ctrl+N", true, null, () -> true, () -> {}));
        registry.register(new StudioCommand(
            StudioCommands.FIND, "Edit", "Find", "Search text", "Ctrl+F", true, null, () -> true, () -> {}));

        assertEquals(1, registry.search("find").size());
        assertEquals(2, registry.search("").size());
    }

    @Test
    void extensionCatalogRemainsHonestlyEmptyAndInspectsValidVsixManifest() throws IOException {
        ExtensionCatalogService service = new ExtensionCatalogService(tempDir.resolve("extensions"));
        assertTrue(service.entriesForCategory(ExtensionEntry.Status.INSTALLED, "").isEmpty());
        assertTrue(service.entriesForCategory(ExtensionEntry.Status.AVAILABLE, "").isEmpty());

        Path vsix = tempDir.resolve("sample.vsix");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(vsix))) {
            zos.putNextEntry(new ZipEntry("extension/package.json"));
            String manifest = """
                {
                  "name": "rkcc-sample",
                  "displayName": "RKCC Sample Language",
                  "publisher": "rkcc-dev",
                  "version": "0.2.0",
                  "description": "Sample package manifest"
                }
                """;
            zos.write(manifest.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        var inspected = service.inspectVsixArchive(vsix);
        assertTrue(inspected.hasPackageManifest());
        assertEquals("RKCC Sample Language", inspected.name());
        assertEquals("rkcc-dev", inspected.publisher());
        assertEquals("0.2.0", inspected.version());
    }
}
