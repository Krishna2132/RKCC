package rkcc.benchmark;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Exports benchmark runs, summary statistics, comparisons, scalability, test-results, and issues
 * to workbook-aligned CSV files. Unavailable measurements are written strictly as empty cells.
 */
public final class CsvExporter {

    public String toRunsCsv(List<BenchmarkRunRecord> runs) {
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Config,Run #,Phase,Cache,Commit,Environment ID,")
                .append("Lexer ms,Parser / AST ms,Semantic ms,TAC ms,Graph ms,Opt ms,Codegen ms,")
                .append("Compile total ms,Assemble ms,Link ms,Native run ms,")
                .append("AST nodes,TAC before,TAC after,Graph nodes,Graph edges,Binary bytes,")
                .append("Result / error,Evidence,Outcome,")
                .append("Backend,Verification Status,Native Build ms,Asm Bytes,Asm Insns,Exit Code\n");
        for (BenchmarkRunRecord r : runs) {
            TimingMetrics t = r.timing();
            StructuralMetrics s = r.structure();
            sb.append(csvCell(r.testId())).append(',')
                    .append(csvCell(r.config().name())).append(',')
                    .append(r.runNumber()).append(',')
                    .append(csvCell(r.phase())).append(',')
                    .append(csvCell(r.cachePolicy())).append(',')
                    .append(csvCell(r.commitHash())).append(',')
                    .append(csvCell(r.environmentId())).append(',')
                    .append(fmtMs(t.lexerMs())).append(',')
                    .append(fmtMs(t.parserAstMs())).append(',')
                    .append(fmtMs(t.semanticMs())).append(',')
                    .append(fmtMs(t.tacMs())).append(',')
                    .append(fmtMs(t.graphMs())).append(',')
                    .append(fmtMs(t.optMs())).append(',')
                    .append(fmtMs(t.codegenMs())).append(',')
                    .append(fmtMs(t.compileTotalMs())).append(',')
                    .append(fmtMs(t.assembleMs())).append(',')
                    .append(fmtMs(t.linkMs())).append(',')
                    .append(fmtMs(t.nativeRunMs())).append(',')
                    .append(fmtNum(s.astNodeCount())).append(',')
                    .append(fmtNum(s.tacBeforeCount())).append(',')
                    .append(fmtNum(s.tacAfterCount())).append(',')
                    .append(fmtNum(s.graphNodeCount())).append(',')
                    .append(fmtNum(s.graphEdgeCount())).append(',')
                    .append(fmtNum(s.binaryBytes())).append(',')
                    .append(csvCell(r.resultOrError())).append(',')
                    .append(csvCell(r.evidence())).append(',')
                    .append(csvCell(r.outcome())).append(',')
                    .append(csvCell(r.backendId())).append(',')
                    .append(csvCell(r.verificationStatus() == null ? "" : r.verificationStatus().name())).append(',')
                    .append(fmtMs(t.nativeBuildTotalMs())).append(',')
                    .append(fmtNum(s.assemblyBytes())).append(',')
                    .append(fmtNum(s.assemblyInstructionCount())).append(',')
                    .append(fmtNum(r.exitCode())).append('\n');
        }
        return sb.toString();
    }

    public String toRunStatisticsCsv(List<StatisticalCalculator.RunStatisticsRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Config,Valid Timed Runs,Cache,Environment ID,Statements,")
                .append("AST Median ms,AST P95 ms,TAC Median ms,TAC P95 ms,Graph Median ms,")
                .append("Compile Median ms,Compile P95 ms,Compile Mean ms,Compile Min ms,Compile Max ms,Compile StdDev ms,")
                .append("Compile ms/stmt,TAC Before Avg,TAC After Avg,")
                .append("Backend,Compile CV %,Throughput stmts/s,Asm Bytes,Asm Insns,Native Build Median ms,Native Run Median ms\n");
        for (StatisticalCalculator.RunStatisticsRow r : rows) {
            sb.append(csvCell(r.testId())).append(',')
                    .append(csvCell(r.config().name())).append(',')
                    .append(r.validTimedRuns()).append(',')
                    .append(csvCell(r.cachePolicy())).append(',')
                    .append(csvCell(r.environmentId())).append(',')
                    .append(fmtNum(r.statementCount())).append(',')
                    .append(fmtMs(r.parserAstMs().median())).append(',')
                    .append(fmtMs(r.parserAstMs().p95())).append(',')
                    .append(fmtMs(r.tacMs().median())).append(',')
                    .append(fmtMs(r.tacMs().p95())).append(',')
                    .append(fmtMs(r.graphMs().median())).append(',')
                    .append(fmtMs(r.compileTotalMs().median())).append(',')
                    .append(fmtMs(r.compileTotalMs().p95())).append(',')
                    .append(fmtMs(r.compileTotalMs().mean())).append(',')
                    .append(fmtMs(r.compileTotalMs().min())).append(',')
                    .append(fmtMs(r.compileTotalMs().max())).append(',')
                    .append(fmtMs(r.compileTotalMs().stdDev())).append(',')
                    .append(fmtMs(r.compileMsPerStatement())).append(',')
                    .append(fmtMs(r.tacBeforeAvg())).append(',')
                    .append(fmtMs(r.tacAfterAvg())).append(',')
                    .append(csvCell(r.backendId())).append(',')
                    .append(fmtMs(r.compileTotalMs().cvPercent())).append(',')
                    .append(fmtMs(r.throughputStmtsPerSec())).append(',')
                    .append(fmtNum(r.asmBytes())).append(',')
                    .append(fmtNum(r.asmInstructions())).append(',')
                    .append(fmtMs(r.nativeBuildMedianMs())).append(',')
                    .append(fmtMs(r.nativeRunMedianMs())).append('\n');
        }
        return sb.toString();
    }

    public String toScalabilityCsv(List<StatisticalCalculator.ScalabilityRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Config,Statements,Compile Median ms,Compile ms/stmt,Relative Scale vs TC-27,Asm Bytes,Asm Insns,Native Run Median ms\n");
        for (StatisticalCalculator.ScalabilityRow r : rows) {
            sb.append(csvCell(r.testId())).append(',')
                    .append(csvCell(r.config().name())).append(',')
                    .append(r.statementCount()).append(',')
                    .append(fmtMs(r.compileMedianMs())).append(',')
                    .append(fmtMs(r.compileMsPerStatement())).append(',')
                    .append(fmtMs(r.relativeScaleVs100())).append(',')
                    .append(fmtNum(r.asmBytes())).append(',')
                    .append(fmtNum(r.asmInstructions())).append(',')
                    .append(fmtMs(r.nativeRunMedianMs())).append('\n');
        }
        return sb.toString();
    }

    public String toComparisonsCsv(List<ComparisonSummary> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Pair,Test ID,Base Config,Target Config,Compile Median Base ms,")
                .append("Compile Median Target ms,Compile Speedup Ratio,Compile % Reduction,")
                .append("TAC Median Base ms,TAC Median Target ms,Status\n");
        for (ComparisonSummary r : rows) {
            sb.append(csvCell(r.pairLabel())).append(',')
                    .append(csvCell(r.testId())).append(',')
                    .append(csvCell(r.baseConfig().name())).append(',')
                    .append(csvCell(r.targetConfig().name())).append(',')
                    .append(fmtMs(r.compileMedianBaseMs())).append(',')
                    .append(fmtMs(r.compileMedianTargetMs())).append(',')
                    .append(fmtMs(r.compileSpeedupRatio())).append(',')
                    .append(fmtMs(r.compilePercentReduction())).append(',')
                    .append(fmtMs(r.tacMedianBaseMs())).append(',')
                    .append(fmtMs(r.tacMedianTargetMs())).append(',')
                    .append(csvCell(r.status())).append('\n');
        }
        return sb.toString();
    }

    public String toTestResultsCsv(
            List<TestCaseDefinition> catalog,
            List<BenchmarkRunRecord> runs,
            String evidencePath) {
        Map<String, BenchmarkRunRecord> representative = new LinkedHashMap<>();
        for (BenchmarkRunRecord r : runs) {
            if ("Timed".equalsIgnoreCase(r.phase()) && !"Unavailable".equalsIgnoreCase(r.outcome())) {
                representative.putIfAbsent(r.testId() + "|" + r.config().name(), r);
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Test name,Source reference,Configuration,Backend,Expected output,Actual output,Correctness status,Execution status,Failure explanation,Evidence path\n");
        for (TestCaseDefinition tc : catalog) {
            List<BenchmarkRunRecord> matched = representative.values().stream()
                    .filter(r -> r.testId().equals(tc.id()))
                    .toList();
            if (matched.isEmpty()) {
                sb.append(csvCell(tc.id())).append(',')
                        .append(csvCell(tc.name())).append(',')
                        .append(csvCell(tc.isGenerator() ? tc.generatorId() + "(" + tc.statementScale() + ")" : "inline")).append(',')
                        .append(csvCell("ALL")).append(',')
                        .append(csvCell("javacompiler-x86_64")).append(',')
                        .append(csvCell(tc.expectedValue())).append(',')
                        .append(csvCell("")).append(',')
                        .append(csvCell("UNSUPPORTED")).append(',')
                        .append(csvCell(VerificationStatus.UNSUPPORTED.name())).append(',')
                        .append(csvCell("Requires unimplemented capabilities: " + tc.requiredCapabilities())).append(',')
                        .append(csvCell(evidencePath)).append('\n');
                continue;
            }
            for (BenchmarkRunRecord r : matched) {
                sb.append(csvCell(tc.id())).append(',')
                        .append(csvCell(tc.name())).append(',')
                        .append(csvCell(tc.isGenerator() ? tc.generatorId() + "(" + tc.statementScale() + ")" : "inline")).append(',')
                        .append(csvCell(r.config().name())).append(',')
                        .append(csvCell(r.backendId())).append(',')
                        .append(csvCell(tc.expectedValue())).append(',')
                        .append(csvCell(r.resultOrError())).append(',')
                        .append(csvCell(r.outcome())).append(',')
                        .append(csvCell(r.verificationStatus().name())).append(',')
                        .append(csvCell("Pass".equalsIgnoreCase(r.outcome()) ? "" : r.evidence())).append(',')
                        .append(csvCell(evidencePath)).append('\n');
            }
        }
        return sb.toString();
    }

    public String toIssuesCsv(List<IssueRecord> issues) {
        StringBuilder sb = new StringBuilder();
        sb.append("Issue ID,Test Case ID,Config,Severity,Stage,Summary,Detail,Status\n");
        for (IssueRecord i : issues) {
            sb.append(csvCell(i.issueId())).append(',')
                    .append(csvCell(i.testId())).append(',')
                    .append(csvCell(i.config())).append(',')
                    .append(csvCell(i.severity())).append(',')
                    .append(csvCell(i.stage())).append(',')
                    .append(csvCell(i.summary())).append(',')
                    .append(csvCell(i.detail())).append(',')
                    .append(csvCell(i.status())).append('\n');
        }
        return sb.toString();
    }

    public void writeAtomic(Path path, String content) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = Files.createTempFile(parent != null ? parent : Path.of("."), ".rkcc-csv-", ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static String fmtMs(Double val) {
        return val == null || !Double.isFinite(val) ? "" : String.format(Locale.ROOT, "%.4f", val);
    }

    private static String fmtNum(Number val) {
        return val == null ? "" : val.toString();
    }

    private static String csvCell(String raw) {
        if (raw == null) {
            return "";
        }
        String sanitized = raw.replace('\r', ' ').replace('\n', ' ');
        if (sanitized.contains(",") || sanitized.contains("\"")) {
            return "\"" + sanitized.replace("\"", "\"\"") + "\"";
        }
        return sanitized;
    }
}
