package rkcc.studio.ui;

import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.editor.DocumentManager;
import rkcc.studio.editor.DocumentModel;
import rkcc.studio.settings.EditorPreferences;
import rkcc.studio.settings.RecentProjectsStore;
import rkcc.studio.ui.editor.RichTextEditorSurface;
import rkcc.studio.workspace.WorkspaceService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SplitEditorAndUiIntegrationTest {

    @BeforeAll
    static void startJavaFxToolkit() throws Exception {
        JavaFxTestToolkit.ensureStarted();
    }

    @Test
    void supportsCodeFoldingWithoutModifyingDocumentAndSharesEditsAcrossSplitGroups(@TempDir Path tempDir) throws Exception {
        Path javaFile = Files.writeString(tempDir.resolve("Sample.java"), """
            public class Sample {
                public void hello() {
                    System.out.println("Hi");
                }
            }
            """);

        CompletableFuture<Void> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                EditorPreferences prefs = new EditorPreferences();
                WorkspaceService workspaceService = new WorkspaceService(new RecentProjectsStore(tempDir.resolve("recent.tsv"), 10));
                DocumentManager docManager = new DocumentManager(workspaceService);
                DocumentModel sharedDoc = docManager.openFile(javaFile);

                EditorWorkspacePane workspacePane = new EditorWorkspacePane(
                    docManager, prefs, new CommandRegistry(), () -> {}, d -> true, null, msg -> {});
                Scene scene = new Scene(workspacePane, 1100, 700);
                new rkcc.studio.ui.theme.ThemeManager().apply(scene);
                javafx.stage.Stage tempStage = new javafx.stage.Stage();
                tempStage.setScene(scene);
                tempStage.setX(-2000);
                tempStage.setY(-2000);
                workspacePane.openOrSelectDocument(sharedDoc);
                tempStage.show();

                Platform.runLater(() -> {
                    try {
                        RichTextEditorSurface leftSurface = workspacePane.activeEditorSurface().orElseThrow();
                        assertEquals("java", leftSurface.activeLanguage().id());

                        // Fold block at line 1 (hello method) without deleting source characters
                        String beforeFoldText = leftSurface.text();
                        leftSurface.goToLine(2, 1);
                        leftSurface.foldCurrentBlock();
                        assertFalse(leftSurface.codeArea().isFolded(1));
                        assertTrue(leftSurface.codeArea().isFolded(2));
                        assertEquals(beforeFoldText, sharedDoc.currentText());

                        leftSurface.unfoldCurrentBlock();
                        assertFalse(leftSurface.codeArea().isFolded(2));

                        // Split horizontally sharing the same DocumentModel
                        workspacePane.splitEditor(Orientation.HORIZONTAL, true);
                        assertEquals(2, workspacePane.groupCount());
                        RichTextEditorSurface rightSurface = workspacePane.activeEditorSurface().orElseThrow();

                        // Edit from right split -> synchronizes cleanly to left split via shared DocumentModel
                        rightSurface.replaceRange(0, 0, "// header\n");
                        assertTrue(sharedDoc.currentText().startsWith("// header\n"));
                        assertEquals(sharedDoc.currentText(), rightSurface.text());

                        // Closing right group keeps shared document open safely
                        workspacePane.closeActiveGroup();
                        assertEquals(1, workspacePane.groupCount());
                        assertEquals(1, docManager.openDocuments().size());
                        done.complete(null);
                    } catch (Throwable t) {
                        done.completeExceptionally(t);
                    } finally {
                        tempStage.close();
                    }
                });
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        done.get(15, TimeUnit.SECONDS);
    }
}
