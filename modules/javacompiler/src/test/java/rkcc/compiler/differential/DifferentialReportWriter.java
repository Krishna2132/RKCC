package rkcc.compiler.differential;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * Persists reproducible JSON and human-readable failure diagnostic artifacts when a
 * differential test detects a failure, timeout, or toolchain defect.
 */
public final class DifferentialReportWriter {

    public Path writeFailureReport(DifferentialComparisonResult result, Path outputDir) throws IOException {
        Objects.requireNonNull(result, "result must not be null");
        Objects.requireNonNull(outputDir, "outputDir must not be null");
        Files.createDirectories(outputDir);

        String baseName = result.testCase().id().replaceAll("[^A-Za-z0-9_-]", "_");
        if (baseName.isEmpty()) {
            baseName = "case";
        }

        Path textPath = outputDir.resolve(baseName + "-failure-report.txt");
        Path jsonPath = outputDir.resolve(baseName + "-failure-report.json");
        Files.writeString(textPath, formatTextReport(result), StandardCharsets.UTF_8);
        Files.writeString(jsonPath, formatJsonReport(result), StandardCharsets.UTF_8);
        return jsonPath;
    }

    public String formatTextReport(DifferentialComparisonResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("Differential Test ID: ").append(result.testCase().id()).append('\n');
        sb.append("Git Commit SHA: ").append(result.gitCommitSha()).append('\n');
        sb.append("Overall Status: ").append(result.overallStatus()).append('\n');
        sb.append("\n--- Source Program ---\n").append(result.testCase().source()).append('\n');

        JvmReferenceResult jvm = result.referenceResult();
        sb.append("\n--- JVM Reference ---\n");
        sb.append("Status: ").append(jvm.status()).append('\n');
        sb.append("javacExitCode: ").append(jvm.javacExitCode()).append('\n');
        sb.append("exitCode: ").append(jvm.exitCode()).append('\n');
        sb.append("timedOut: ").append(jvm.timedOut()).append('\n');
        if (!jvm.exceptionType().isEmpty()) {
            sb.append("exceptionType: ").append(jvm.exceptionType()).append('\n');
        }
        sb.append("stdout:\n").append(jvm.stdout()).append('\n');
        if (!jvm.stderr().isEmpty()) {
            sb.append("stderr:\n").append(jvm.stderr()).append('\n');
        }

        for (Map.Entry<CompilerConfiguration, BackendExecutionRecord> entry : result.backendResults().entrySet()) {
            BackendExecutionRecord rec = entry.getValue();
            sb.append("\n--- ").append(entry.getKey().name()).append(" (")
                    .append(entry.getKey().displayName()).append(") ---\n");
            sb.append("Status: ").append(rec.status()).append('\n');
            sb.append("Detail: ").append(rec.detail()).append('\n');
            sb.append("rkccCompiled=").append(rec.rkccCompiled())
                    .append(", assembled=").append(rec.assembled())
                    .append(", linked=").append(rec.linked())
                    .append(", executed=").append(rec.executed())
                    .append(", nativeExitCode=").append(rec.nativeExitCode())
                    .append(", timedOut=").append(rec.timedOut()).append('\n');
            if (!rec.stdout().isEmpty()) {
                sb.append("stdout:\n").append(rec.stdout()).append('\n');
            }
            if (!rec.stderr().isEmpty()) {
                sb.append("stderr:\n").append(rec.stderr()).append('\n');
            }
            if (!rec.diagnosticsSummary().isEmpty()) {
                sb.append("diagnostics:\n").append(rec.diagnosticsSummary()).append('\n');
            }
        }
        return sb.toString();
    }

    public String formatJsonReport(DifferentialComparisonResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        appendStr(sb, 1, "testId", result.testCase().id(), false);
        appendStr(sb, 1, "gitCommitSha", result.gitCommitSha(), false);
        appendStr(sb, 1, "overallStatus", result.overallStatus().name(), false);
        appendStr(sb, 1, "source", result.testCase().source(), false);

        JvmReferenceResult jvm = result.referenceResult();
        sb.append("  \"jvmReference\": {\n");
        appendStr(sb, 2, "status", jvm.status().name(), false);
        appendRaw(sb, 2, "javacExitCode", Integer.toString(jvm.javacExitCode()), false);
        appendRaw(sb, 2, "exitCode", Integer.toString(jvm.exitCode()), false);
        appendRaw(sb, 2, "timedOut", Boolean.toString(jvm.timedOut()), false);
        appendStr(sb, 2, "exceptionType", jvm.exceptionType(), false);
        appendStr(sb, 2, "stdout", jvm.stdout(), false);
        appendStr(sb, 2, "stderr", jvm.stderr(), true);
        sb.append("  },\n");

        sb.append("  \"backends\": {\n");
        int i = 0;
        int total = result.backendResults().size();
        for (Map.Entry<CompilerConfiguration, BackendExecutionRecord> entry : result.backendResults().entrySet()) {
            BackendExecutionRecord rec = entry.getValue();
            sb.append("    ").append(quote(entry.getKey().name())).append(": {\n");
            appendStr(sb, 3, "backend", entry.getKey().useTacBackend() ? "TAC" : "DEFAULT", false);
            appendStr(sb, 3, "optimizationLevel", entry.getKey().optimizationLevel().name(), false);
            appendStr(sb, 3, "status", rec.status().name(), false);
            appendRaw(sb, 3, "rkccCompiled", Boolean.toString(rec.rkccCompiled()), false);
            appendRaw(sb, 3, "assembled", Boolean.toString(rec.assembled()), false);
            appendRaw(sb, 3, "linked", Boolean.toString(rec.linked()), false);
            appendRaw(sb, 3, "executed", Boolean.toString(rec.executed()), false);
            appendRaw(sb, 3, "nativeExitCode", rec.nativeExitCode() == null ? "null" : rec.nativeExitCode().toString(), false);
            appendRaw(sb, 3, "timedOut", Boolean.toString(rec.timedOut()), false);
            appendStr(sb, 3, "detail", rec.detail(), false);
            appendStr(sb, 3, "stdout", rec.stdout(), false);
            appendStr(sb, 3, "stderr", rec.stderr(), true);
            sb.append("    }");
            if (++i < total) {
                sb.append(',');
            }
            sb.append('\n');
        }
        sb.append("  }\n");
        sb.append("}\n");
        return sb.toString();
    }

    private static void appendStr(StringBuilder sb, int depth, String key, String value, boolean last) {
        appendRaw(sb, depth, key, quote(value), last);
    }

    private static void appendRaw(StringBuilder sb, int depth, String key, String raw, boolean last) {
        sb.append("  ".repeat(depth)).append(quote(key)).append(": ").append(raw);
        if (!last) {
            sb.append(',');
        }
        sb.append('\n');
    }

    private static String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        out.append(String.format("\\u%04x", (int) ch));
                    } else {
                        out.append(ch);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }
}
