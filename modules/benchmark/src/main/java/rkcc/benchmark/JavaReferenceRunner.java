package rkcc.benchmark;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Compiles and executes subset Java snippets via standard JDK {@code javac} + reflection
 * to provide reference ground-truth outputs outside RKCC compiler timing.
 */
public final class JavaReferenceRunner {

    private static final Pattern DECL_PATTERN = Pattern.compile(
            "(?m)^\\s*(?:byte|short|char|int|long|float|double)\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*=");

    public record ReferenceOutcome(
            boolean executed,
            String resultValue,
            String errorMessage,
            Map<String, String> allVars) {
    }

    public ReferenceOutcome evaluateVariable(String sourceSnippet, String targetVar) {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) {
            return new ReferenceOutcome(false, null, "System javac is unavailable", Map.of());
        }
        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory("rkcc-ref-");
            boolean differential = "differential".equals(targetVar);
            String wrapped = wrapSnippet(sourceSnippet, targetVar, differential);
            Path srcFile = tempDir.resolve("RefProgram.java");
            Files.writeString(srcFile, wrapped, StandardCharsets.UTF_8);

            ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
            int rc = javac.run(null, null, errBuf, "-d", tempDir.toString(), srcFile.toString());
            if (rc != 0) {
                return new ReferenceOutcome(false, null, errBuf.toString(StandardCharsets.UTF_8).trim(), Map.of());
            }

            try (URLClassLoader loader = new URLClassLoader(new URL[] {tempDir.toUri().toURL()})) {
                Class<?> cls = loader.loadClass("RefProgram");
                Method main = cls.getMethod("run");
                ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
                PrintStream prevOut = System.out;
                try {
                    System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));
                    main.invoke(null);
                } finally {
                    System.setOut(prevOut);
                }
                String stdout = outBuf.toString(StandardCharsets.UTF_8).trim();
                Map<String, String> vars = new LinkedHashMap<>();
                for (String line : stdout.lines().toList()) {
                    int eq = line.indexOf('=');
                    if (eq > 0) {
                        vars.put(line.substring(0, eq), line.substring(eq + 1));
                    }
                }
                String value = differential
                        ? vars.size() + " outputs verified"
                        : (targetVar != null ? vars.get(targetVar) : stdout);
                return new ReferenceOutcome(true, value, null, Map.copyOf(vars));
            }
        } catch (Throwable ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            return new ReferenceOutcome(false, null, cause.getClass().getSimpleName() + ": " + cause.getMessage(), Map.of());
        } finally {
            if (tempDir != null) {
                try {
                    try (var walk = Files.walk(tempDir)) {
                        List<Path> paths = walk.sorted((a, b) -> b.compareTo(a)).toList();
                        for (Path p : paths) {
                            Files.deleteIfExists(p);
                        }
                    }
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String wrapSnippet(String snippet, String targetVar, boolean differential) {
        StringBuilder sb = new StringBuilder(snippet.length() + 512);
        sb.append("public final class RefProgram {\n");
        sb.append("  public static void run() {\n");
        for (String line : snippet.split("\\R")) {
            sb.append("    ").append(line).append('\n');
        }
        if (differential) {
            Matcher m = DECL_PATTERN.matcher(snippet);
            while (m.find()) {
                String var = m.group(1);
                sb.append("    System.out.println(\"").append(var).append("=\" + ").append(var).append(");\n");
            }
        } else if (targetVar != null && !targetVar.isBlank()) {
            sb.append("    System.out.println(\"").append(targetVar).append("=\" + ").append(targetVar).append(");\n");
        }
        sb.append("  }\n}\n");
        return sb.toString();
    }
}
