package rkcc.benchmark;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes statistical summaries matching Excel {@code Run Statistics} formulas
 * (including inclusive {@code PERCENTILE(..., 0.95)}, {@code MEDIAN}, {@code MIN}, {@code MAX},
 * {@code AVERAGE}, sample standard deviation, {@code CV %}, throughput, and {@code ms/stmt})
 * over {@code Timed} {@code Pass} runs.
 */
public final class StatisticalCalculator {

    public record StageStats(
            int sampleCount,
            Double min,
            Double max,
            Double mean,
            Double median,
            Double p95,
            Double stdDev) {

        public Double cvPercent() {
            if (mean == null || stdDev == null || mean <= 0.0 || !Double.isFinite(mean)) {
                return null;
            }
            return (stdDev / mean) * 100.0;
        }
    }

    public record RunStatisticsRow(
            String testId,
            BenchmarkConfigId config,
            String backendId,
            int validTimedRuns,
            String cachePolicy,
            String environmentId,
            Integer statementCount,
            StageStats parserAstMs,
            StageStats tacMs,
            StageStats graphMs,
            StageStats compileTotalMs,
            Double compileMsPerStatement,
            Double throughputStmtsPerSec,
            Double tacBeforeAvg,
            Double tacAfterAvg,
            Double nativeBuildMedianMs,
            Double nativeRunMedianMs,
            Long asmBytes,
            Integer asmInstructions) {

        public RunStatisticsRow(
                String testId,
                BenchmarkConfigId config,
                int validTimedRuns,
                String cachePolicy,
                String environmentId,
                Integer statementCount,
                StageStats parserAstMs,
                StageStats tacMs,
                StageStats graphMs,
                StageStats compileTotalMs,
                Double compileMsPerStatement,
                Double tacBeforeAvg,
                Double tacAfterAvg) {
            this(testId, config, "javacompiler-x86_64", validTimedRuns, cachePolicy, environmentId,
                    statementCount, parserAstMs, tacMs, graphMs, compileTotalMs, compileMsPerStatement,
                    (compileTotalMs != null && compileTotalMs.median() != null && compileTotalMs.median() > 0
                            && statementCount != null && statementCount > 0)
                            ? (statementCount * 1000.0 / compileTotalMs.median()) : null,
                    tacBeforeAvg, tacAfterAvg, null, null, null, null);
        }
    }

    public static StageStats compute(List<Double> rawValues) {
        if (rawValues == null || rawValues.isEmpty()) {
            return new StageStats(0, null, null, null, null, null, null);
        }
        List<Double> valid = new ArrayList<>();
        for (Double v : rawValues) {
            if (v != null && Double.isFinite(v) && v >= 0.0) {
                valid.add(v);
            }
        }
        if (valid.isEmpty()) {
            return new StageStats(0, null, null, null, null, null, null);
        }
        Collections.sort(valid);
        int n = valid.size();
        double min = valid.get(0);
        double max = valid.get(n - 1);
        double sum = 0.0;
        for (double v : valid) {
            sum += v;
        }
        double mean = sum / n;
        double median = (n % 2 == 1) ? valid.get(n / 2) : (valid.get(n / 2 - 1) + valid.get(n / 2)) / 2.0;
        double p95 = excelInclusivePercentile(valid, 0.95);
        double sq = 0.0;
        for (double v : valid) {
            double d = v - mean;
            sq += d * d;
        }
        double stdDev = n > 1 ? Math.sqrt(sq / (n - 1)) : 0.0;
        return new StageStats(n, min, max, mean, median, p95, stdDev);
    }

    public static double excelInclusivePercentile(List<Double> sortedAsc, double p) {
        int n = sortedAsc.size();
        if (n == 1) {
            return sortedAsc.get(0);
        }
        double rank = p * (n - 1);
        int lo = (int) Math.floor(rank);
        int hi = (int) Math.ceil(rank);
        double frac = rank - lo;
        return sortedAsc.get(lo) + frac * (sortedAsc.get(hi) - sortedAsc.get(lo));
    }

    public List<RunStatisticsRow> summarizeRuns(List<BenchmarkRunRecord> runs) {
        Map<String, List<BenchmarkRunRecord>> grouped = new LinkedHashMap<>();
        for (BenchmarkRunRecord r : runs) {
            if ("Timed".equalsIgnoreCase(r.phase()) && "Pass".equalsIgnoreCase(r.outcome())) {
                String key = r.testId() + "|" + r.config().name() + "|" + r.backendId();
                grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(r);
            }
        }
        List<RunStatisticsRow> out = new ArrayList<>();
        for (List<BenchmarkRunRecord> group : grouped.values()) {
            BenchmarkRunRecord first = group.get(0);
            List<Double> parserSamples = new ArrayList<>();
            List<Double> tacSamples = new ArrayList<>();
            List<Double> graphSamples = new ArrayList<>();
            List<Double> totalSamples = new ArrayList<>();
            List<Double> nativeBuildSamples = new ArrayList<>();
            List<Double> nativeRunSamples = new ArrayList<>();
            List<Double> tacBefore = new ArrayList<>();
            List<Double> tacAfter = new ArrayList<>();

            for (BenchmarkRunRecord r : group) {
                if (r.timing().parserAstMs() != null) {
                    parserSamples.add(r.timing().parserAstMs());
                }
                if (r.timing().tacMs() != null) {
                    tacSamples.add(r.timing().tacMs());
                }
                if (r.timing().graphMs() != null) {
                    graphSamples.add(r.timing().graphMs());
                }
                if (r.timing().compileTotalMs() != null) {
                    totalSamples.add(r.timing().compileTotalMs());
                }
                if (r.timing().nativeBuildTotalMs() != null) {
                    nativeBuildSamples.add(r.timing().nativeBuildTotalMs());
                }
                if (r.timing().nativeRunMs() != null) {
                    nativeRunSamples.add(r.timing().nativeRunMs());
                }
                if (r.structure().tacBeforeCount() != null) {
                    tacBefore.add(r.structure().tacBeforeCount().doubleValue());
                }
                if (r.structure().tacAfterCount() != null) {
                    tacAfter.add(r.structure().tacAfterCount().doubleValue());
                }
            }

            StageStats parserStats = compute(parserSamples);
            StageStats tacStats = compute(tacSamples);
            StageStats graphStats = compute(graphSamples);
            StageStats totalStats = compute(totalSamples);
            StageStats nativeBuildStats = compute(nativeBuildSamples);
            StageStats nativeRunStats = compute(nativeRunSamples);

            Integer stmts = first.structure().statementCount();
            Double msPerStmt = (totalStats.median() != null && stmts != null && stmts > 0)
                    ? totalStats.median() / stmts
                    : null;
            Double throughput = (totalStats.median() != null && totalStats.median() > 0 && stmts != null && stmts > 0)
                    ? (stmts * 1000.0 / totalStats.median())
                    : null;

            out.add(new RunStatisticsRow(
                    first.testId(),
                    first.config(),
                    first.backendId(),
                    group.size(),
                    first.cachePolicy(),
                    first.environmentId(),
                    stmts,
                    parserStats,
                    tacStats,
                    graphStats,
                    totalStats,
                    msPerStmt,
                    throughput,
                    compute(tacBefore).mean(),
                    compute(tacAfter).mean(),
                    nativeBuildStats.median(),
                    nativeRunStats.median(),
                    first.structure().assemblyBytes(),
                    first.structure().assemblyInstructionCount()));
        }
        return List.copyOf(out);
    }

    public record ScalabilityRow(
            String testId,
            BenchmarkConfigId config,
            int statementCount,
            Double compileMedianMs,
            Double compileMsPerStatement,
            Double relativeScaleVs100,
            Long asmBytes,
            Integer asmInstructions,
            Double nativeRunMedianMs) {

        public ScalabilityRow(
                String testId,
                BenchmarkConfigId config,
                int statementCount,
                Double compileMedianMs,
                Double compileMsPerStatement,
                Double relativeScaleVs100) {
            this(testId, config, statementCount, compileMedianMs, compileMsPerStatement,
                    relativeScaleVs100, null, null, null);
        }
    }

    public List<ScalabilityRow> computeScalability(List<RunStatisticsRow> statsRows) {
        List<String> scaleIds = List.of("TC-27", "TC-28", "TC-29", "TC-30");
        Map<String, Double> baselineByCfgAndBackend = new LinkedHashMap<>();
        for (RunStatisticsRow r : statsRows) {
            if ("TC-27".equals(r.testId()) && r.compileTotalMs().median() != null) {
                baselineByCfgAndBackend.put(r.config().name() + "|" + r.backendId(), r.compileTotalMs().median());
            }
        }
        List<ScalabilityRow> out = new ArrayList<>();
        for (RunStatisticsRow r : statsRows) {
            if (scaleIds.contains(r.testId()) && r.statementCount() != null && r.compileTotalMs().median() != null) {
                Double base = baselineByCfgAndBackend.get(r.config().name() + "|" + r.backendId());
                Double rel = (base != null && base > 0.0) ? r.compileTotalMs().median() / base : null;
                out.add(new ScalabilityRow(
                        r.testId(),
                        r.config(),
                        r.statementCount(),
                        r.compileTotalMs().median(),
                        r.compileMsPerStatement(),
                        rel,
                        r.asmBytes(),
                        r.asmInstructions(),
                        r.nativeRunMedianMs()));
            }
        }
        return List.copyOf(out);
    }

    public List<ComparisonSummary> computeComparisons(List<RunStatisticsRow> statsRows) {
        Map<String, RunStatisticsRow> byKey = new LinkedHashMap<>();
        List<String> testIds = new ArrayList<>();
        for (RunStatisticsRow row : statsRows) {
            String key = row.testId() + "|" + row.config().name();
            byKey.putIfAbsent(key, row);
            if (!testIds.contains(row.testId())) {
                testIds.add(row.testId());
            }
        }
        BenchmarkConfigId[][] pairs = {
                {BenchmarkConfigId.A, BenchmarkConfigId.B},
                {BenchmarkConfigId.C, BenchmarkConfigId.D},
                {BenchmarkConfigId.A, BenchmarkConfigId.C},
                {BenchmarkConfigId.B, BenchmarkConfigId.D}
        };
        List<ComparisonSummary> out = new ArrayList<>();
        for (String testId : testIds) {
            for (BenchmarkConfigId[] pair : pairs) {
                out.add(comparePair(
                        testId,
                        pair[0],
                        pair[1],
                        byKey.get(testId + "|" + pair[0].name()),
                        byKey.get(testId + "|" + pair[1].name())));
            }
        }
        return List.copyOf(out);
    }

    private static ComparisonSummary comparePair(
            String testId,
            BenchmarkConfigId baseCfg,
            BenchmarkConfigId targetCfg,
            RunStatisticsRow baseRow,
            RunStatisticsRow targetRow) {
        String pairLabel = baseCfg.name() + " vs " + targetCfg.name();
        if (baseRow == null || targetRow == null
                || baseRow.compileTotalMs().median() == null
                || targetRow.compileTotalMs().median() == null) {
            return new ComparisonSummary(
                    pairLabel, testId, baseCfg, targetCfg,
                    baseRow == null ? null : baseRow.compileTotalMs().median(),
                    targetRow == null ? null : targetRow.compileTotalMs().median(),
                    null, null,
                    baseRow == null ? null : baseRow.tacMs().median(),
                    targetRow == null ? null : targetRow.tacMs().median(),
                    "Pending / Unavailable config");
        }
        double b = baseRow.compileTotalMs().median();
        double t = targetRow.compileTotalMs().median();
        Double speedup = t > 0.0 ? b / t : null;
        Double pctReduction = b > 0.0 ? ((b - t) / b) * 100.0 : null;
        return new ComparisonSummary(
                pairLabel, testId, baseCfg, targetCfg,
                b, t, speedup, pctReduction,
                baseRow.tacMs().median(), targetRow.tacMs().median(),
                "Measured");
    }
}
