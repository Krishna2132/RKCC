package rkcc.compiler.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.ProcessExecutionResult;
import rkcc.compiler.codegen.ToolchainAvailability;

class CompilationMetricsTest {

    private static ProcessExecutionResult process(long millis) {
        return new ProcessExecutionResult(0, "", "", Duration.ofMillis(millis), false, List.of("tool"));
    }

    private static ToolchainAvailability toolchain() {
        return new ToolchainAvailability(true, "Linux", ToolchainAvailability.ToolchainMode.DIRECT_LINUX,
                Optional.of("NASM 2.16"), Optional.of("GNU ld 2.42"), "ready", List.of(), List.of(), Optional.of("gcc 13"));
    }

    private static CompilationMetrics measured() {
        return new CompilationMetrics(1_000, 2_000, 300, 4_000, 5_000, 20_000, CacheStatus.NOT_USED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED);
    }

    @Test
    void noneMeansNothingWasMeasured() {
        CompilationMetrics none = CompilationMetrics.none();
        assertEquals(CacheStatus.NOT_USED, none.cacheStatus());
        assertTrue(none.stageNanos().isEmpty());
        assertEquals(0, none.frontendNanos());
        assertFalse(none.isCacheHit());
    }

    @Test
    void stagesAreListedInPipelineOrderAndOnlyWhenMeasured() {
        assertEquals(List.of("Lexing", "Parsing", "AST formatting", "Semantic analysis", "Code generation"),
                List.copyOf(measured().stageNanos().keySet()));
        assertEquals(12_300, measured().frontendNanos());
        CompilationMetrics failedEarly = new CompilationMetrics(1_000, 2_000, CompilationMetrics.NOT_MEASURED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED, 4_000, CacheStatus.NOT_USED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED);
        assertEquals(List.of("Lexing", "Parsing"), List.copyOf(failedEarly.stageNanos().keySet()));
    }

    @Test
    void aCacheHitKeepsOnlyTheLookupTimeAndRemembersTheOriginalCost() {
        CompilationMetrics hit = measured().asCacheHit(750);
        assertTrue(hit.isCacheHit());
        assertTrue(hit.stageNanos().isEmpty(), "no stage ran");
        assertEquals(750, hit.totalNanos());
        assertEquals(750, hit.cacheLookupNanos());
        assertEquals(20_000, hit.originalTotalNanos(), "what the compile originally cost");
        assertEquals(20_000, hit.asCacheHit(10).originalTotalNanos(), "hit of a hit still reports the original compile");
    }

    @Test
    void aCacheMissKeepsTheStagesAndSeparatesLookupOverhead() {
        CompilationMetrics miss = measured().forCacheMiss(1_500, 21_500);
        assertEquals(CacheStatus.MISS, miss.cacheStatus());
        assertEquals(1_500, miss.cacheLookupNanos());
        assertEquals(21_500, miss.totalNanos());
        assertEquals(12_300, miss.frontendNanos());
    }

    @Test
    void nativeDurationsAreMergedFromAnExecutionResult() {
        AssemblyExecutionResult execution = new AssemblyExecutionResult(true, true, true,
                toolchain(),
                Optional.of(process(5)), Optional.of(process(7)), Optional.of(process(2)), Duration.ofMillis(14));
        CompilationMetrics withNative = measured().withNative(execution);
        assertEquals(5_000_000, withNative.nativeAssembleNanos());
        assertEquals(7_000_000, withNative.nativeLinkNanos());
        assertEquals(2_000_000, withNative.nativeRunNanos());
        assertTrue(withNative.stageNanos().containsKey("Native link"));
    }

    @Test
    void skippedNativeStepsStayNotMeasured() {
        AssemblyExecutionResult cachedBuild = new AssemblyExecutionResult(true, true, true,
                toolchain(),
                Optional.empty(), Optional.empty(), Optional.of(process(2)), Duration.ofMillis(3));
        CompilationMetrics m = measured().withNative(cachedBuild);
        assertEquals(CompilationMetrics.NOT_MEASURED, m.nativeAssembleNanos());
        assertEquals(CompilationMetrics.NOT_MEASURED, m.nativeLinkNanos());
        assertFalse(m.stageNanos().containsKey("Native assemble"));
        assertTrue(m.stageNanos().containsKey("Native run"));
    }

    @Test
    void jsonHasAStableShape() {
        assertEquals("{\"cache\":\"NOT_USED\",\"stagesNanos\":{\"Lexing\":1000,\"Parsing\":2000,\"AST formatting\":300,"
                        + "\"Semantic analysis\":4000,\"Code generation\":5000},\"totalNanos\":20000,"
                        + "\"cacheLookupNanos\":-1,\"originalTotalNanos\":-1}",
                measured().toJson());
    }

    @Test
    void tableIsReadable() {
        String table = measured().toTable();
        assertTrue(table.contains("Cache: NOT_USED"), table);
        assertTrue(table.contains("Lexing"), table);
        assertTrue(table.contains("Total (this call)"), table);
        assertTrue(measured().asCacheHit(750).toTable().contains("Original compile"));
    }

    @Test
    void fullPipelineStagesIncludeTacGraphsAndOptimizersInOrder() {
        CompilationMetrics full = new CompilationMetrics(
                100, 200, 50, 300, 400, 150, 160, 40, 250, 180, 500, 3_000,
                CacheStatus.MISS, 20, CompilationMetrics.NOT_MEASURED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED);
        assertEquals(
                List.of(
                        "Lexing", "Parsing", "AST formatting", "Semantic analysis",
                        "TAC generation", "CFG construction", "Dependency graph", "Call graph",
                        "TAC optimization", "Semantic AST optimization", "Code generation"),
                List.copyOf(full.stageNanos().keySet()));
        assertEquals(2_330L, full.frontendNanos());
        CompilationMetrics hit = full.asCacheHit(90);
        assertTrue(hit.stageNanos().isEmpty());
        assertEquals(3_000L, hit.originalTotalNanos());
        assertEquals(90L, hit.totalNanos());
    }

    @Test
    void rejectsANullCacheStatus() {
        assertThrows(NullPointerException.class, () -> new CompilationMetrics(0, 0, 0, 0, 0, 0, null, 0, 0, 0, 0, 0));
    }
}
