package rkcc.compiler.differential;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Compiles and executes a {@link DifferentialTestCase} using the host JDK {@code javac} and JVM
 * in an isolated temporary directory with bounded execution timeout.
 */
public final class JvmReferenceExecutor {

    private static final Pattern EXCEPTION_PATTERN =
            Pattern.compile("(?:^|\\n)Exception in thread \"[^\"]+\" ([A-Za-z0-9_.$]+)");

    private final JavaCompiler javac;
    private final String javaCommand;
    private final boolean keepArtifactsOnFailure;

    public JvmReferenceExecutor() {
        this(ToolProvider.getSystemJavaCompiler(), resolveJavaExecutable(), false);
    }

    public JvmReferenceExecutor(boolean keepArtifactsOnFailure) {
        this(ToolProvider.getSystemJavaCompiler(), resolveJavaExecutable(), keepArtifactsOnFailure);
    }

    JvmReferenceExecutor(JavaCompiler javac, String javaCommand, boolean keepArtifactsOnFailure) {
        this.javac = javac;
        this.javaCommand = (javaCommand == null || javaCommand.isBlank()) ? "java" : javaCommand;
        this.keepArtifactsOnFailure = keepArtifactsOnFailure;
    }

    public JvmReferenceResult execute(DifferentialTestCase testCase, Path workRoot) {
        Objects.requireNonNull(testCase, "testCase must not be null");
        Objects.requireNonNull(workRoot, "workRoot must not be null");
        if (javac == null) {
            return new JvmReferenceResult(
                    DifferentialStatus.ENVIRONMENT_UNAVAILABLE,
                    -1,
                    "JDK JavaCompiler (javac) is unavailable in the current runtime",
                    -1,
                    "",
                    "",
                    false,
                    "");
        }

        Path isolatedDir = null;
        boolean shouldKeep = false;
        try {
            Files.createDirectories(workRoot);
            String safeBase = sanitizeIdentifier(testCase.id());
            isolatedDir = Files.createTempDirectory(workRoot, "jvm_" + safeBase + "_");
            String className = "Ref_" + safeBase;
            Path javaFile = isolatedDir.resolve(className + ".java");

            String wrappedSource = wrapSource(className, testCase);
            Files.writeString(javaFile, wrappedSource, StandardCharsets.UTF_8);

            ByteArrayOutputStream javacOut = new ByteArrayOutputStream();
            ByteArrayOutputStream javacErr = new ByteArrayOutputStream();
            int javacExit = javac.run(null, javacOut, javacErr, "-encoding", "UTF-8", "-d",
                    isolatedDir.toString(), javaFile.toString());
            String javacDiag = (javacOut.toString(StandardCharsets.UTF_8) + "\n"
                    + javacErr.toString(StandardCharsets.UTF_8)).replace("\r\n", "\n").trim();

            if (javacExit != 0) {
                shouldKeep = keepArtifactsOnFailure;
                return new JvmReferenceResult(
                        DifferentialStatus.INVALID_REFERENCE_PROGRAM,
                        javacExit,
                        javacDiag,
                        -1,
                        "",
                        "",
                        false,
                        "");
            }

            ProcessBuilder pb = new ProcessBuilder(javaCommand, "-cp", isolatedDir.toString(), className);
            pb.directory(isolatedDir.toFile());
            Process proc = pb.start();

            CompletableFuture<String> stdoutFuture = readStreamAsync(proc.getInputStream());
            CompletableFuture<String> stderrFuture = readStreamAsync(proc.getErrorStream());

            boolean finished = proc.waitFor(testCase.timeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                proc.destroyForcibly();
                proc.waitFor(2, TimeUnit.SECONDS);
                String out = awaitQuietly(stdoutFuture);
                String err = awaitQuietly(stderrFuture);
                shouldKeep = keepArtifactsOnFailure;
                return new JvmReferenceResult(
                        DifferentialStatus.TIMEOUT,
                        javacExit,
                        javacDiag,
                        -1,
                        out,
                        err,
                        true,
                        "Timeout");
            }

            int exit = proc.exitValue();
            String stdout = awaitQuietly(stdoutFuture);
            String stderr = awaitQuietly(stderrFuture);
            String exceptionType = extractExceptionType(stderr);

            DifferentialStatus status;
            if (testCase.expectRuntimeTrap()) {
                status = exit != 0
                        ? DifferentialStatus.PASS
                        : DifferentialStatus.EXECUTION_FAILURE;
            } else {
                status = exit == 0
                        ? DifferentialStatus.PASS
                        : DifferentialStatus.EXECUTION_FAILURE;
            }
            if (status != DifferentialStatus.PASS) {
                shouldKeep = keepArtifactsOnFailure;
            }
            return new JvmReferenceResult(
                    status,
                    javacExit,
                    javacDiag,
                    exit,
                    stdout,
                    stderr,
                    false,
                    exceptionType);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            shouldKeep = keepArtifactsOnFailure;
            return new JvmReferenceResult(
                    DifferentialStatus.EXECUTION_FAILURE,
                    -1,
                    "",
                    -1,
                    "",
                    "Interrupted while executing JVM reference: " + ex.getMessage(),
                    false,
                    "InterruptedException");
        } catch (Exception ex) {
            shouldKeep = keepArtifactsOnFailure;
            return new JvmReferenceResult(
                    DifferentialStatus.EXECUTION_FAILURE,
                    -1,
                    "",
                    -1,
                    "",
                    "Reference execution error: " + ex.getMessage(),
                    false,
                    ex.getClass().getSimpleName());
        } finally {
            if (isolatedDir != null && !shouldKeep) {
                deleteDirectoryQuietly(isolatedDir);
            }
        }
    }

    static String wrapSource(String className, DifferentialTestCase testCase) {
        StringBuilder wrapped = new StringBuilder();
        wrapped.append("public class ").append(className).append(" {\n");
        wrapped.append("  public static void main(String[] args) {\n");
        for (String line : testCase.source().replace("\r\n", "\n").split("\n", -1)) {
            wrapped.append("    ").append(line).append('\n');
        }
        for (DifferentialTestCase.OutputVar outVar : testCase.outputs()) {
            if (testCase.rawBitsFloatingComparison()
                    && outVar.kind() == DifferentialTestCase.VariableKind.FLOAT) {
                wrapped.append("    System.out.printf(java.util.Locale.ROOT, \"%s=0x%08x%n\", \"")
                        .append(outVar.name())
                        .append("\", Float.floatToIntBits(")
                        .append(outVar.name())
                        .append("));\n");
            } else if (testCase.rawBitsFloatingComparison()
                    && outVar.kind() == DifferentialTestCase.VariableKind.DOUBLE) {
                wrapped.append("    System.out.printf(java.util.Locale.ROOT, \"%s=0x%016x%n\", \"")
                        .append(outVar.name())
                        .append("\", Double.doubleToLongBits(")
                        .append(outVar.name())
                        .append("));\n");
            } else {
                String expr;
                if (outVar.kind() == DifferentialTestCase.VariableKind.CHAR) {
                    expr = "((int) " + outVar.name() + ")";
                } else if (outVar.kind() == DifferentialTestCase.VariableKind.BOOLEAN) {
                    expr = "(" + outVar.name() + " ? 1 : 0)";
                } else {
                    expr = outVar.name();
                }
                wrapped.append("    System.out.println(\"")
                        .append(outVar.name())
                        .append("=\" + ")
                        .append(expr)
                        .append(");\n");
            }
        }
        wrapped.append("  }\n}\n");
        return wrapped.toString();
    }

    private static CompletableFuture<String> readStreamAsync(InputStream stream) {
        return CompletableFuture.supplyAsync(() -> {
            try (InputStream in = stream) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            } catch (IOException ex) {
                return "";
            }
        });
    }

    private static String awaitQuietly(CompletableFuture<String> future) {
        try {
            return future.get(2, TimeUnit.SECONDS);
        } catch (Exception ex) {
            return "";
        }
    }

    private static String extractExceptionType(String stderr) {
        if (stderr == null || stderr.isEmpty()) {
            return "";
        }
        Matcher m = EXCEPTION_PATTERN.matcher(stderr);
        return m.find() ? m.group(1) : "";
    }

    private static String sanitizeIdentifier(String raw) {
        String clean = raw.replaceAll("[^A-Za-z0-9_]", "_");
        if (clean.isEmpty()) {
            return "case";
        }
        if (clean.length() > 40) {
            clean = clean.substring(0, 40);
        }
        return clean;
    }

    private static String resolveJavaExecutable() {
        return ProcessHandle.current().info().command().orElse("java");
    }

    private static void deleteDirectoryQuietly(Path dir) {
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup.
                }
            });
        } catch (IOException ignored) {
            // Best-effort temp cleanup.
        }
    }
}
