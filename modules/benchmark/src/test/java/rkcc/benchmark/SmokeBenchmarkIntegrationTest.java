package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SmokeBenchmarkIntegrationTest {

    @Test
    void executesRealTc01ArithmeticUnderAvailableConfigsAndVerifiesJavaReference(@TempDir Path tempDir) throws Exception {
        TestCaseDefinition tc01 = new TestCatalogLoader().loadDefault().stream()
                .filter(t -> "TC-01".equals(t.id()))
                .findFirst()
                .orElseThrow();
        EnvironmentSnapshot env = new EnvironmentDetector().detect(Path.of(".").toAbsolutePath().normalize(), "Cold");
        CapabilityStatus cap = new CapabilityProbe().probe();

        BenchmarkRunner.SuiteOutput output = new BenchmarkRunner().run(
                List.of(tc01),
                BenchmarkSuiteConfig.smoke(),
                env,
                cap,
                new AtomicBoolean(false));

        long passCount = output.runs().stream()
                .filter(r -> "Timed".equals(r.phase()) && "Pass".equals(r.outcome()))
                .count();
        assertEquals(10L, passCount); // 5 timed runs for A + 5 timed runs for C

        assertTrue(output.runs().stream().anyMatch(r ->
                r.config() == BenchmarkConfigId.A && r.resultOrError().contains("Java ref=20")));
        assertTrue(output.runs().stream().anyMatch(r ->
                r.config() == BenchmarkConfigId.B && "Unavailable".equals(r.outcome())));
        assertTrue(output.runs().stream().anyMatch(r ->
                r.config() == BenchmarkConfigId.D && "Unavailable".equals(r.outcome())));

        StatisticalCalculator calc = new StatisticalCalculator();
        var stats = calc.summarizeRuns(output.runs());
        assertEquals(2, stats.size());
        assertNotNull(stats.get(0).compileTotalMs().median());

        var comparisons = calc.computeComparisons(stats);
        assertEquals(4, comparisons.size());

        Path runsCsv = tempDir.resolve("runs.csv");
        new CsvExporter().writeAtomic(runsCsv, new CsvExporter().toRunsCsv(output.runs()));
        assertTrue(runsCsv.toFile().exists());
    }
}
