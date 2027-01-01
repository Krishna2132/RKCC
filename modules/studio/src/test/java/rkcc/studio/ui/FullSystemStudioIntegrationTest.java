package rkcc.studio.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.studio.compiler.artifacts.ExportedAstNode;
import rkcc.studio.compiler.benchmark.PerformanceHistoryService;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.OptimizationLevel;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.configuration.PortableCompilerConfigRepository;
import rkcc.studio.compiler.configuration.SafeBuildCleanupService;
import rkcc.studio.compiler.diagnostics.CompilerDiagnostic;
import rkcc.studio.compiler.execution.CompilationResult;
import rkcc.studio.compiler.execution.CompilerProcessManager;
import rkcc.studio.compiler.execution.CompilerService;
import rkcc.studio.compiler.optimization.OptimizationConfiguration;
import rkcc.studio.compiler.provider.CompilerProviderRegistry;
import rkcc.studio.compiler.toolchain.ToolchainDetector;
import rkcc.studio.services.NotificationService;
import rkcc.studio.ui.compiler.CompilerExplorerPane;
import rkcc.studio.ui.compiler.DeveloperDockCompilerTabs;
import rkcc.studio.ui.editor.DiagnosticMarkerHelper;
import rkcc.studio.ui.editor.DiagnosticMarkerHelper.DiagnosticMarker;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Combined end-to-end verification in RKCC Studio across PR #10/#11 (language & AST),
 * PR #12 (extensions/marketplace), PR #13 (inline diagnostics + dock UX), PR #17
 * (shared-JVM JavaFX lifecycle), and Studio Compilation Acceleration (cache + metrics).
 */
final class FullSystemStudioIntegrationTest {

    @BeforeAll
    static void startToolkit() throws Exception {
        JavaFxTestToolkit.ensureStarted();
    }

    @Test
    void exercisesControlFlowAstCachingDiagnosticsAndUxDockTogether(@TempDir Path tempDir) throws Exception {
        Path loopSource = tempDir.resolve("LoopControl.java");
        String code = """
            boolean active = true;
            int total = 0;
            int steps = 0;
            for (int k = 0; k < 5; k++) {
                steps++;
                if (active && k == 3) {
                    break;
                }
                total = total + k;
            }
            """;
        Files.writeString(loopSource, code);

        CompilerService service = new CompilerService(
            CompilerProviderRegistry.createDefault(),
            new ToolchainDetector(),
            new PortableCompilerConfigRepository(),
            new SafeBuildCleanupService(),
            new CompilerProcessManager(),
            new PerformanceHistoryService(tempDir.resolve("perf.json")),
            tempDir.resolve("local.properties")
        );

        try {
            service.onWorkspaceChanged(tempDir);

            // 1. PR #11 + Acceleration MISS -> HIT
            CompilationResult miss = service.compileBlocking(loopSource, null, null);
            assertTrue(miss.success(), miss.summaryMessage() + " | " + miss.diagnostics());
            assertNotNull(miss.astRoot());
            Set<String> kinds = new HashSet<>();
            collectKinds(miss.astRoot(), kinds);
            assertTrue(kinds.contains("ForStatement"), "Expected ForStatement in AST: " + kinds);
            assertTrue(kinds.contains("IfStatement"), "Expected IfStatement in AST: " + kinds);
            assertTrue(kinds.contains("BreakStatement"), "Expected BreakStatement in AST: " + kinds);
            assertTrue(kinds.contains("UpdateExpression"), "Expected UpdateExpression in AST: " + kinds);
            assertTrue(kinds.contains("BooleanLiteral"), "Expected BooleanLiteral in AST: " + kinds);
            assertEquals(CacheStatus.MISS, miss.metrics().stageSnapshot().cacheStatus());

            CompilationResult hit = service.compileBlocking(loopSource, null, null);
            assertTrue(hit.success());
            assertEquals(CacheStatus.HIT, hit.metrics().stageSnapshot().cacheStatus());
            assertEquals(Boolean.TRUE, hit.accelerationReport().cacheStatistics().cacheHit());

            // 2. Explicit TAC override on control flow now succeeds and populates TAC/CFG/ASM alongside cache isolation
            CompilationResult tacControlFlow = service.compileBlocking(
                loopSource,
                null,
                new OptimizationConfiguration(true, OptimizationLevel.NONE, List.of(), false, true)
            );
            assertTrue(tacControlFlow.success(), tacControlFlow.summaryMessage() + " | " + tacControlFlow.diagnostics());
            assertTrue(tacControlFlow.assemblyText() != null && tacControlFlow.assemblyText().contains("__tac_lbl_for_cond"));
            assertFalse(tacControlFlow.irArtifacts().isEmpty());
            assertEquals(CacheStatus.MISS, tacControlFlow.metrics().stageSnapshot().cacheStatus());

            // Verify PR #13 inline marker computation on a semantic error line
            Path errFile = tempDir.resolve("Err.java");
            String errCode = "boolean ok = true;\nok++;\n";
            Files.writeString(errFile, errCode);
            CompilationResult errRes = service.compileBlocking(errFile, null, null);
            assertFalse(errRes.success());
            List<CompilerDiagnostic> diags = errRes.diagnostics();
            assertFalse(diags.isEmpty());
            List<DiagnosticMarker> markers = DiagnosticMarkerHelper.computeMarkers(errCode, diags);
            assertFalse(markers.isEmpty(), "Expected PR #13 inline diagnostic marker on error line");

            // 3. Verify Studio UI panels update cleanly on JavaFX FX thread with dark Midnight Violet theme
            CompletableFuture<Void> uiDone = new CompletableFuture<>();
            Platform.runLater(() -> {
                try {
                    NotificationService notifications = new NotificationService();
                    CompilerExplorerPane explorer = new CompilerExplorerPane(
                        service, notifications, p -> {}, (a, b) -> {}, (p, l, c) -> {}, () -> {}
                    );
                    DeveloperDockCompilerTabs dock = new DeveloperDockCompilerTabs(
                        service, notifications, () -> tempDir, (p, l, c) -> {}
                    );
                    dock.onCompilationCompleted(hit);
                    explorer.updateFromCompilation(hit, service.activeCapabilities());
                    dock.onCompilationCompleted(errRes);
                    explorer.updateFromCompilation(errRes, service.activeCapabilities());

                    // Ensure scene constructs and theme applies cleanly alongside stage tabs
                    Scene scene = new Scene(dock.performanceView().getParent() != null
                        ? (javafx.scene.Parent) dock.performanceView().getParent()
                        : new javafx.scene.layout.VBox(dock.problemsView(), dock.performanceView(), explorer),
                        1000, 680);
                    new rkcc.studio.ui.theme.ThemeManager().apply(scene);
                    uiDone.complete(null);
                } catch (Throwable t) {
                    uiDone.completeExceptionally(t);
                }
            });
            uiDone.get(15, TimeUnit.SECONDS);
        } finally {
            service.shutdown();
        }
    }

    private static void collectKinds(ExportedAstNode node, Set<String> out) {
        if (node == null) {
            return;
        }
        out.add(node.nodeKind());
        for (ExportedAstNode child : node.children()) {
            collectKinds(child, out);
        }
    }
}
