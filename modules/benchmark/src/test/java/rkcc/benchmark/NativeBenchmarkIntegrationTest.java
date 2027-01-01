package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NativeBenchmarkIntegrationTest {

    private static final Set<String> MAPPED_STANDALONE_CASES = Set.of(
            "TC-01", "TC-02", "TC-07", "TC-08", "TC-10", "TC-23", "TC-24", "TC-26");

    @Test
    void benchmarksBothBackendsIndependentlyAndExportsHandoverBundle(@TempDir Path tempDir) throws Exception {
        List<TestCaseDefinition> catalog = new TestCatalogLoader().loadDefault();
        List<TestCaseDefinition> subset = catalog.stream()
                .filter(t -> MAPPED_STANDALONE_CASES.contains(t.id()))
                .toList();
        EnvironmentSnapshot env = new EnvironmentDetector().detect(Path.of(".").toAbsolutePath().normalize(), "Cold");
        CapabilityStatus cap = new CapabilityProbe().probe();

        BenchmarkSuiteConfig suiteCfg = new BenchmarkSuiteConfig(
                1, 3, "Cold", true, true,
                List.of(BenchmarkConfigId.A, BenchmarkConfigId.C));

        BenchmarkRunner jcRunner = new BenchmarkRunner(
                new InProcessJavaCompilerAdapter(),
                new SourceProgramGenerator(),
                new JavaReferenceRunner(),
                new JavaCompilerNativeExecutionProvider());
        BenchmarkRunner.SuiteOutput jcOut = jcRunner.run(subset, suiteCfg, env, cap, new AtomicBoolean(false));

        BenchmarkRunner treeRunner = new BenchmarkRunner(
                new StandaloneNativeTreeCompilerAdapter(),
                new SourceProgramGenerator(),
                new JavaReferenceRunner(),
                new StandaloneNativeBuilderProvider());
        BenchmarkRunner.SuiteOutput treeOut = treeRunner.run(subset, suiteCfg, env, cap, new AtomicBoolean(false));

        assertEquals(8 * 2 * 4, jcOut.runs().size()); // 8 cases * 2 configs (A,C) * (1 warmup + 3 timed)
        assertTrue(treeOut.runs().stream().anyMatch(r ->
                "nativecode-standalone-tree".equals(r.backendId()) && "Pass".equals(r.outcome())));
        assertTrue(treeOut.runs().stream().anyMatch(r ->
                r.config() == BenchmarkConfigId.C && "Unavailable".equals(r.outcome())));

        for (BenchmarkRunRecord r : jcOut.runs()) {
            if ("Timed".equals(r.phase()) && "Pass".equals(r.outcome())) {
                assertNotNull(r.structure().assemblyBytes());
                assertTrue(r.structure().assemblyInstructionCount() > 0);
                if (!cap.nativeExecutionSupported()) {
                    assertEquals(VerificationStatus.ASSEMBLY_GENERATED, r.verificationStatus());
                    assertNull(r.timing().nativeRunMs());
                }
            }
        }

        StatisticalCalculator calc = new StatisticalCalculator();
        var stats = calc.summarizeRuns(jcOut.runs());
        assertNotNull(stats.get(0).compileTotalMs().cvPercent());
        assertNotNull(stats.get(0).throughputStmtsPerSec());

        CsvExporter csv = new CsvExporter();
        JsonExporter json = new JsonExporter();
        String testResultsCsv = csv.toTestResultsCsv(subset, jcOut.runs(), "evidence/");
        String issuesCsv = csv.toIssuesCsv(jcOut.issues());
        String dashboardJson = json.toDashboardJson(subset, jcOut, stats);

        assertTrue(testResultsCsv.contains("ASSEMBLY_GENERATED") || testResultsCsv.contains("NATIVE_REFERENCE_MATCHED"));
        assertTrue(issuesCsv.contains("Blocked"));
        if (!cap.nativeExecutionSupported()) {
            assertTrue(dashboardJson.contains("\"nativeRuntimeMs\": null"));
            assertTrue(dashboardJson.contains("\"assemblyDurationMs\": null"));
        }

        csv.writeAtomic(tempDir.resolve("test-results.csv"), testResultsCsv);
        csv.writeAtomic(tempDir.resolve("issues.csv"), issuesCsv);
        json.writeAtomic(tempDir.resolve("dashboard-metrics.json"), dashboardJson);
    }
}
