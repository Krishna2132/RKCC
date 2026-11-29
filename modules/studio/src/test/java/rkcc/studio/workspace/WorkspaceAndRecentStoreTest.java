package rkcc.studio.workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.studio.settings.RecentProjectsStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkspaceAndRecentStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void returnsHonestEmptyRecentListBeforeAnyProjectIsOpened() {
        RecentProjectsStore store = new RecentProjectsStore(tempDir.resolve("recent.tsv"), 5);
        WorkspaceService service = new WorkspaceService(store);

        assertTrue(service.recentEntries().isEmpty());
        assertTrue(service.activeWorkspace().isEmpty());
    }

    @Test
    void opensFolderReadsAndWritesFilesAndPersistsRecentEntries() throws IOException {
        Path storeFile = tempDir.resolve("config/recent.tsv");
        RecentProjectsStore store = new RecentProjectsStore(storeFile, 3);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-27T00:00:00Z"), ZoneOffset.UTC);
        WorkspaceService service = new WorkspaceService(store, fixedClock);

        Path projectDir = Files.createDirectory(tempDir.resolve("sample-project"));
        Files.createDirectory(projectDir.resolve("src"));
        Path sourceFile = projectDir.resolve("Main.java");
        service.writeFile(sourceFile, "class Main {}\n");

        WorkspaceSummary summary = service.openFolder(projectDir);
        assertEquals("sample-project", summary.name());
        assertEquals(1, summary.immediateFileCount());
        assertEquals(1, summary.immediateDirectoryCount());
        assertTrue(service.activeWorkspace().isPresent());

        String loaded = service.readFile(sourceFile);
        assertEquals("class Main {}\n", loaded);

        List<RecentEntry> recent = service.recentEntries();
        assertEquals(2, recent.size());
        assertEquals(RecentEntry.EntryKind.FILE, recent.get(0).kind());
        assertEquals(sourceFile.toAbsolutePath().normalize(), recent.get(0).path());
        assertEquals(RecentEntry.EntryKind.FOLDER, recent.get(1).kind());
        assertEquals(projectDir.toAbsolutePath().normalize(), recent.get(1).path());

        service.clearRecentEntries();
        assertTrue(service.recentEntries().isEmpty());
    }

    @Test
    void rejectsMissingFolderOrFileCleanly() {
        RecentProjectsStore store = new RecentProjectsStore(tempDir.resolve("recent.tsv"), 5);
        WorkspaceService service = new WorkspaceService(store);

        assertThrows(IOException.class, () -> service.openFolder(tempDir.resolve("missing-dir")));
        assertThrows(IOException.class, () -> service.readFile(tempDir.resolve("missing-file.txt")));
    }
}
