package rkcc.benchmark;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import rkcc.compiler.integration.CompilationStage;

/**
 * Invokes an external compiler CLI build (for example an IR/TAC or graph-enabled branch build) via
 * {@code --input <file> --json [-O0|-O1]} and ingests optional JSON stage telemetry.
 */
public final class SubprocessCliCompilerAdapter implements CompilerAdapter {

    private final List<String> baseCommand;
    private final long timeoutSeconds;

    public SubprocessCliCompilerAdapter(List<String> baseCommand, long timeoutSeconds) {
        if (baseCommand == null || baseCommand.isEmpty()) {
            throw new IllegalArgumentException("baseCommand must not be empty");
        }
        this.baseCommand = List.copyOf(baseCommand);
        this.timeoutSeconds = Math.max(5L, timeoutSeconds);
    }

    @Override
    public CompileExecutionResult compileTimed(GeneratedProgram program, BenchmarkConfigId config) {
        Path tempFile = null;
        try {
            tempFile = Files.createTempFile("rkcc-bench-", ".java");
            Files.writeString(tempFile, program.sourceCode(), StandardCharsets.UTF_8);

            List<String> cmd = new ArrayList<>(baseCommand);
            cmd.add("--input");
            cmd.add(tempFile.toAbsolutePath().toString());
            cmd.add("--json");
            cmd.add(config.optimizationLevel().isEnabled() ? "-O1" : "-O0");

            long startNs = System.nanoTime();
            Process process = new ProcessBuilder(cmd).redirectErrorStream(false).start();
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                long elapsed = System.nanoTime() - startNs;
                return new CompileExecutionResult(
                        false, null, null, null, List.of(),
                        new TimingMetrics(null, null, null, null, null, null, null, elapsed, null, null, null),
                        new StructuralMetrics(program.statementCount(), null, null, null, null, null, null, null, null),
                        "Subprocess timed out after " + timeoutSeconds + "s");
            }
            String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            long elapsedNs = System.nanoTime() - startNs;

            IrTelemetryContract telemetry = IrTelemetryContract.fromCompilerJson(stdout);
            ParseSummary parsed = parseBasicJson(stdout, process.exitValue() == 0);

            TimingMetrics timing = new TimingMetrics(
                    parsed.lexerNs,
                    parsed.parserAstNs,
                    parsed.semanticNs,
                    telemetry.tacNanos(),
                    telemetry.totalGraphNanos(),
                    parsed.optNs,
                    parsed.codegenNs,
                    elapsedNs,
                    null, null, null);
            StructuralMetrics structure = new StructuralMetrics(
                    program.statementCount(),
                    parsed.tokenCount,
                    parsed.astNodeCount,
                    telemetry.tacBeforeCount(),
                    telemetry.tacAfterCount(),
                    telemetry.tempCount(),
                    telemetry.graphNodeCount(),
                    telemetry.graphEdgeCount(),
                    null);
            String note = parsed.success
                    ? "Subprocess CLI exit=0 (wall-clock total)"
                    : ("Subprocess CLI exit=" + process.exitValue() + (stderr.isBlank() ? "" : ": " + stderr.trim()));
            return new CompileExecutionResult(
                    parsed.success, parsed.failedStage, parsed.assembly, telemetry.formattedTac(),
                    List.of(), timing, structure, note);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new CompileExecutionResult(
                    false, null, null, null, List.of(),
                    new TimingMetrics(null, null, null, null, null, null, null, null, null, null, null),
                    new StructuralMetrics(program.statementCount(), null, null, null, null, null, null, null, null),
                    "Subprocess invocation failed: " + ex.getMessage());
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static ParseSummary parseBasicJson(String stdout, boolean zeroExit) {
        if (stdout == null || !stdout.trim().startsWith("{")) {
            return new ParseSummary(zeroExit, null, null, null, null, null, null, null, null, null);
        }
        try {
            Object raw = JsonReader.parse(stdout);
            if (!(raw instanceof Map<?, ?> root)) {
                return new ParseSummary(zeroExit, null, null, null, null, null, null, null, null, null);
            }
            boolean success = Boolean.TRUE.equals(root.get("success"));
            String assembly = root.get("assembly") instanceof String s ? s : null;
            Integer tokens = root.get("tokens") instanceof List<?> list ? list.size() : null;
            CompilationStage failed = null;
            if (root.get("failedStage") instanceof String fs) {
                try {
                    failed = CompilationStage.valueOf(fs);
                } catch (IllegalArgumentException ignored) {
                }
            }
            Map<String, Object> metrics = root.get("metrics") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : null;
            return new ParseSummary(
                    success && zeroExit,
                    failed,
                    assembly,
                    tokens,
                    asInt(metrics, "astNodeCount"),
                    msToNs(asDouble(metrics, "lexerMs")),
                    msToNs(asDouble(metrics, "parserAstMs")),
                    msToNs(asDouble(metrics, "semanticMs")),
                    msToNs(asDouble(metrics, "optMs")),
                    msToNs(asDouble(metrics, "codegenMs")));
        } catch (RuntimeException ex) {
            return new ParseSummary(zeroExit, null, null, null, null, null, null, null, null, null);
        }
    }

    private static Double asDouble(Map<String, Object> m, String key) {
        return (m != null && m.get(key) instanceof Number n) ? n.doubleValue() : null;
    }

    private static Integer asInt(Map<String, Object> m, String key) {
        return (m != null && m.get(key) instanceof Number n) ? n.intValue() : null;
    }

    private static Long msToNs(Double ms) {
        return (ms == null || !Double.isFinite(ms) || ms < 0.0) ? null : Math.round(ms * 1_000_000.0d);
    }

    private record ParseSummary(
            boolean success,
            CompilationStage failedStage,
            String assembly,
            Integer tokenCount,
            Integer astNodeCount,
            Long lexerNs,
            Long parserAstNs,
            Long semanticNs,
            Long optNs,
            Long codegenNs) {
    }
}
