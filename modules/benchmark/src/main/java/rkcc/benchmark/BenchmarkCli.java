package rkcc.benchmark;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Command-line entry point for RKCC compiler capability probing, smoke verification, and
 * workbook-aligned CSV/JSON benchmark exports (supporting both in-process and external compiler CLIs).
 */
public final class BenchmarkCli {

    public static void main(String[] args) throws IOException {
        int code = new BenchmarkCli().run(args, System.out, System.err);
        System.exit(code);
    }

    public int run(String[] args, PrintStream out, PrintStream err) throws IOException {
        boolean help = false;
        boolean audit = false;
        boolean smoke = false;
        String selectIds = null;
        int warmups = 5;
        int runs = 20;
        Path exportDir = null;
        Path repoRoot = Path.of(".").toAbsolutePath().normalize();
        String externalCli = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--help", "-h" -> help = true;
                case "--audit" -> audit = true;
                case "--smoke" -> smoke = true;
                case "--run" -> selectIds = requireVal(args, ++i, "--run");
                case "--warmups" -> warmups = Integer.parseInt(requireVal(args, ++i, "--warmups"));
                case "--runs" -> runs = Integer.parseInt(requireVal(args, ++i, "--runs"));
                case "--export-dir" -> exportDir = Path.of(requireVal(args, ++i, "--export-dir"));
                case "--repo" -> repoRoot = Path.of(requireVal(args, ++i, "--repo"));
                case "--external-cli" -> externalCli = requireVal(args, ++i, "--external-cli");
                default -> {
                    err.println("Unknown option: " + args[i]);
                    return 2;
                }
            }
        }

        if (help || (!audit && !smoke && selectIds == null)) {
            out.println("Usage: rkcc-benchmark [--audit] [--smoke] [--run TC-01,TC-02|SUPPORTED|ALL]");
            out.println("       [--warmups N] [--runs N] [--export-dir <dir>] [--repo <path>] [--external-cli <cmd>]");
            return 0;
        }

        EnvironmentSnapshot env = new EnvironmentDetector().detect(repoRoot, "Cold");
        CapabilityStatus cap = new CapabilityProbe().probe();

        if (audit) {
            out.println("Environment: " + env.environmentId() + " | CPU=" + env.cpuModel()
                    + " (" + env.logicalProcessors() + " cores) | Branch=" + env.gitBranch()
                    + " @ " + env.gitCommit());
            out.println("Capabilities: lexer=" + cap.lexerSupported()
                    + " parser=" + cap.parserSupported()
                    + " semantic=" + cap.semanticSupported()
                    + " tac=" + cap.tacSupported()
                    + " graph=" + cap.graphSupported()
                    + " optO1=" + cap.optimizationO1Supported()
                    + " accel=" + cap.accelerationSupported()
                    + " nativeExec=" + cap.nativeExecutionSupported());
            if (!cap.nativeExecutionSupported()) {
                out.println("Native Blocker: " + cap.unavailableNativeReason());
            }
            if (!smoke && selectIds == null) {
                return 0;
            }
        }

        List<TestCaseDefinition> catalog = new TestCatalogLoader().loadDefault();
        List<TestCaseDefinition> selected;
        BenchmarkSuiteConfig suiteConfig;

        if (smoke) {
            selected = catalog.stream().filter(t -> "TC-01".equals(t.id())).toList();
            suiteConfig = BenchmarkSuiteConfig.smoke();
        } else if ("SUPPORTED".equalsIgnoreCase(selectIds)) {
            selected = catalog.stream().filter(cap::supportsCase).toList();
            suiteConfig = new BenchmarkSuiteConfig(warmups, runs, "Cold", true, false,
                    List.of(BenchmarkConfigId.A, BenchmarkConfigId.B, BenchmarkConfigId.C, BenchmarkConfigId.D));
        } else if ("ALL".equalsIgnoreCase(selectIds)) {
            selected = catalog;
            suiteConfig = new BenchmarkSuiteConfig(warmups, runs, "Cold", true, false,
                    List.of(BenchmarkConfigId.A, BenchmarkConfigId.B, BenchmarkConfigId.C, BenchmarkConfigId.D));
        } else {
            Set<String> wanted = Arrays.stream(selectIds.split(","))
                    .map(String::trim)
                    .collect(Collectors.toSet());
            selected = catalog.stream().filter(t -> wanted.contains(t.id())).toList();
            suiteConfig = new BenchmarkSuiteConfig(warmups, runs, "Cold", true, false,
                    List.of(BenchmarkConfigId.A, BenchmarkConfigId.B, BenchmarkConfigId.C, BenchmarkConfigId.D));
        }

        CompilerAdapter adapter = (externalCli != null && !externalCli.isBlank())
                ? new SubprocessCliCompilerAdapter(Arrays.asList(externalCli.trim().split("\\s+")), 60L)
                : new InProcessJavaCompilerAdapter();
        BenchmarkRunner runner = new BenchmarkRunner(
                adapter, new SourceProgramGenerator(), new JavaReferenceRunner(), new NativeExecutorAdapter());
        BenchmarkRunner.SuiteOutput result = runner.run(
                selected, suiteConfig, env, cap, new AtomicBoolean(false));

        StatisticalCalculator calc = new StatisticalCalculator();
        List<StatisticalCalculator.RunStatisticsRow> stats = calc.summarizeRuns(result.runs());
        List<ComparisonSummary> comparisons = calc.computeComparisons(stats);
        List<StatisticalCalculator.ScalabilityRow> scalability = calc.computeScalability(stats);

        out.println("Executed runs: " + result.runs().size() + " | Stat groups: " + stats.size()
                + " | Issues: " + result.issues().size());
        for (StatisticalCalculator.RunStatisticsRow row : stats) {
            out.printf("  %s [%s] medianCompile=%.4f ms, p95=%.4f ms, tacMedian=%s%n",
                    row.testId(), row.config(),
                    row.compileTotalMs().median(), row.compileTotalMs().p95(),
                    row.tacMs().median() == null ? "Blocked/null" : String.format("%.4f ms", row.tacMs().median()));
        }

        if (exportDir != null) {
            CsvExporter csv = new CsvExporter();
            JsonExporter json = new JsonExporter();
            csv.writeAtomic(exportDir.resolve("runs.csv"), csv.toRunsCsv(result.runs()));
            csv.writeAtomic(exportDir.resolve("run-statistics.csv"), csv.toRunStatisticsCsv(stats));
            csv.writeAtomic(exportDir.resolve("comparisons.csv"), csv.toComparisonsCsv(comparisons));
            csv.writeAtomic(exportDir.resolve("scalability.csv"), csv.toScalabilityCsv(scalability));
            json.writeAtomic(exportDir.resolve("benchmark-report.json"), json.toJson(result, stats, comparisons));
            out.println("Exported CSV & JSON artifacts to: " + exportDir.toAbsolutePath());
        }
        return 0;
    }

    private static String requireVal(String[] args, int idx, String flag) {
        if (idx >= args.length) {
            throw new IllegalArgumentException("Missing value after " + flag);
        }
        return args[idx];
    }
}
