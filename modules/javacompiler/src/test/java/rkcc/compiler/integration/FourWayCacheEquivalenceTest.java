package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.cache.CachedToolchainDetector;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.ir.OptimizationLevel;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

/**
 * Verifies cache-disabled, cold-miss, warm-hit, invalidation, and clear behavior across all
 * four supported compiler configurations (DEFAULT_O0, DEFAULT_O1, TAC_O0, TAC_O1), comparing
 * generated native outputs against javac/JVM reference executions when Linux ELF64 execution
 * is available.
 */
class FourWayCacheEquivalenceTest {

    private record ConfigSpec(String label, OptimizationLevel opt, boolean useTac) {}

    private static final List<ConfigSpec> CONFIGS = List.of(
            new ConfigSpec("DEFAULT_O0", OptimizationLevel.NONE, false),
            new ConfigSpec("DEFAULT_O1", OptimizationLevel.STANDARD, false),
            new ConfigSpec("TAC_O0", OptimizationLevel.NONE, true),
            new ConfigSpec("TAC_O1", OptimizationLevel.STANDARD, true)
    );

    @TempDir
    Path tempDir;

    @Test
    void fourWayConfigurationsPreserveExactSemanticEquivalenceAcrossCacheStates() throws Exception {
        record Workload(String name, String source, List<String> vars) {}
        List<Workload> workloads = List.of(
                new Workload("arithmetic_reassign.java", """
                        int a = 10;
                        a = a + 5;
                        int b = (a * 3) - 7;
                        b = b + 2;
                        """, List.of("a", "b")),
                new Workload("int_overflow_underflow.java", """
                        int max = 2147483647;
                        int ov = max + 1;
                        int min = -2147483648;
                        int un = min - 1;
                        """, List.of("max", "ov", "min", "un")),
                new Workload("signed_div_rem_min_value.java", """
                        int m = -2147483648;
                        int neg = -1;
                        int q = m / neg;
                        int r = m % neg;
                        int s = -17 / 5;
                        int sr = -17 % 5;
                        """, List.of("m", "neg", "q", "r", "s", "sr")),
                new Workload("fp_signed_zero_nan_inf.java", """
                        double pos = 1.0 / 0.0;
                        double neg = -1.0 / 0.0;
                        double nan = 0.0 / 0.0;
                        double sz = -0.0;
                        double pz = 0.0;
                        """, List.of("pos", "neg", "nan", "sz", "pz")),
                new Workload("numeric_conversions.java", """
                        long big = 50000L;
                        int i = (int) big;
                        byte b = (byte) 300;
                        double d = (double) i / 4;
                        float f = (float) 1.5 + 2.5f;
                        """, List.of("big", "i", "b", "d", "f"))
        );

        ToolchainAvailability toolchain = CachedToolchainDetector.shared().get();
        boolean runNative = toolchain.available();
        if (isStrictNativeMode()) {
            assertTrue(runNative, "Strict native CI requires nasm + ld/gcc: " + toolchain.summary());
        }

        NativeExecutionService nativeExec = runNative ? new NativeExecutionService() : null;

        for (Workload w : workloads) {
            String jvmExpected = runNative ? runJvmReference(w.source(), w.vars()) : null;
            CompilationCache cache = new CompilationCache();
            CompilerPipeline plain = new CompilerPipeline();
            CompilerPipeline cached = new CompilerPipeline(cache);

            String[] cachedOutputs = new String[CONFIGS.size()];
            for (int c = 0; c < CONFIGS.size(); c++) {
                ConfigSpec cfg = CONFIGS.get(c);
                CompilationRequest req = new CompilationRequest(
                        w.name(), w.source(), true, X86AssemblyGenerator.TARGET_NAME, cfg.opt(), cfg.useTac());

                CompilationResult uncached = plain.compile(req);
                CompilationResult miss = cached.compile(req);
                CompilationResult hit = cached.compile(req);

                assertTrue(uncached.success(), w.name() + " " + cfg.label() + " compile failed");
                assertEquals(CacheStatus.NOT_USED, uncached.accelerationMetrics().orElseThrow().cacheStatus());
                assertEquals(CacheStatus.MISS, miss.accelerationMetrics().orElseThrow().cacheStatus(), w.name() + " " + cfg.label());
                assertEquals(CacheStatus.HIT, hit.accelerationMetrics().orElseThrow().cacheStatus(), w.name() + " " + cfg.label());

                CompilationAssertions.assertSameOutput(uncached, miss, w.name() + " " + cfg.label() + " miss");
                assertEquals(miss, hit, w.name() + " " + cfg.label() + " hit");

                CompilationMetrics hitMetrics = hit.accelerationMetrics().orElseThrow();
                assertTrue(hitMetrics.stageNanos().isEmpty(), "Cache hit must not report executed stages");
                assertTrue(hitMetrics.originalTotalNanos() > 0, "Cache hit must preserve originalTotalNanos");

                if (runNative) {
                    AssemblyExecutionResult execRes = nativeExec.execute(
                            new AssemblyExecutionRequest(w.name().replace('.', '_') + "_" + cfg.label(), hit.assembly().orElseThrow()));
                    assertTrue(execRes.succeededZeroExit(), w.name() + " " + cfg.label() + " native err: " + execRes.stderr());
                    assertNativeMatchesJvm(w.source(), jvmExpected, normalizeNewlines(execRes.stdout()),
                            w.name() + " " + cfg.label());
                    cachedOutputs[c] = execRes.stdout();
                }
            }

            assertEquals(CONFIGS.size(), cache.size(), w.name() + " must store 4 distinct config entries");
            if (runNative) {
                for (int c = 1; c < CONFIGS.size(); c++) {
                    assertEquals(cachedOutputs[0], cachedOutputs[c],
                            w.name() + " cross-backend/opt native output must match between DEFAULT_O0 and " + CONFIGS.get(c).label());
                }
            }

            // Source modification invalidates, source reversion hits, clear forces fresh MISS
            String modifiedSource = w.source() + "\nint extra = 99;";
            CompilationRequest baseReq = new CompilationRequest(
                    w.name(), w.source(), true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true);
            CompilationRequest modReq = new CompilationRequest(
                    w.name(), modifiedSource, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.STANDARD, true);
            CompilationResult modRes = cached.compile(modReq);
            assertEquals(CacheStatus.MISS, modRes.accelerationMetrics().orElseThrow().cacheStatus());
            assertNotEquals(cached.compile(baseReq).assembly().orElseThrow(), modRes.assembly().orElseThrow());
            assertEquals(CacheStatus.HIT, cached.compile(baseReq).accelerationMetrics().orElseThrow().cacheStatus());

            cache.clear();
            assertEquals(0, cache.size());
            CompilationResult afterClear = cached.compile(baseReq);
            assertEquals(CacheStatus.MISS, afterClear.accelerationMetrics().orElseThrow().cacheStatus());
            CompilationAssertions.assertSameOutput(plain.compile(baseReq), afterClear, w.name() + " after clear");
        }
    }

    @Test
    void runtimeDivisionByZeroTrapsConsistentlyAcrossFourConfigurationsAndCache() {
        String divZeroSource = """
                int x = 10;
                int z = 0;
                int y = x / z;
                """;
        ToolchainAvailability toolchain = CachedToolchainDetector.shared().get();
        boolean runNative = toolchain.available();
        if (isStrictNativeMode()) {
            assertTrue(runNative, "Strict native CI requires nasm + ld/gcc: " + toolchain.summary());
        }
        NativeExecutionService nativeExec = runNative ? new NativeExecutionService() : null;
        CompilationCache cache = new CompilationCache();
        CompilerPipeline pipeline = new CompilerPipeline(cache);

        for (ConfigSpec cfg : CONFIGS) {
            CompilationRequest req = new CompilationRequest(
                    "DivZero.java", divZeroSource, true, X86AssemblyGenerator.TARGET_NAME, cfg.opt(), cfg.useTac());
            CompilationResult miss = pipeline.compile(req);
            CompilationResult hit = pipeline.compile(req);
            assertTrue(miss.success(), cfg.label());
            assertEquals(CacheStatus.MISS, miss.accelerationMetrics().orElseThrow().cacheStatus());
            assertEquals(CacheStatus.HIT, hit.accelerationMetrics().orElseThrow().cacheStatus());
            assertEquals(miss, hit);

            if (runNative) {
                AssemblyExecutionResult execRes = nativeExec.execute(
                        new AssemblyExecutionRequest("divzero_" + cfg.label(), hit.assembly().orElseThrow()));
                assertFalse(execRes.succeededZeroExit(), cfg.label() + " division by zero must trap cleanly");
            }
        }
        assertEquals(CONFIGS.size(), cache.size());
    }

    private String runJvmReference(String rkccSource, List<String> vars) throws Exception {
        Path refDir = Files.createTempDirectory(tempDir, "jvm-ref-");
        StringBuilder javaSrc = new StringBuilder();
        javaSrc.append("public class RefProg {\n");
        javaSrc.append("  private static String fmtD(double v) {\n");
        javaSrc.append("    if (Double.isNaN(v)) return \"NaN\";\n");
        javaSrc.append("    if (Double.isInfinite(v)) return v > 0 ? \"Infinity\" : \"-Infinity\";\n");
        javaSrc.append("    if (v == 0.0) return Double.doubleToRawLongBits(v) < 0 ? \"-0.0\" : \"0.0\";\n");
        javaSrc.append("    return Double.toString(v);\n");
        javaSrc.append("  }\n");
        javaSrc.append("  private static String fmtF(float v) {\n");
        javaSrc.append("    if (Float.isNaN(v)) return \"NaN\";\n");
        javaSrc.append("    if (Float.isInfinite(v)) return v > 0 ? \"Infinity\" : \"-Infinity\";\n");
        javaSrc.append("    if (v == 0.0f) return Float.floatToRawIntBits(v) < 0 ? \"-0.0\" : \"0.0\";\n");
        javaSrc.append("    return Float.toString(v);\n");
        javaSrc.append("  }\n");
        javaSrc.append("  public static void main(String[] args) {\n");
        for (String line : rkccSource.split("\\R")) {
            javaSrc.append("    ").append(line).append("\n");
        }
        for (String v : vars) {
            if (isFloatVar(rkccSource, v)) {
                javaSrc.append("    System.out.println(\"").append(v).append("=\" + fmtF(").append(v).append("));\n");
            } else if (isDoubleVar(rkccSource, v)) {
                javaSrc.append("    System.out.println(\"").append(v).append("=\" + fmtD(").append(v).append("));\n");
            } else {
                javaSrc.append("    System.out.println(\"").append(v).append("=\" + ").append(v).append(");\n");
            }
        }
        javaSrc.append("  }\n}\n");

        Path srcFile = refDir.resolve("RefProg.java");
        Files.writeString(srcFile, javaSrc.toString());
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        int rc = javac.run(null, null, null, "-d", refDir.toString(), srcFile.toString());
        assertEquals(0, rc, "javac reference compile failed");

        Process proc = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", refDir.toString(), "RefProg")
                .redirectErrorStream(true)
                .start();
        String out = new String(proc.getInputStream().readAllBytes());
        assertEquals(0, proc.waitFor(), out);
        return normalizeNewlines(out);
    }

    @Test
    void exactTypedFloatingComparatorRejectsDiscrepanciesAndPreservesSignedZero() {
        String source = """
                float f = 4.0f;
                double d = 12500.0;
                double tiny = 1e-12;
                double sz = -0.0;
                """;

        // Equivalent decimal notation for integral float/double values must match exactly by typed IEEE-754 bits
        assertNativeMatchesJvm(
                source,
                "f=4.0\nd=12500.0\ntiny=1.0E-12\nsz=-0.0\n",
                "f=4\nd=12500\ntiny=1e-12\nsz=-0.0\n",
                "exact-format");

        // Signed zero mismatch must fail
        assertThrows(AssertionError.class, () -> assertNativeMatchesJvm(
                source,
                "f=4.0\nd=12500.0\ntiny=1.0E-12\nsz=-0.0\n",
                "f=4\nd=12500\ntiny=1e-12\nsz=0.0\n",
                "signed-zero-mismatch"));

        // Near-zero mismatch previously masked by 1e-9 floor must fail
        assertThrows(AssertionError.class, () -> assertNativeMatchesJvm(
                source,
                "f=4.0\nd=12500.0\ntiny=1.0E-12\nsz=-0.0\n",
                "f=4\nd=12500\ntiny=0.0\nsz=-0.0\n",
                "near-zero-mismatch"));

        // Small relative rounding discrepancy (1e-7) previously masked by 1e-6 relative tolerance must fail
        assertThrows(AssertionError.class, () -> assertNativeMatchesJvm(
                source,
                "f=4.0\nd=1.0000001\ntiny=1.0E-12\nsz=-0.0\n",
                "f=4\nd=1.0\ntiny=1e-12\nsz=-0.0\n",
                "rounding-mismatch"));
    }

    static void assertNativeMatchesJvm(String source, String jvmOut, String nativeOut, String label) {
        String[] jvmLines = jvmOut.trim().split("\n");
        String[] nativeLines = nativeOut.trim().split("\n");
        assertEquals(jvmLines.length, nativeLines.length, label + " line count mismatch:\nJVM:\n" + jvmOut + "\nNative:\n" + nativeOut);
        for (int i = 0; i < jvmLines.length; i++) {
            String jLine = jvmLines[i];
            String nLine = nativeLines[i];
            int eq = jLine.indexOf('=');
            assertTrue(eq > 0 && nLine.startsWith(jLine.substring(0, eq + 1)),
                    label + " key mismatch at line " + (i + 1) + ": expected " + jLine + ", got " + nLine);
            String varName = jLine.substring(0, eq);
            String jVal = jLine.substring(eq + 1);
            String nVal = nLine.substring(eq + 1);
            if (isFloatVar(source, varName)) {
                if (isSpecialFloatingLiteral(jVal) || isSpecialFloatingLiteral(nVal)) {
                    assertEquals(jVal, nVal, label + " float special mismatch for " + varName);
                } else {
                    float jFloat = Float.parseFloat(jVal);
                    float nFloat = Float.parseFloat(nVal);
                    assertEquals(Float.floatToRawIntBits(jFloat), Float.floatToRawIntBits(nFloat),
                            label + " exact float bit mismatch for " + varName + " (jvm=" + jVal + ", native=" + nVal + ")");
                }
            } else if (isDoubleVar(source, varName)) {
                if (isSpecialFloatingLiteral(jVal) || isSpecialFloatingLiteral(nVal)) {
                    assertEquals(jVal, nVal, label + " double special mismatch for " + varName);
                } else {
                    double jDouble = Double.parseDouble(jVal);
                    double nDouble = Double.parseDouble(nVal);
                    assertEquals(Double.doubleToRawLongBits(jDouble), Double.doubleToRawLongBits(nDouble),
                            label + " exact double bit mismatch for " + varName + " (jvm=" + jVal + ", native=" + nVal + ")");
                }
            } else {
                assertEquals(jVal, nVal, label + " integer value mismatch for " + varName);
            }
        }
    }

    private static boolean isSpecialFloatingLiteral(String raw) {
        return "-0.0".equals(raw) || "0.0".equals(raw) || "NaN".equals(raw)
                || "Infinity".equals(raw) || "-Infinity".equals(raw);
    }

    private static boolean isStrictNativeMode() {
        return "true".equalsIgnoreCase(System.getProperty("rkcc.native.required"))
                || "true".equalsIgnoreCase(System.getenv("RKCC_NATIVE_REQUIRED"));
    }

    private static boolean isFloatVar(String source, String name) {
        return Pattern.compile("(?m)^\\s*float\\s+" + Pattern.quote(name) + "\\b").matcher(source).find();
    }

    private static boolean isDoubleVar(String source, String name) {
        return Pattern.compile("(?m)^\\s*double\\s+" + Pattern.quote(name) + "\\b").matcher(source).find();
    }

    private static String normalizeNewlines(String s) {
        return s.replace("\r\n", "\n");
    }
}
