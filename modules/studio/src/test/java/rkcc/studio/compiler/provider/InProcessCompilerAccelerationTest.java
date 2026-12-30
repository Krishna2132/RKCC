package rkcc.studio.compiler.provider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.studio.compiler.acceleration.AccelerationConfiguration;
import rkcc.studio.compiler.artifacts.ExportedIrArtifact;
import rkcc.studio.compiler.benchmark.CompilerStageMetricsSnapshot;
import rkcc.studio.compiler.benchmark.PerformanceHistoryService;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.CompilerCapabilities;
import rkcc.studio.compiler.capabilities.OptimizationLevel;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.configuration.PortableCompilerConfigRepository;
import rkcc.studio.compiler.configuration.SafeBuildCleanupService;
import rkcc.studio.compiler.execution.CompilationResult;
import rkcc.studio.compiler.execution.CompilerProcessManager;
import rkcc.studio.compiler.execution.CompilerService;
import rkcc.studio.compiler.optimization.OptimizationConfiguration;
import rkcc.studio.compiler.toolchain.ToolchainDetector;
import rkcc.studio.compiler.toolchain.ToolchainReport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class InProcessCompilerAccelerationTest {

    @Test
    void inProcessPipelineCachesHitsIsolatesFourConfigurationsAndSupportsBypassAndClear(@TempDir Path tempDir) throws Exception {
        Path source = tempDir.resolve("Sample.java");
        Files.writeString(source, """
            int a = 12;
            int b = a * 3 + 4;
            int dead = 999;
            int c = b - 2;
            """);

        CompilerService service = new CompilerService(
            CompilerProviderRegistry.createDefault(),
            new ToolchainDetector(),
            new PortableCompilerConfigRepository(),
            new SafeBuildCleanupService(),
            new CompilerProcessManager(),
            new PerformanceHistoryService(tempDir.resolve("perf-history.json")),
            tempDir.resolve("local-dev.json")
        );
        try {
            service.onWorkspaceChanged(tempDir);
            assertTrue(service.isInProcessRkccActive(), "Default workspace without external overrides uses in-process RKCC compiler");
            assertFalse(service.configuration().acceleration().nativeBuildCacheEnabled(),
                "Native build cache must stay disabled by default");

            CompilerCapabilities caps = service.activeCapabilities();
            assertTrue(caps.available());
            assertTrue(caps.irExport());
            assertTrue(caps.stageProfiling());
            assertTrue(caps.acceleration().supported());
            assertTrue(caps.acceleration().caching());
            assertTrue(caps.optimization().supported());

            // 1. Default -O0 -> Cache MISS
            CompilationResult miss1 = service.compileBlocking(source, null, null);
            assertTrue(miss1.success(), miss1.summaryMessage() + " | diags=" + miss1.diagnostics() + " | err=" + miss1.standardError());
            assertNotNull(miss1.astRoot());
            assertFalse(miss1.tokens().isEmpty());
            assertNotNull(miss1.assemblyText());
            List<String> irIds = miss1.irArtifacts().stream().map(ExportedIrArtifact::formatId).toList();
            assertTrue(irIds.contains("tac"), "In-process compile should export typed TAC");
            assertTrue(irIds.contains("cfg"), "In-process compile should export CFG");
            assertTrue(irIds.contains("dependency-graph"), "In-process compile should export Dependency Graph");

            CompilerStageMetricsSnapshot s1 = miss1.metrics().stageSnapshot();
            assertNotNull(s1);
            assertEquals(CacheStatus.MISS, s1.cacheStatus());
            assertFalse(miss1.metrics().compilerStageTimingsMs().isEmpty(), "Cache MISS must include compiler stage timings");
            assertEquals(0L, s1.cacheStats().hits());
            assertEquals(1L, s1.cacheStats().misses());
            assertEquals(1, s1.cacheStats().size());

            // 2. Identical compile -> Cache HIT (stages NOT re-executed; historical originalTotalNanos preserved)
            CompilationResult hit1 = service.compileBlocking(source, null, null);
            assertTrue(hit1.success());
            CompilerStageMetricsSnapshot sHit = hit1.metrics().stageSnapshot();
            assertNotNull(sHit);
            assertEquals(CacheStatus.HIT, sHit.cacheStatus());
            assertTrue(hit1.metrics().compilerStageTimingsMs().keySet().stream().noneMatch(
                    stage -> stage != CompilationStage.ASSEMBLER && stage != CompilationStage.LINKER),
                "Cache HIT must NOT report compiler pipeline stages as having re-executed");
            assertTrue(sHit.stageNanos().keySet().stream().noneMatch(
                    name -> !name.startsWith("Native ")),
                "Cache HIT snapshot must only allow post-cache Native steps, never compiler stages");
            assertTrue(sHit.originalTotalNanos() >= 0L, "Cache HIT must preserve historical original compile duration");
            assertTrue(sHit.cacheLookupNanos() >= 0L);
            assertEquals(1L, sHit.cacheStats().hits());
            assertEquals(1L, sHit.cacheStats().misses());
            assertEquals(hit1.assemblyText(), miss1.assemblyText());

            // 3. Recompile without cache -> CacheStatus.NOT_USED, stats unchanged
            CompilationResult bypassRes = service.recompileWithoutCacheAsync(source, null, 0L, null).get(10, TimeUnit.SECONDS);
            assertTrue(bypassRes.success());
            CompilerStageMetricsSnapshot sBypass = bypassRes.metrics().stageSnapshot();
            assertEquals(CacheStatus.NOT_USED, sBypass.cacheStatus());
            assertFalse(bypassRes.metrics().compilerStageTimingsMs().isEmpty());
            assertEquals(1L, service.compilationCacheStats().orElseThrow().hits());
            assertEquals(1L, service.compilationCacheStats().orElseThrow().misses());

            // 4. Switch across Default O1, TAC O0, TAC O1 -> distinct misses, clean isolation
            OptimizationConfiguration defaultO1 = OptimizationConfiguration.disabled().withLevel(OptimizationLevel.STANDARD);
            OptimizationConfiguration tacO0 = OptimizationConfiguration.disabled().withUseTacBackend(true);
            OptimizationConfiguration tacO1 = tacO0.withLevel(OptimizationLevel.STANDARD);

            CompilationResult rDefO1 = service.compileBlocking(source, null, defaultO1);
            CompilationResult rTacO0 = service.compileBlocking(source, null, tacO0);
            CompilationResult rTacO1 = service.compileBlocking(source, null, tacO1);

            assertTrue(rDefO1.success() && rTacO0.success() && rTacO1.success());
            assertEquals(CacheStatus.MISS, rDefO1.metrics().stageSnapshot().cacheStatus());
            assertEquals(CacheStatus.MISS, rTacO0.metrics().stageSnapshot().cacheStatus());
            assertEquals(CacheStatus.MISS, rTacO1.metrics().stageSnapshot().cacheStatus());
            assertEquals(4, service.compilationCacheStats().orElseThrow().size(),
                "All 4 backend/optimization configurations must occupy distinct cache keys");
            assertNotEquals(miss1.assemblyText(), rTacO1.assemblyText());

            // 5. Clear cache -> entries drop to 0 and next compile misses cleanly
            service.clearCompilationCache();
            assertEquals(0, service.compilationCacheStats().orElseThrow().size());
            CompilationResult postClear = service.compileBlocking(source, null, null);
            assertEquals(CacheStatus.MISS, postClear.metrics().stageSnapshot().cacheStatus());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void externalCliConfigurationDoesNotAdvertiseInProcessCache(@TempDir Path tempDir) throws Exception {
        Path fakeExe = tempDir.resolve("custom-rkcc.cmd");
        Files.writeString(fakeExe, "@echo off\nexit /b 0\n");

        CompilerConfiguration extCfg = new CompilerConfiguration(
            "rkcc-java", TargetPlatform.LINUX_X86_64, ".rkcc-build", List.of(), List.of(),
            "", "rkcc.compiler.integration.CompilerCli", fakeExe.toString(), "",
            "", "", "", "", "",
            AccelerationConfiguration.defaultInProcess(), OptimizationConfiguration.disabled()
        );
        assertTrue(InProcessRkccCompilerBridge.shouldUseExternalCli(extCfg));

        CompilerService service = new CompilerService(
            CompilerProviderRegistry.createDefault(),
            new ToolchainDetector(),
            new PortableCompilerConfigRepository(),
            new SafeBuildCleanupService(),
            new CompilerProcessManager(),
            new PerformanceHistoryService(tempDir.resolve("ext-history.json")),
            tempDir.resolve("ext-local.json")
        );
        try {
            service.onWorkspaceChanged(tempDir);
            service.updateConfiguration(extCfg, false, false);
            assertFalse(service.isInProcessRkccActive());
            assertTrue(service.compilationCacheStats().isEmpty(),
                "External CLI mode must not expose in-process CompilationCache stats");

            ToolchainReport report = service.latestToolchain();
            assertNotNull(report);
            CompilerCapabilities caps = service.activeCapabilities();
            assertFalse(caps.acceleration().supported(),
                "External CLI without --capabilities schema must not advertise in-process cache controls");
        } finally {
            service.shutdown();
        }
    }
}
