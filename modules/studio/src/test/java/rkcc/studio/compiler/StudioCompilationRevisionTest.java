package rkcc.studio.compiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.studio.compiler.acceleration.AccelerationReport;
import rkcc.studio.compiler.artifacts.ArtifactType;
import rkcc.studio.compiler.artifacts.CompilerArtifact;
import rkcc.studio.compiler.benchmark.CompilationMetrics;
import rkcc.studio.compiler.benchmark.PerformanceHistoryService;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.CompilerCapabilities;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.configuration.PortableCompilerConfigRepository;
import rkcc.studio.compiler.configuration.SafeBuildCleanupService;
import rkcc.studio.compiler.execution.CompilationRequest;
import rkcc.studio.compiler.execution.CompilationResult;
import rkcc.studio.compiler.execution.CompilerProcessManager;
import rkcc.studio.compiler.execution.CompilerService;
import rkcc.studio.compiler.execution.ExecutionRequest;
import rkcc.studio.compiler.execution.ExecutionResult;
import rkcc.studio.compiler.optimization.OptimizationReport;
import rkcc.studio.compiler.provider.CompilerProvider;
import rkcc.studio.compiler.provider.CompilerProviderRegistry;
import rkcc.studio.compiler.toolchain.ToolchainDetector;
import rkcc.studio.compiler.toolchain.ToolchainReport;
import rkcc.studio.editor.DocumentModel;
import rkcc.studio.editor.LineEnding;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudioCompilationRevisionTest {

    @Test
    void documentModelIncrementsRevisionOnlyWhenContentOrPathChanges(@TempDir Path tempDir) {
        Path file = tempDir.resolve("Main.java");
        DocumentModel doc = new DocumentModel(file, "Main.java", "class Main { int x = 1; }", LineEnding.LF);
        long initial = doc.revision();

        doc.markSaved(file, "class Main { int x = 1; }");
        assertEquals(initial, doc.revision(), "Saving identical text should not advance revision");

        doc.updateText("class Main { int x = 2; }");
        long edited = doc.revision();
        assertTrue(edited > initial);
        assertNotEquals(
            DocumentModel.sha256Hex("class Main { int x = 1; }"),
            doc.contentSha256()
        );

        doc.reloadFromDisk("class Main { int x = 3; }", LineEnding.LF);
        assertTrue(doc.revision() > edited);
    }

    @Test
    void staleCompilationAfterRapidEditDoesNotPublishOrExecute(@TempDir Path tempDir) throws Exception {
        Path source = tempDir.resolve("Calc.java");
        Files.writeString(source, "int x = 1;");
        UUID docId = UUID.randomUUID();

        CountDownLatch compileStarted = new CountDownLatch(1);
        CountDownLatch releaseCompile = new CountDownLatch(1);
        AtomicInteger executeCount = new AtomicInteger(0);

        CompilerProvider slowProvider = new CompilerProvider() {
            @Override
            public String id() {
                return "rkcc-java";
            }

            @Override
            public String displayName() {
                return "Stub Slow Compiler";
            }

            @Override
            public String description() {
                return "Stub provider for concurrency testing";
            }

            @Override
            public CompilerCapabilities detectCapabilities(Path workspaceRoot, CompilerConfiguration config, ToolchainReport toolchain) {
                return new CompilerCapabilities(
                    1, "rkcc-java", "Stub Slow Compiler", "1.0", true, "",
                    true, false, false, false, false, true, true, true, true, true, false,
                    Set.of(TargetPlatform.LINUX_X86_64), List.of("int"), null, null, List.of()
                );
            }

            @Override
            public CompilationResult compile(CompilationRequest req, ToolchainReport toolchain, CompilerCapabilities caps, CompilerProcessManager pm) {
                if (req.documentRevision() == 1L) {
                    compileStarted.countDown();
                    try {
                        assertTrue(releaseCompile.await(5, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                Path bin = req.buildDirectory().resolve("Calc");
                return new CompilationResult(
                    req.buildId(), id(), displayName(), "1.0", req.targetPlatform(),
                    req.sourceFile(), req.buildDirectory(), true, false, 0, CompilationStage.UNKNOWN,
                    Instant.now(), Instant.now(), List.of("stub"), "", "", List.of(),
                    List.of(new CompilerArtifact(bin, ArtifactType.NATIVE_EXECUTABLE, 42, Instant.now(), req.buildId(), true, false, "stub elf")),
                    "; rev " + req.documentRevision(), null, List.of(), null, List.of(),
                    CompilationMetrics.editorOnly(5.0, 42),
                    AccelerationReport.unavailable(""),
                    OptimizationReport.unavailable(""),
                    "Compiled rev " + req.documentRevision()
                );
            }

            @Override
            public ExecutionResult execute(ExecutionRequest req, CompilerConfiguration cfg, ToolchainReport tc, CompilerProcessManager pm) {
                executeCount.incrementAndGet();
                return new ExecutionResult(
                    req.buildId(), true, false, 0, Instant.now(), Instant.now(), List.of("stub"),
                    "ok", "", null, "Executed"
                );
            }
        };

        CompilerProviderRegistry registry = new CompilerProviderRegistry();
        registry.register(slowProvider);
        CompilerService service = new CompilerService(
            registry,
            new ToolchainDetector(),
            new PortableCompilerConfigRepository(),
            new SafeBuildCleanupService(),
            new CompilerProcessManager(),
            new PerformanceHistoryService(tempDir.resolve("history.json")),
            tempDir.resolve("local.json")
        );
        List<CompilationResult> emitted = new CopyOnWriteArrayList<>();
        service.addCompilationListener(emitted::add);

        service.updateActiveDocumentContext(docId, 1L, source);
        var execFuture = service.compileAndRunAsync(source, docId, 1L, "int x = 1;", List.of(), "");
        assertTrue(compileStarted.await(5, TimeUnit.SECONDS));

        // Simulate user editing the document (revision bumps to 2) while rev 1 compilation is in flight
        service.updateActiveDocumentContext(docId, 2L, source);
        releaseCompile.countDown();

        ExecutionResult execRes = execFuture.get(5, TimeUnit.SECONDS);
        assertFalse(execRes.success(), "Stale rev 1 compilation must never trigger execution");
        assertEquals(0, executeCount.get(), "Execution count must stay 0 for superseded compilation");
        assertTrue(emitted.isEmpty(), "Stale compilation result must not be emitted to UI listeners");
        assertTrue(service.latestCompilation().isEmpty() || service.latestCompilation().get().stale());

        // Compiling at rev 2 succeeds and executes normally
        CompilationResult fresh = service.compileBlocking(source, docId, 2L, "int x = 2;", null, null);
        assertFalse(fresh.stale());
        assertTrue(fresh.findRunnableArtifact().isPresent());
        assertEquals(1, emitted.size());
        service.shutdown();
    }

    @Test
    void tabSwitchInvalidatesPriorLatestCompilationContext(@TempDir Path tempDir) {
        Path docAPath = tempDir.resolve("A.java");
        Path docBPath = tempDir.resolve("B.java");
        UUID docA = UUID.randomUUID();
        UUID docB = UUID.randomUUID();

        CompilationResult resA = new CompilationResult(
            "b1", "rkcc-java", "RKCC", "1.0", TargetPlatform.LINUX_X86_64,
            docAPath, tempDir, true, false, 0, CompilationStage.UNKNOWN,
            Instant.now(), Instant.now(), List.of(), "", "", List.of(),
            List.of(new CompilerArtifact(tempDir.resolve("A"), ArtifactType.NATIVE_EXECUTABLE, 10, Instant.now(), "b1", true, false, "elf")),
            "; a", null, List.of(), null, List.of(),
            CompilationMetrics.editorOnly(1.0, 10),
            AccelerationReport.unavailable(""), OptimizationReport.unavailable(""), "ok"
        ).withBinding(docA, 1L, "hashA", 1L);

        assertTrue(resA.matchesDocumentContext(docA, 1L, docAPath));
        assertFalse(resA.matchesDocumentContext(docB, 1L, docBPath));
        assertFalse(resA.matchesDocumentContext(docA, 2L, docAPath));
        assertTrue(resA.markStale().findRunnableArtifact().isEmpty());
    }
}
