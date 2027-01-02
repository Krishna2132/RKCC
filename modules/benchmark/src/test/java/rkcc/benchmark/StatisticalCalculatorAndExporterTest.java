package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StatisticalCalculatorAndExporterTest {

    @Test
    void computesExcelInclusiveP95AndHonestNegativeRegressionUsingSyntheticFixtures() {
        // Synthetic unit test values (non-empirical) validating math & Excel PERCENTILE alignment
        List<Double> syntheticSamples = List.of(10.0, 20.0, 30.0, 40.0, 50.0);
        StatisticalCalculator.StageStats stats = StatisticalCalculator.compute(syntheticSamples);

        assertEquals(5, stats.sampleCount());
        assertEquals(10.0, stats.min(), 1e-6);
        assertEquals(50.0, stats.max(), 1e-6);
        assertEquals(30.0, stats.mean(), 1e-6);
        assertEquals(30.0, stats.median(), 1e-6);
        // k = 0.95 * (5 - 1) = 3.8 => 40 + 0.8 * (50 - 40) = 48.0
        assertEquals(48.0, stats.p95(), 1e-6);

        var rowA = new StatisticalCalculator.RunStatisticsRow(
                "SYNTH-01", BenchmarkConfigId.A, 5, "Cold", "synth-env", 10,
                stats, StatisticalCalculator.compute(List.of()), StatisticalCalculator.compute(List.of()),
                StatisticalCalculator.compute(List.of(10.0)), 1.0, null, null);
        var rowC = new StatisticalCalculator.RunStatisticsRow(
                "SYNTH-01", BenchmarkConfigId.C, 5, "Cold", "synth-env", 10,
                stats, StatisticalCalculator.compute(List.of()), StatisticalCalculator.compute(List.of()),
                StatisticalCalculator.compute(List.of(15.0)), 1.5, null, null);

        List<ComparisonSummary> comparisons = new StatisticalCalculator().computeComparisons(List.of(rowA, rowC));
        ComparisonSummary aVsC = comparisons.stream()
                .filter(c -> "A vs C".equals(c.pairLabel()))
                .findFirst()
                .orElseThrow();
        assertEquals(10.0 / 15.0, aVsC.compileSpeedupRatio(), 1e-6);
        assertEquals(-50.0, aVsC.compilePercentReduction(), 1e-6);

        ComparisonSummary aVsB = comparisons.stream()
                .filter(c -> "A vs B".equals(c.pairLabel()))
                .findFirst()
                .orElseThrow();
        assertNull(aVsB.compileSpeedupRatio());
        assertEquals("Pending / Unavailable config", aVsB.status());
    }

    @Test
    void writesBlankCsvCellsAndJsonNullsForUnavailableStages() {
        var run = new BenchmarkRunRecord(
                "SYNTH-01", BenchmarkConfigId.A, 1, "Timed", "Cold", "abc1234", "synth-env",
                new TimingMetrics(500_000L, 600_000L, 700_000L, null, null, null, 800_000L, 2_600_000L, null, null, null),
                new StructuralMetrics(1, 8, 12, null, null, null, null, null, null),
                "ok", "synth", "Pass");

        String csv = new CsvExporter().toRunsCsv(List.of(run));
        String[] lines = csv.split("\\R");
        assertEquals(2, lines.length);
        // Lexer=0.5000, Parser=0.6000, Semantic=0.7000, TAC="", Graph="", Opt="", Codegen=0.8000
        assertTrue(lines[1].contains("0.5000,0.6000,0.7000,,,,0.8000,2.6000,,,,12,,,,,,"),
                "Unexpected CSV row formatting: " + lines[1]);

        var env = new EnvironmentSnapshot(
                "synth-env", "2026-12-23T00:00:00Z", "Windows", "11", "amd64", "CPU", 8, 1024L,
                "21", "VM", "mixed", "3.9", null, null, null, "NoWSL", false, "branch", "abc", "Cold");
        var cap = new CapabilityStatus(
                true, true, true, false, false, true, false, true, false, "No WSL",
                Map.of(BenchmarkConfigId.A, true, BenchmarkConfigId.B, false, BenchmarkConfigId.C, true, BenchmarkConfigId.D, false),
                Map.of(BenchmarkConfigId.A, "ok", BenchmarkConfigId.B, "no", BenchmarkConfigId.C, "ok", BenchmarkConfigId.D, "no"));
        String json = new JsonExporter().toJson(
                new BenchmarkRunner.SuiteOutput(env, cap, List.of(run), List.of(), false),
                List.of(), List.of());
        assertTrue(json.contains("\"tacMs\": null"));
        assertTrue(json.contains("\"graphMs\": null"));
    }
}
