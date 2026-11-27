package rkcc.studio.editor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.studio.settings.RecentProjectsStore;
import rkcc.studio.workspace.WorkspaceService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentManagerTest {

    @TempDir
    Path tempDir;

    @Test
    void createsUniqueUntitledDocumentsWithIndependentContentAndCursorState() {
        WorkspaceService workspace = new WorkspaceService(
            new RecentProjectsStore(tempDir.resolve("recent.tsv"), 5));
        DocumentManager manager = new DocumentManager(workspace);

        DocumentModel first = manager.createUntitled();
        DocumentModel second = manager.createUntitled();

        assertEquals("Untitled-1", first.displayName());
        assertEquals("Untitled-2", second.displayName());
        assertEquals(second, manager.activeDocument().orElseThrow());

        first.updateText("public class One {}");
        first.updateSelection(7, 12);
        second.updateText("print('two')");
        second.updateSelection(0, 5);

        assertEquals("public class One {}", first.currentText());
        assertEquals("print('two')", second.currentText());
        assertTrue(first.isDirty());
        assertTrue(second.isDirty());

        manager.switchNext();
        assertEquals(first, manager.activeDocument().orElseThrow());
        assertEquals(7, first.anchorOffset());
        assertEquals(12, first.caretOffset());

        manager.closeDocument(first);
        assertEquals(1, manager.openDocuments().size());
        assertEquals(second, manager.activeDocument().orElseThrow());
    }

    @Test
    void preservesCrlfLineEndingsAndTracksSaveAll() throws IOException {
        WorkspaceService workspace = new WorkspaceService(
            new RecentProjectsStore(tempDir.resolve("recent.tsv"), 5));
        DocumentManager manager = new DocumentManager(workspace);

        Path javaFile = tempDir.resolve("Sample.java");
        Files.writeString(javaFile, "class Sample {\r\n    int x = 1;\r\n}\r\n", StandardCharsets.UTF_8);

        DocumentModel opened = manager.openFile(javaFile);
        assertEquals(LanguageMode.JAVA, opened.languageMode());
        assertEquals(LineEnding.CRLF, opened.lineEnding());
        assertFalse(opened.isDirty());

        opened.updateText("class Sample {\n    int x = 42;\n}\n");
        assertTrue(opened.isDirty());

        assertEquals(1, manager.saveAll().size());
        assertFalse(opened.isDirty());
        String persisted = Files.readString(javaFile, StandardCharsets.UTF_8);
        assertEquals("class Sample {\r\n    int x = 42;\r\n}\r\n", persisted);

        Path copyTarget = tempDir.resolve("SampleCopy.java");
        manager.saveDocumentAs(opened, copyTarget);
        assertEquals(copyTarget.toAbsolutePath().normalize(), opened.filePath());
        assertTrue(Files.isRegularFile(copyTarget));
    }

    @Test
    void rejectsBinaryOrInvalidUtf8FileWithMeaningfulError() throws IOException {
        WorkspaceService workspace = new WorkspaceService(
            new RecentProjectsStore(tempDir.resolve("recent.tsv"), 5));
        DocumentManager manager = new DocumentManager(workspace);

        Path binaryFile = tempDir.resolve("invalid.bin");
        Files.write(binaryFile, new byte[] { (byte) 0xFF, (byte) 0xFE, 0x00, (byte) 0x80 });

        assertThrows(IOException.class, () -> manager.openFile(binaryFile));
        assertThrows(IOException.class, () -> manager.openFile(tempDir.resolve("missing.java")));
    }

    @Test
    void stripsLeadingUtf8BomOnOpen() throws IOException {
        WorkspaceService workspace = new WorkspaceService(
            new RecentProjectsStore(tempDir.resolve("recent.tsv"), 5));
        DocumentManager manager = new DocumentManager(workspace);

        Path bomFile = tempDir.resolve("BomMain.java");
        Files.writeString(bomFile, "\uFEFFpackage demo;\n", StandardCharsets.UTF_8);

        DocumentModel doc = manager.openFile(bomFile);
        assertEquals("package demo;\n", doc.currentText());
    }
}
