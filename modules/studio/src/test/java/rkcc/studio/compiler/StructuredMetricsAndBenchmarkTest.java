package rkcc.studio.compiler;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.studio.compiler.acceleration.AccelerationConfiguration;
import rkcc.studio.compiler.benchmark.BenchmarkRequest;
import rkcc.studio.compiler.benchmark.BenchmarkResult;
import rkcc.studio.compiler.benchmark.CompilationMetrics;
import rkcc.studio.compiler.benchmark.CompilerStageMetricsSnapshot;
import rkcc.studio.compiler.benchmark.PerformanceHistoryService;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.configuration.PortableCompilerConfigRepository;
import rkcc.studio.compiler.configuration.SafeBuildCleanupService;
import rkcc.studio.compiler.execution.CompilationResult;
import rkcc.studio.compiler.execution.CompilerProcessManager;
import rkcc.studio.compiler.execution.CompilerService;
import rkcc.studio.compiler.provider.CompilerProviderRegistry;
import rkcc.studio.compiler.toolchain.ToolchainDetector;
import rkcc.studio.services.NotificationService;
import rkcc.studio.ui.JavaFxTestToolkit;
import rkcc.studio.ui.compiler.DeveloperDockCompilerTabs;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StructuredMetricsAndBenchmarkTest {

    @BeforeAll
    static void startFx() throws Exception {
        JavaFxTestToolkit.ensureStarted();
    }

    @Test
    void performanceDashboardSeparatesMissStagesFromHitHistoricalCost(@TempDir Path tempDir) throws Exception {
        Path source = tempDir.resolve("PerfDemo.java");
        Files.writeString(source, "int x = 6 * 7;\nint y = x + 3;\n");

        CompilerService service = new CompilerService(
            CompilerProviderRegistry.createDefault(),
            new ToolchainDetector(),
            new PortableCompilerConfigRepository(),
            new SafeBuildCleanupService(),
            new CompilerProcessManager(),
            new PerformanceHistoryService(tempDir.resolve("hist.json")),
            tempDir.resolve("local.json")
        );
        try {
            service.onWorkspaceChanged(tempDir);
            CompilationResult miss = service.compileBlocking(source, null, null);
            CompilationResult hit = service.compileBlocking(source, null, null);

            assertTrue(miss.success() && hit.success());
            CompilerStageMetricsSnapshot missSnap = miss.metrics().stageSnapshot();
            CompilerStageMetricsSnapshot hitSnap = hit.metrics().stageSnapshot();
            assertEquals(CacheStatus.MISS, missSnap.cacheStatus());
            assertEquals(CacheStatus.HIT, hitSnap.cacheStatus());
            assertFalse(missSnap.stageNanos().isEmpty());
            assertTrue(hitSnap.stageNanos().keySet().stream().noneMatch(name -> !name.startsWith("Native ")),
                "Cache HIT snapshot must not contain compiler pipeline stages");
            assertTrue(missSnap.formattedTable().contains("Cache: MISS"));
            assertTrue(hitSnap.formattedJson().contains("\"cache\":\"HIT\""));

            CompletableFuture<Void> done = new CompletableFuture<>();
            Platform.runLater(() -> {
                try {
                    DeveloperDockCompilerTabs tabs = new DeveloperDockCompilerTabs(
                        service, new NotificationService(), () -> tempDir, (p, l, c) -> {});

                    tabs.onCompilationCompleted(miss);
                    assertFalse(findLabelsContaining(tabs.performanceView(), "CACHE MISS").isEmpty());
                    assertFalse(findProgressBars(tabs.performanceView()).isEmpty(),
                        "Cache MISS should render horizontal stage timing bars");
                    Button copyTable = findButton(tabs.performanceView(), "Copy Table");
                    Button copyJson = findButton(tabs.performanceView(), "Copy JSON");
                    assertNotNull(copyTable);
                    assertNotNull(copyJson);
                    assertFalse(copyTable.isDisabled());
                    assertFalse(copyJson.isDisabled());

                    tabs.onCompilationCompleted(hit);
                    assertFalse(findLabelsContaining(tabs.performanceView(), "CACHE HIT").isEmpty());
                    assertFalse(findLabelsContaining(tabs.performanceView(), "did not re-execute").isEmpty());
                    assertTrue(findProgressBars(tabs.performanceView()).isEmpty(),
                        "Cache HIT must never show compiler stage bars as re-executing");
                    done.complete(null);
                } catch (Throwable ex) {
                    done.completeExceptionally(ex);
                }
            });
            done.get(15, TimeUnit.SECONDS);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void benchmarkComparesTrueUncachedBaselineAgainstCacheHit(@TempDir Path tempDir) throws Exception {
        Path source = tempDir.resolve("BenchDemo.java");
        Files.writeString(source, "int a = 10;\nint b = a * 2 + 5;\nint c = b - 1;\n");

        CompilerService service = new CompilerService(
            CompilerProviderRegistry.createDefault(),
            new ToolchainDetector(),
            new PortableCompilerConfigRepository(),
            new SafeBuildCleanupService(),
            new CompilerProcessManager(),
            new PerformanceHistoryService(tempDir.resolve("bench-hist.json")),
            tempDir.resolve("bench-local.json")
        );
        try {
            service.onWorkspaceChanged(tempDir);
            var cfg = service.configuration();
            BenchmarkRequest req = new BenchmarkRequest(
                source,
                tempDir,
                cfg.activeProviderId(),
                TargetPlatform.LINUX_X86_64,
                BenchmarkRequest.BenchmarkMode.ACCELERATED_VS_BASELINE,
                1,
                5,
                cfg,
                AccelerationConfiguration.defaultInProcess(),
                cfg.optimization(),
                List.of()
            );
            BenchmarkResult result = service.runBenchmarkAsync(req).get(20, TimeUnit.SECONDS);
            assertTrue(result.success(), result.statusMessage());
            assertTrue(result.methodologyLabel().contains("Warm Cache HIT"));
            assertEquals(5, result.primarySamplesMs().size());
            assertEquals(5, result.comparisonSamplesMs().size());
            assertNotNull(result.primaryStats());
            assertNotNull(result.comparisonStats());
            assertTrue(Double.isFinite(result.speedupRatio()));
            assertTrue(Double.isFinite(result.primaryStats().medianMs()));
        } finally {
            service.shutdown();
        }
    }

    private static List<Label> findLabelsContaining(Node root, String needle) {
        List<Label> matches = new ArrayList<>();
        walk(root, n -> {
            if (n instanceof Label l && l.getText() != null && l.getText().contains(needle)) {
                matches.add(l);
            }
        });
        return matches;
    }

    private static List<ProgressBar> findProgressBars(Node root) {
        List<ProgressBar> bars = new ArrayList<>();
        walk(root, n -> {
            if (n instanceof ProgressBar pb) {
                bars.add(pb);
            }
        });
        return bars;
    }

    private static Button findButton(Node root, String text) {
        List<Button> found = new ArrayList<>();
        walk(root, n -> {
            if (n instanceof Button b && text.equals(b.getText())) {
                found.add(b);
            }
        });
        return found.isEmpty() ? null : found.get(0);
    }

    private static void walk(Node node, java.util.function.Consumer<Node> visitor) {
        if (node == null) {
            return;
        }
        visitor.accept(node);
        if (node instanceof javafx.scene.control.ScrollPane sp && sp.getContent() != null) {
            walk(sp.getContent(), visitor);
        } else if (node instanceof Parent p) {
            for (Node child : p.getChildrenUnmodifiable()) {
                walk(child, visitor);
            }
        }
    }
}
