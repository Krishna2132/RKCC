package rkcc.benchmark;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Serializes benchmark environment snapshots, capabilities, individual runs, statistics,
 * comparisons, and issue records into structured JSON preserving {@code null} for unavailable metrics.
 */
public final class JsonExporter {

    public String toJson(
            BenchmarkRunner.SuiteOutput suite,
            List<StatisticalCalculator.RunStatisticsRow> stats,
            List<ComparisonSummary> comparisons) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        appendEnvironment(sb, suite.environment());
        appendCapabilities(sb, suite.capabilities());
        appendField(sb, 1, "cancelled", Boolean.toString(suite.cancelled()), false);
        appendRuns(sb, suite.runs());
        appendStats(sb, stats);
        appendComparisons(sb, comparisons);
        appendIssues(sb, suite.issues());
        sb.append("}\n");
        return sb.toString();
    }

    public String toDashboardJson(
            List<TestCaseDefinition> catalog,
            BenchmarkRunner.SuiteOutput suite,
            List<StatisticalCalculator.RunStatisticsRow> stats) {
        long supported = catalog.stream().filter(suite.capabilities()::supportsCase).count();
        long executedIds = suite.runs().stream()
                .filter(r -> "Timed".equalsIgnoreCase(r.phase()) && !"Unavailable".equalsIgnoreCase(r.outcome()))
                .map(BenchmarkRunRecord::testId)
                .distinct()
                .count();
        long passedIds = suite.runs().stream()
                .filter(r -> "Timed".equalsIgnoreCase(r.phase()) && "Pass".equalsIgnoreCase(r.outcome()))
                .map(BenchmarkRunRecord::testId)
                .distinct()
                .count();
        long failedIds = suite.runs().stream()
                .filter(r -> "Timed".equalsIgnoreCase(r.phase()) && "Fail".equalsIgnoreCase(r.outcome()))
                .map(BenchmarkRunRecord::testId)
                .distinct()
                .count();
        long blockedCases = suite.runs().stream()
                .filter(r -> r.verificationStatus() == VerificationStatus.BLOCKED)
                .map(BenchmarkRunRecord::testId)
                .distinct()
                .count();
        long unsupported = catalog.size() - supported;

        Double avgCompile = averageOf(stats.stream()
                .map(s -> s.compileTotalMs().median())
                .filter(d -> d != null && Double.isFinite(d))
                .toList());
        Double avgAsm = averageOf(suite.runs().stream()
                .map(r -> r.timing().assembleMs())
                .filter(d -> d != null && Double.isFinite(d))
                .toList());
        Double avgLink = averageOf(suite.runs().stream()
                .map(r -> r.timing().linkMs())
                .filter(d -> d != null && Double.isFinite(d))
                .toList());
        Double avgNativeRun = averageOf(suite.runs().stream()
                .map(r -> r.timing().nativeRunMs())
                .filter(d -> d != null && Double.isFinite(d))
                .toList());
        List<ComparisonSummary> aVsC = new StatisticalCalculator().computeComparisons(stats).stream()
                .filter(c -> "A vs C".equals(c.pairLabel()) && c.compilePercentReduction() != null)
                .toList();
        Double optDiffPct = averageOf(aVsC.stream().map(ComparisonSummary::compilePercentReduction).toList());
        long openDefects = suite.issues().stream()
                .filter(i -> !"Resolved".equalsIgnoreCase(i.status()))
                .count();
        long critHighDefects = suite.issues().stream()
                .filter(i -> "CRITICAL".equalsIgnoreCase(i.severity()) || "HIGH".equalsIgnoreCase(i.severity()))
                .count();

        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        appendStr(sb, 1, "commit", suite.environment().gitCommit(), false);
        appendStr(sb, 1, "branch", suite.environment().gitBranch(), false);
        appendStr(sb, 1, "environmentId", suite.environment().environmentId(), false);
        appendField(sb, 1, "totalCatalogCases", Integer.toString(catalog.size()), false);
        appendField(sb, 1, "supportedCases", Long.toString(supported), false);
        appendField(sb, 1, "executedCases", Long.toString(executedIds), false);
        appendField(sb, 1, "passedCases", Long.toString(passedIds), false);
        appendField(sb, 1, "failedCases", Long.toString(failedIds), false);
        appendField(sb, 1, "blockedCases", Long.toString(blockedCases), false);
        appendField(sb, 1, "unsupportedCases", Long.toString(unsupported), false);
        appendField(sb, 1, "averageCompileDurationMs", dblOrNull(avgCompile), false);
        appendField(sb, 1, "assemblyDurationMs", dblOrNull(avgAsm), false);
        appendField(sb, 1, "linkingDurationMs", dblOrNull(avgLink), false);
        appendField(sb, 1, "nativeRuntimeMs", dblOrNull(avgNativeRun), false);
        appendField(sb, 1, "optimizationPerformanceDifferencePct", dblOrNull(optDiffPct), false);
        appendField(sb, 1, "openDefects", Long.toString(openDefects), false);
        appendField(sb, 1, "criticalAndHighDefects", Long.toString(critHighDefects), true);
        sb.append("}\n");
        return sb.toString();
    }

    private static Double averageOf(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        double sum = 0.0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.size();
    }

    public void writeAtomic(Path path, String content) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = Files.createTempFile(parent != null ? parent : Path.of("."), ".rkcc-json-", ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void appendEnvironment(StringBuilder sb, EnvironmentSnapshot env) {
        indent(sb, 1).append("\"environment\": {\n");
        appendStr(sb, 2, "environmentId", env.environmentId(), false);
        appendStr(sb, 2, "capturedUtc", env.capturedUtc(), false);
        appendStr(sb, 2, "osName", env.osName(), false);
        appendStr(sb, 2, "osVersion", env.osVersion(), false);
        appendStr(sb, 2, "osArch", env.osArch(), false);
        appendStr(sb, 2, "cpuModel", env.cpuModel(), false);
        appendField(sb, 2, "logicalProcessors", Integer.toString(env.logicalProcessors()), false);
        appendField(sb, 2, "totalPhysicalMemoryBytes", numOrNull(env.totalPhysicalMemoryBytes()), false);
        appendStr(sb, 2, "javaVersion", env.javaVersion(), false);
        appendStr(sb, 2, "jvmName", env.jvmName(), false);
        appendStr(sb, 2, "jvmExecutionMode", env.jvmExecutionMode(), false);
        appendStr(sb, 2, "mavenVersion", env.mavenVersion(), false);
        appendStr(sb, 2, "nasmVersion", env.nasmVersion(), false);
        appendStr(sb, 2, "ldVersion", env.ldVersion(), false);
        appendStr(sb, 2, "gccVersion", env.gccVersion(), false);
        appendStr(sb, 2, "wslStatus", env.wslStatus(), false);
        appendField(sb, 2, "nativeToolchainAvailable", Boolean.toString(env.nativeToolchainAvailable()), false);
        appendStr(sb, 2, "gitBranch", env.gitBranch(), false);
        appendStr(sb, 2, "gitCommit", env.gitCommit(), false);
        appendStr(sb, 2, "cachePolicy", env.cachePolicy(), true);
        indent(sb, 1).append("},\n");
    }

    private void appendCapabilities(StringBuilder sb, CapabilityStatus cap) {
        indent(sb, 1).append("\"capabilities\": {\n");
        appendField(sb, 2, "lexerSupported", Boolean.toString(cap.lexerSupported()), false);
        appendField(sb, 2, "parserSupported", Boolean.toString(cap.parserSupported()), false);
        appendField(sb, 2, "semanticSupported", Boolean.toString(cap.semanticSupported()), false);
        appendField(sb, 2, "tacSupported", Boolean.toString(cap.tacSupported()), false);
        appendField(sb, 2, "graphSupported", Boolean.toString(cap.graphSupported()), false);
        appendField(sb, 2, "optimizationO1Supported", Boolean.toString(cap.optimizationO1Supported()), false);
        appendField(sb, 2, "accelerationSupported", Boolean.toString(cap.accelerationSupported()), false);
        appendField(sb, 2, "codegenSupported", Boolean.toString(cap.codegenSupported()), false);
        appendField(sb, 2, "nativeExecutionSupported", Boolean.toString(cap.nativeExecutionSupported()), false);
        appendStr(sb, 2, "unavailableNativeReason", cap.unavailableNativeReason(), false);
        indent(sb, 2).append("\"configs\": {\n");
        int i = 0;
        for (BenchmarkConfigId cfg : BenchmarkConfigId.values()) {
            indent(sb, 3).append(quote(cfg.name())).append(": {\"available\": ")
                    .append(cap.isConfigAvailable(cfg)).append(", \"note\": ")
                    .append(quote(cap.configNotes().get(cfg))).append('}');
            if (++i < BenchmarkConfigId.values().length) {
                sb.append(',');
            }
            sb.append('\n');
        }
        indent(sb, 2).append("}\n");
        indent(sb, 1).append("},\n");
    }

    private void appendRuns(StringBuilder sb, List<BenchmarkRunRecord> runs) {
        indent(sb, 1).append("\"runs\": [\n");
        for (int i = 0; i < runs.size(); i++) {
            BenchmarkRunRecord r = runs.get(i);
            TimingMetrics t = r.timing();
            StructuralMetrics s = r.structure();
            indent(sb, 2).append("{\n");
            appendStr(sb, 3, "testId", r.testId(), false);
            appendStr(sb, 3, "config", r.config().name(), false);
            appendField(sb, 3, "runNumber", Integer.toString(r.runNumber()), false);
            appendStr(sb, 3, "phase", r.phase(), false);
            appendStr(sb, 3, "cachePolicy", r.cachePolicy(), false);
            appendStr(sb, 3, "commit", r.commitHash(), false);
            appendStr(sb, 3, "environmentId", r.environmentId(), false);
            appendField(sb, 3, "lexerMs", dblOrNull(t.lexerMs()), false);
            appendField(sb, 3, "parserAstMs", dblOrNull(t.parserAstMs()), false);
            appendField(sb, 3, "semanticMs", dblOrNull(t.semanticMs()), false);
            appendField(sb, 3, "tacMs", dblOrNull(t.tacMs()), false);
            appendField(sb, 3, "graphMs", dblOrNull(t.graphMs()), false);
            appendField(sb, 3, "optMs", dblOrNull(t.optMs()), false);
            appendField(sb, 3, "codegenMs", dblOrNull(t.codegenMs()), false);
            appendField(sb, 3, "compileTotalMs", dblOrNull(t.compileTotalMs()), false);
            appendField(sb, 3, "nativeRunMs", dblOrNull(t.nativeRunMs()), false);
            appendField(sb, 3, "statementCount", numOrNull(s.statementCount()), false);
            appendField(sb, 3, "tokenCount", numOrNull(s.tokenCount()), false);
            appendField(sb, 3, "astNodeCount", numOrNull(s.astNodeCount()), false);
            appendField(sb, 3, "tacBeforeCount", numOrNull(s.tacBeforeCount()), false);
            appendField(sb, 3, "tacAfterCount", numOrNull(s.tacAfterCount()), false);
            appendField(sb, 3, "tempCount", numOrNull(s.tempCount()), false);
            appendField(sb, 3, "graphNodeCount", numOrNull(s.graphNodeCount()), false);
            appendField(sb, 3, "graphEdgeCount", numOrNull(s.graphEdgeCount()), false);
            appendStr(sb, 3, "resultOrError", r.resultOrError(), false);
            appendStr(sb, 3, "evidence", r.evidence(), false);
            appendStr(sb, 3, "outcome", r.outcome(), true);
            indent(sb, 2).append('}');
            if (i + 1 < runs.size()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        indent(sb, 1).append("],\n");
    }

    private void appendStats(StringBuilder sb, List<StatisticalCalculator.RunStatisticsRow> stats) {
        indent(sb, 1).append("\"runStatistics\": [\n");
        for (int i = 0; i < stats.size(); i++) {
            StatisticalCalculator.RunStatisticsRow s = stats.get(i);
            indent(sb, 2).append("{\n");
            appendStr(sb, 3, "testId", s.testId(), false);
            appendStr(sb, 3, "config", s.config().name(), false);
            appendField(sb, 3, "validTimedRuns", Integer.toString(s.validTimedRuns()), false);
            appendField(sb, 3, "statementCount", numOrNull(s.statementCount()), false);
            appendField(sb, 3, "parserAstMedianMs", dblOrNull(s.parserAstMs().median()), false);
            appendField(sb, 3, "parserAstP95Ms", dblOrNull(s.parserAstMs().p95()), false);
            appendField(sb, 3, "tacMedianMs", dblOrNull(s.tacMs().median()), false);
            appendField(sb, 3, "tacP95Ms", dblOrNull(s.tacMs().p95()), false);
            appendField(sb, 3, "graphMedianMs", dblOrNull(s.graphMs().median()), false);
            appendField(sb, 3, "compileMedianMs", dblOrNull(s.compileTotalMs().median()), false);
            appendField(sb, 3, "compileP95Ms", dblOrNull(s.compileTotalMs().p95()), false);
            appendField(sb, 3, "compileMeanMs", dblOrNull(s.compileTotalMs().mean()), false);
            appendField(sb, 3, "compileMinMs", dblOrNull(s.compileTotalMs().min()), false);
            appendField(sb, 3, "compileMaxMs", dblOrNull(s.compileTotalMs().max()), false);
            appendField(sb, 3, "compileStdDevMs", dblOrNull(s.compileTotalMs().stdDev()), false);
            appendField(sb, 3, "compileMsPerStatement", dblOrNull(s.compileMsPerStatement()), false);
            appendField(sb, 3, "tacBeforeAvg", dblOrNull(s.tacBeforeAvg()), false);
            appendField(sb, 3, "tacAfterAvg", dblOrNull(s.tacAfterAvg()), true);
            indent(sb, 2).append('}');
            if (i + 1 < stats.size()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        indent(sb, 1).append("],\n");
    }

    private void appendComparisons(StringBuilder sb, List<ComparisonSummary> rows) {
        indent(sb, 1).append("\"comparisons\": [\n");
        for (int i = 0; i < rows.size(); i++) {
            ComparisonSummary c = rows.get(i);
            indent(sb, 2).append("{\n");
            appendStr(sb, 3, "pair", c.pairLabel(), false);
            appendStr(sb, 3, "testId", c.testId(), false);
            appendField(sb, 3, "compileMedianBaseMs", dblOrNull(c.compileMedianBaseMs()), false);
            appendField(sb, 3, "compileMedianTargetMs", dblOrNull(c.compileMedianTargetMs()), false);
            appendField(sb, 3, "compileSpeedupRatio", dblOrNull(c.compileSpeedupRatio()), false);
            appendField(sb, 3, "compilePercentReduction", dblOrNull(c.compilePercentReduction()), false);
            appendStr(sb, 3, "status", c.status(), true);
            indent(sb, 2).append('}');
            if (i + 1 < rows.size()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        indent(sb, 1).append("],\n");
    }

    private void appendIssues(StringBuilder sb, List<IssueRecord> issues) {
        indent(sb, 1).append("\"issues\": [\n");
        for (int i = 0; i < issues.size(); i++) {
            IssueRecord is = issues.get(i);
            indent(sb, 2).append("{\n");
            appendStr(sb, 3, "issueId", is.issueId(), false);
            appendStr(sb, 3, "testId", is.testId(), false);
            appendStr(sb, 3, "config", is.config(), false);
            appendStr(sb, 3, "severity", is.severity(), false);
            appendStr(sb, 3, "stage", is.stage(), false);
            appendStr(sb, 3, "summary", is.summary(), false);
            appendStr(sb, 3, "detail", is.detail(), false);
            appendStr(sb, 3, "status", is.status(), true);
            indent(sb, 2).append('}');
            if (i + 1 < issues.size()) {
                sb.append(',');
            }
            sb.append('\n');
        }
        indent(sb, 1).append("]\n");
    }

    private static String numOrNull(Number n) {
        return n == null ? "null" : n.toString();
    }

    private static String dblOrNull(Double d) {
        return d == null || !Double.isFinite(d) ? "null" : String.format(Locale.ROOT, "%.4f", d);
    }

    private static StringBuilder indent(StringBuilder sb, int depth) {
        return sb.append("  ".repeat(depth));
    }

    private static void appendStr(StringBuilder sb, int depth, String key, String val, boolean last) {
        appendField(sb, depth, key, val == null ? "null" : quote(val), last);
    }

    private static void appendField(StringBuilder sb, int depth, String key, String rawVal, boolean last) {
        indent(sb, depth).append(quote(key)).append(": ").append(rawVal);
        if (!last) {
            sb.append(',');
        }
        sb.append('\n');
    }

    private static String quote(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(s.length() + 2);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> out.append(ch < 0x20 ? String.format("\\u%04x", (int) ch) : ch);
            }
        }
        out.append('"');
        return out.toString();
    }
}
