package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.NativeTestPreconditions;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.ir.OptimizationLevel;
import rkcc.compiler.metrics.CompilationMetrics;

class IrAndMetricsPipelineTest {
    private final CompilerPipeline pipeline = new CompilerPipeline();
    private final CompilerCli cli = new CompilerCli(pipeline);
    private final CompilerStageJsonExporter jsonExporter = new CompilerStageJsonExporter();
    private final ToolchainAvailability toolchain = new NativeToolchainDetector().detect();

    @Test
    void populatesTacGraphsAndBenchmarkMetricsWithNullForUnsupportedOrDisabledStages() {
        String source = """
                int a = 10;
                int b = 20;
                int c = 5;
                int result = (a + b) * c;
                """;
        CompilationResult o0 = pipeline.compile(CompilationRequest.of("bench.java", source, OptimizationLevel.NONE));
        assertTrue(o0.success());
        assertTrue(o0.tacProgram().isPresent());
        assertTrue(o0.optimizedTacProgram().isEmpty());
        assertTrue(o0.dependencyGraph().isPresent());
        assertTrue(o0.controlFlowGraph().isPresent());
        assertTrue(o0.callGraph().isPresent());
        assertFalse(o0.callGraph().get().supported());

        CompilerMetrics m0 = o0.metrics().orElseThrow();
        assertNotNull(m0.astGenerationTimeNanos());
        assertNotNull(m0.semanticAnalysisTimeNanos());
        assertNotNull(m0.tacGenerationTimeNanos());
        assertNotNull(m0.dependencyGraphTimeNanos());
        assertNotNull(m0.cfgGenerationTimeNanos());
        assertNotNull(m0.assemblyGenerationTimeNanos());
        assertNull(m0.callGraphTimeNanos());
        assertNull(m0.optimizationTimeNanos());
        assertNull(m0.tacInstructionCountAfterOpt());
        assertNull(m0.callGraphNodeCount());
        assertNull(m0.callGraphEdgeCount());

        CompilationResult o1 = pipeline.compile(CompilationRequest.of("bench.java", source, OptimizationLevel.STANDARD));
        assertTrue(o1.success());
        assertTrue(o1.optimizedTacProgram().isPresent());
        CompilerMetrics m1 = o1.metrics().orElseThrow();
        assertNotNull(m1.optimizationTimeNanos());
        assertNotNull(m1.tacInstructionCountAfterOpt());
        assertTrue(m1.tacInstructionCountAfterOpt() < m1.tacInstructionCountBeforeOpt());
    }

    @Test
    void cliSupportsTacGraphsMetricsAndJsonExportBackwardCompatibility(@TempDir Path tempDir) throws Exception {
        Path src = tempDir.resolve("IrCli.java");
        Files.writeString(src, "int a = 6;\nint b = a * 7;\n", StandardCharsets.UTF_8);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exit = cli.run(
                new String[] {"--input", src.toString(), "--tac", "--graphs", "--metrics", "-O1", "--tac-codegen"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(CompilerCli.EXIT_SUCCESS, exit, err.toString(StandardCharsets.UTF_8));

        String stdout = out.toString(StandardCharsets.UTF_8);
        assertTrue(stdout.contains("=== TYPED TAC (UNOPTIMIZED) ==="));
        assertTrue(stdout.contains("=== TYPED TAC (OPTIMIZED -O1) ==="));
        assertTrue(stdout.contains("=== DEPENDENCY GRAPH"));
        assertTrue(stdout.contains("=== CONTROL FLOW GRAPH"));
        assertTrue(stdout.contains("=== CALL GRAPH (supported=false) ==="));
        assertTrue(stdout.contains("=== BENCHMARK METRICS ==="));

        CompilationResult res = pipeline.compile(
                new CompilationRequest("IrCli.java", "int a = 6;\nint b = a * 7;\n",
                        true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true));
        String json = jsonExporter.toJson(res);
        assertTrue(json.contains("\"tac\": {"));
        assertTrue(json.contains("\"optimizedTac\": {"));
        assertTrue(json.contains("\"dependencyGraph\": {"));
        assertTrue(json.contains("\"controlFlowGraph\": {"));
        assertTrue(json.contains("\"callGraph\": {"));
        assertTrue(json.contains("\"metrics\": {"));
        assertTrue(json.contains("\"capabilities\": {"));
        assertTrue(json.contains("\"callGraphTimeNanos\": null"));
    }

    @Test
    void tacBackendProducesIdenticalNativeExecutionToLegacyAstBackendWhenToolchainPresent() {
        NativeTestPreconditions.requireOrAssume(toolchain);

        String source = """
                byte b = 12;
                char ch = 'A';
                int x = b + ch;
                long l = (x * 4) + 100000L;
                double d = (1.5 + 2.5) * 3.0;
                """;
        CompilationRequest legacyO0Req = CompilationRequest.of("leg.java", source, OptimizationLevel.NONE);
        CompilationRequest legacyO1Req = CompilationRequest.of("leg1.java", source, OptimizationLevel.STANDARD);
        CompilationRequest tacO0Req = new CompilationRequest(
                "tac0.java", source, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, true);
        CompilationRequest tacO1Req = new CompilationRequest(
                "tac1.java", source, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true);

        assertFalse(legacyO0Req.useTacBackend());
        assertFalse(legacyO1Req.useTacBackend());
        assertTrue(tacO0Req.useTacBackend(), "RKCC-BUG-001: TAC_O0 must select TAC backend");
        assertTrue(tacO1Req.useTacBackend(), "RKCC-BUG-001: TAC_O1 must select TAC backend");

        CompilationResult legacyO0 = pipeline.compile(legacyO0Req);
        CompilationResult legacyO1 = pipeline.compile(legacyO1Req);
        CompilationResult tacO0 = pipeline.compile(tacO0Req);
        CompilationResult tacO1 = pipeline.compile(tacO1Req);

        assertTrue(legacyO0.success());
        assertTrue(legacyO1.success());
        assertTrue(tacO0.success());
        assertTrue(tacO1.success());

        // TAC backend runs must NOT invoke Default-backend SemanticAstOptimizer, whereas DEFAULT_O1 must
        assertEquals(CompilationMetrics.NOT_MEASURED, tacO0.accelerationMetrics().orElseThrow().semanticOptNanos());
        assertEquals(CompilationMetrics.NOT_MEASURED, tacO1.accelerationMetrics().orElseThrow().semanticOptNanos(),
                "TAC_O1 must bypass SemanticAstOptimizer and lower optimizedTacProgram");
        assertTrue(tacO1.optimizedTacProgram().isPresent());
        assertTrue(tacO1.accelerationMetrics().orElseThrow().tacOptNanos() >= 0);
        assertTrue(legacyO1.accelerationMetrics().orElseThrow().semanticOptNanos() >= 0,
                "DEFAULT_O1 must record SemanticAstOptimizer duration");

        NativeExecutionService exec = new NativeExecutionService();
        AssemblyExecutionResult rLeg0 = exec.execute(new AssemblyExecutionRequest("leg0", legacyO0.assembly().orElseThrow()));
        AssemblyExecutionResult rLeg1 = exec.execute(new AssemblyExecutionRequest("leg1", legacyO1.assembly().orElseThrow()));
        AssemblyExecutionResult rTac0 = exec.execute(new AssemblyExecutionRequest("tac0", tacO0.assembly().orElseThrow()));
        AssemblyExecutionResult rTac1 = exec.execute(new AssemblyExecutionRequest("tac1", tacO1.assembly().orElseThrow()));

        assertEquals(0, rLeg0.exitCode(), rLeg0.stderr());
        assertEquals(rLeg0.stdout(), rLeg1.stdout());
        assertEquals(rLeg0.stdout(), rTac0.stdout());
        assertEquals(rLeg0.stdout(), rTac1.stdout());
    }
}
