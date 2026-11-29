package rkcc.studio.ui.editor;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.editor.DocumentModel;
import rkcc.studio.editor.SearchEngine;
import rkcc.studio.settings.EditorPreferences;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudioUiSurfaceTest {

    private static final AtomicBoolean TOOLKIT_STARTED = new AtomicBoolean(false);

    @BeforeAll
    static void startJavaFxToolkit() throws Exception {
        if (TOOLKIT_STARTED.compareAndSet(false, true)) {
            CompletableFuture<Void> ready = new CompletableFuture<>();
            try {
                Platform.startup(() -> ready.complete(null));
            } catch (IllegalStateException alreadyRunning) {
                ready.complete(null);
            }
            ready.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void exercisesRichTextSurfaceEditingClipboardUndoRedoIndentAndWrap() throws Exception {
        CompletableFuture<Void> testDone = new CompletableFuture<>();
        Platform.runLater(() -> {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            String previousClipboard = clipboard.hasString() ? clipboard.getString() : null;
            try {
                DocumentModel doc = new DocumentModel("Untitled-1");
                EditorPreferences prefs = new EditorPreferences();
                RichTextEditorSurface surface = new RichTextEditorSurface(
                    doc, prefs, new CommandRegistry(), null, null);
                Scene scene = new Scene(surface.viewNode(), 800, 600);
                new rkcc.studio.ui.theme.ThemeManager().apply(scene);

                // Initial clean undo/redo state
                assertFalse(surface.canUndo());
                assertFalse(surface.canRedo());

                // Typing & multiline insertion
                surface.replaceRange(0, 0, "public class Demo {\nint x = 1;\n}");
                assertTrue(doc.isDirty());
                assertTrue(surface.canUndo());

                // Search highlight must not clear/corrupt text or disable undo
                var matches = SearchEngine.findAll(surface.text(), "int", true);
                assertEquals(1, matches.size());
                surface.highlightSearchMatches(matches, 0);
                surface.clearSearchHighlights();

                // Native OS Clipboard Copy / Cut / Paste including Unicode
                surface.selectRange(20, 30); // "int x = 1;"
                surface.copy();
                assertEquals("int x = 1;", clipboard.getString());

                surface.cut();
                assertEquals("public class Demo {\n\n}", surface.text());

                ClipboardContent unicode = new ClipboardContent();
                unicode.putString("String msg = \"RKCC ✓\";");
                clipboard.setContent(unicode);
                surface.paste();
                assertTrue(surface.text().contains("String msg = \"RKCC ✓\";"));

                // Undo and Redo
                assertTrue(surface.canUndo());
                surface.undo();
                assertFalse(surface.text().contains("RKCC ✓"));
                assertTrue(surface.canRedo());
                surface.redo();
                assertTrue(surface.text().contains("RKCC ✓"));

                // Indentation & Word Wrap & Go to Line
                surface.selectRange(20, 20);
                surface.indentSelectionOrLine();
                assertTrue(surface.text().contains("    String msg"));
                surface.unindentSelectionOrLine();
                assertFalse(surface.text().contains("    String msg"));

                assertFalse(surface.isWordWrap());
                surface.toggleWordWrap();
                assertTrue(surface.isWordWrap());

                surface.goToLine(2, 1);
                assertEquals(2, surface.currentLine());

                testDone.complete(null);
            } catch (Throwable ex) {
                testDone.completeExceptionally(ex);
            } finally {
                if (previousClipboard != null) {
                    ClipboardContent restore = new ClipboardContent();
                    restore.putString(previousClipboard);
                    clipboard.setContent(restore);
                }
            }
        });
        testDone.get(15, TimeUnit.SECONDS);
    }
}
