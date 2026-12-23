package rkcc.benchmark;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;

/**
 * Exports benchmark runs, summary statistics, and comparisons to workbook-aligned CSV files.
 * Unavailable measurements are written strictly as empty cells (never {@code 0.0}).
 */
public final class CsvExporter {

    public String toRunsCsv(List<BenchmarkRunRecord> runs) {
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Config,Run #,Phase,Cache,Commit,Environment ID,")
                .append("Lexer ms,Parser / AST ms,Semantic ms,TAC ms,Graph ms,Opt ms,Codegen ms,")
                .append("Compile total ms,Assemble ms,Link ms,Native run ms,")
                .append("AST nodes,TAC before,TAC after,Graph nodes,Graph edges,Binary bytes,")
                .append("Result / error,Evidence,Outcome\n");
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
                    .append(csvCell(r.outcome())).append('\n');
        }
        return sb.toString();
    }

    public String toRunStatisticsCsv(List<StatisticalCalculator.RunStatisticsRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Config,Valid Timed Runs,Cache,Environment ID,Statements,")
                .append("AST Median ms,AST P95 ms,TAC Median ms,TAC P95 ms,Graph Median ms,")
                .append("Compile Median ms,Compile P95 ms,Compile Mean ms,Compile Min ms,Compile Max ms,Compile StdDev ms,")
                .append("Compile ms/stmt,TAC Before Avg,TAC After Avg\n");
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
                    .append(fmtMs(r.tacAfterAvg())).append('\n');
        }
        return sb.toString();
    }

    public String toScalabilityCsv(List<StatisticalCalculator.ScalabilityRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Test ID,Config,Statements,Compile Median ms,Compile ms/stmt,Relative Scale vs TC-27\n");
        for (StatisticalCalculator.ScalabilityRow r : rows) {
            sb.append(csvCell(r.testId())).append(',')
                    .append(csvCell(r.config().name())).append(',')
                    .append(r.statementCount()).append(',')
                    .append(fmtMs(r.compileMedianMs())).append(',')
                    .append(fmtMs(r.compileMsPerStatement())).append(',')
                    .append(fmtMs(r.relativeScaleVs100())).append('\n');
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
