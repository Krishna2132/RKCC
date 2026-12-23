package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class SupportedCasesVerificationTest {

    private static final Set<String> CORE_AND_FAST_SCALE_IDS = Set.of(
            "TC-01", "TC-02", "TC-03", "TC-04", "TC-05", "TC-06",
            "TC-07", "TC-08", "TC-09", "TC-10", "TC-11", "TC-12",
            "TC-13", "TC-14", "TC-15", "TC-23", "TC-24", "TC-25",
            "TC-26", "TC-27", "TC-31", "TC-40"
    );

    @Test
    void executesAllSupportedCoreAndFastScaleCasesWithJavaReferenceParity() {
        List<TestCaseDefinition> selected = new TestCatalogLoader().loadDefault().stream()
                .filter(tc -> CORE_AND_FAST_SCALE_IDS.contains(tc.id()))
                .toList();
        assertEquals(22, selected.size());

        EnvironmentSnapshot env = new EnvironmentDetector().detect(Path.of(".").toAbsolutePath().normalize(), "Cold");
        CapabilityStatus cap = new CapabilityProbe().probe();
        BenchmarkSuiteConfig suiteConfig = new BenchmarkSuiteConfig(
                1, 2, "Cold", true, false,
                List.of(BenchmarkConfigId.A, BenchmarkConfigId.B, BenchmarkConfigId.C, BenchmarkConfigId.D));

        BenchmarkRunner.SuiteOutput output = new BenchmarkRunner().run(
                selected, suiteConfig, env, cap, new AtomicBoolean(false));

        // Config A + C timed runs: 22 cases * 2 configs * 2 timed = 88 Timed Pass runs
        long timedPass = output.runs().stream()
                .filter(r -> "Timed".equals(r.phase()) && "Pass".equals(r.outcome()))
                .count();
        assertEquals(88L, timedPass);

        // Zero failed runs across all 22 supported positive and negative cases
        long failed = output.runs().stream()
                .filter(r -> "Fail".equals(r.outcome()))
                .count();
        assertEquals(0L, failed);

        // Spot check Java reference parity for TC-12 (runtime trap), TC-23 (729), TC-27 (853876), TC-40 (100/100)
        assertTrue(output.runs().stream().anyMatch(r ->
                "TC-12".equals(r.testId()) && r.resultOrError().contains("Ref trap confirmed")));
        assertTrue(output.runs().stream().anyMatch(r ->
                "TC-23".equals(r.testId()) && r.resultOrError().contains("Java ref=729")));
        assertTrue(output.runs().stream().anyMatch(r ->
                "TC-27".equals(r.testId()) && r.resultOrError().contains("Java ref=853876")));
        assertTrue(output.runs().stream().anyMatch(r ->
                "TC-40".equals(r.testId()) && r.resultOrError().contains("Java ref=100/100 verified")));

        // Verify TAC/Graph blocked issue and Accel blocked issue are recorded cleanly
        assertTrue(output.issues().stream().anyMatch(i ->
                "Blocked".equals(i.status()) && "TAC / Graph".equals(i.stage())));
        assertTrue(output.issues().stream().anyMatch(i ->
                "Blocked".equals(i.status()) && "Acceleration".equals(i.stage())));
    }

    @Test
    void parsesJaneshTelemetryContractAndExportsScalabilityCsv() {
        String sampleContractPayload = """
                {
                  "success": true,
                  "metrics": {
                    "tacMs": 1.25,
                    "dependencyGraphMs": 0.40,
                    "cfgMs": 0.30,
                    "callGraphMs": 0.20
                  },
                  "tac": {
                    "instructionCountBefore": 18,
                    "instructionCountAfter": 12,
                    "tempCount": 7,
                    "formattedText": "t0 = 3 * 4"
                  },
                  "graphs": {
                    "nodeCount": 14,
                    "edgeCount": 21
                  }
                }
                """;
        JaneshIrTelemetryContract contract = JaneshIrTelemetryContract.fromCompilerJson(sampleContractPayload);
        assertTrue(contract.tacSupported());
        assertTrue(contract.graphSupported());
        assertEquals(18, contract.tacBeforeCount());
        assertEquals(12, contract.tacAfterCount());
        assertEquals(7, contract.tempCount());
        assertEquals(14, contract.graphNodeCount());
        assertEquals(21, contract.graphEdgeCount());
        assertEquals(900_000L, contract.totalGraphNanos());

        JaneshIrTelemetryContract missing = JaneshIrTelemetryContract.fromCompilerJson("{\"success\": true}");
        assertFalse(missing.tacSupported());
        assertFalse(missing.graphSupported());

        List<StatisticalCalculator.ScalabilityRow> rows = List.of(
                new StatisticalCalculator.ScalabilityRow("TC-27", BenchmarkConfigId.A, 101, 2.0, 0.0198, 1.0),
                new StatisticalCalculator.ScalabilityRow("TC-28", BenchmarkConfigId.A, 1001, 18.0, 0.0179, 9.0));
        String csv = new CsvExporter().toScalabilityCsv(rows);
        assertTrue(csv.contains("Test ID,Config,Statements,Compile Median ms,Compile ms/stmt,Relative Scale vs TC-27"));
        assertTrue(csv.contains("TC-28,A,1001,18.0000,0.0179,9.0000"));
    }

    @Test
    void tacGenerationAndValidationBenchmarkBlockedUntilJaneshReady() {
        CapabilityStatus cap = new CapabilityProbe().probe();
        Assumptions.assumeTrue(cap.tacSupported(),
                "BLOCKED: TAC generation and validation benchmark awaits Janesh TAC/IR module.");
    }

    @Test
    void tacOptimizationBeforeAfterComparisonBlockedUntilJaneshReady() {
        CapabilityStatus cap = new CapabilityProbe().probe();
        Assumptions.assumeTrue(cap.tacSupported(),
                "BLOCKED: TAC instruction before/after reduction benchmark awaits Janesh TAC optimizer.");
    }

    @Test
    void dependencyCfgCallGraphMetricsBlockedUntilJaneshReady() {
        CapabilityStatus cap = new CapabilityProbe().probe();
        Assumptions.assumeTrue(cap.graphSupported(),
                "BLOCKED: Dependency graph, CFG, and call graph metrics await Janesh graph modules.");
    }
}
