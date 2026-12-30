package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import rkcc.compiler.codegen.NativeTestPreconditions;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticCode;
import rkcc.compiler.ir.OptimizationLevel;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;

/**
 * Verifies newly integrated PR #11 control-flow, boolean, relational, short-circuit, loop,
 * break/continue, increment/decrement, and SourceSpan diagnostics under Default -O0 and -O1
 * against javac/JVM reference execution, and asserts explicit rejection under TAC backend.
 */
final class IntegratedControlFlowDifferentialTest {

    private record ControlFlowCase(String name, String source, List<String> vars) {}

    @TempDir
    Path tempDir;

    @Test
    void controlFlowBooleanAndLoopSemanticsMatchJvmOnDefaultO0AndO1() throws Exception {
        List<ControlFlowCase> cases = List.of(
                new ControlFlowCase("boolean_rel_precedence_shortcircuit.java", """
                        boolean a = true;
                        boolean b = false;
                        int x = 10;
                        int z = 0;
                        boolean andSc = (z != 0) && ((x / z) > 1);
                        boolean orSc = (z == 0) || ((x / z) > 1);
                        boolean prec = b || a && (x >= 10) && !(x < 5);
                        int flag = prec ? 1 : 0;
                        """, null),
                new ControlFlowCase("boolean_and_comparisons.java", """
                        boolean t = true;
                        boolean f = false;
                        int p = 10;
                        int z = 0;
                        boolean andSafe = (z != 0) && ((p / z) > 1);
                        boolean orSafe = (z == 0) || ((p / z) > 1);
                        boolean prec = f || t && (p >= 10) && !(p < 5);
                        boolean eq = (10 == 10) && (10 != 9) && (5 <= 5) && (7 > 3);
                        """, List.of("t", "f", "p", "z", "andSafe", "orSafe", "prec", "eq")),
                new ControlFlowCase("nested_if_else.java", """
                        int score = 78;
                        int grade = 0;
                        if (score >= 90) {
                            grade = 4;
                        } else if (score >= 80) {
                            grade = 3;
                        } else {
                            if (score >= 70 && score < 80) {
                                grade = 2;
                            } else {
                                grade = 1;
                            }
                        }
                        """, List.of("score", "grade")),
                new ControlFlowCase("while_for_nested_break_continue.java", """
                        int w = 0;
                        int sumWhile = 0;
                        while (w < 6) {
                            w++;
                            if (w == 3) {
                                continue;
                            }
                            if (w == 5) {
                                break;
                            }
                            sumWhile = sumWhile + w;
                        }
                        int nested = 0;
                        for (int i = 0; i < 4; i++) {
                            for (int j = 0; j < 4; j++) {
                                if (j == 2) {
                                    break;
                                }
                                nested++;
                            }
                        }
                        """, List.of("w", "sumWhile", "nested")),
                new ControlFlowCase("prefix_postfix_updates.java", """
                        int a = 5;
                        a++;
                        ++a;
                        a--;
                        --a;
                        int b = 10;
                        ++b;
                        b++;
                        --b;
                        """, List.of("a", "b"))
        );

        // Keep only cases whose vars list is non-null (first draft ternary skipped because ternary is out of scope)
        List<ControlFlowCase> activeCases = cases.stream().filter(c -> c.vars() != null).toList();

        ToolchainAvailability toolchain = CachedToolchainDetector.shared().get();
        boolean runNative = toolchain.available();
        if (NativeTestPreconditions.isStrictMode()) {
            assertTrue(runNative, "Strict native CI requires nasm + ld/gcc: " + toolchain.summary());
        }
        NativeExecutionService nativeExec = runNative ? new NativeExecutionService() : null;

        CompilationCache cache = new CompilationCache();
        CompilerPipeline pipeline = new CompilerPipeline(cache);

        for (ControlFlowCase c : activeCases) {
            String jvmExpected = runNative ? runJvmReference(c.source(), c.vars()) : null;
            for (OptimizationLevel opt : List.of(OptimizationLevel.NONE, OptimizationLevel.STANDARD)) {
                CompilationRequest req = new CompilationRequest(
                        c.name(), c.source(), true, X86AssemblyGenerator.TARGET_NAME, opt, false);
                CompilationResult miss = pipeline.compile(req);
                CompilationResult hit = pipeline.compile(req);

                assertTrue(miss.success(), c.name() + " (" + opt + ") failed: " + miss.formatDiagnostics(c.source()));
                assertTrue(miss.tacProgram().isEmpty(), "Control flow must bypass straight-line TAC");
                assertEquals(CacheStatus.MISS, miss.accelerationMetrics().orElseThrow().cacheStatus());
                assertEquals(CacheStatus.HIT, hit.accelerationMetrics().orElseThrow().cacheStatus());

                CompilationMetrics m = miss.accelerationMetrics().orElseThrow();
                assertEquals(CompilationMetrics.NOT_MEASURED, m.tacGenNanos(), "Unexecuted TAC stage must not report time");
                assertEquals(CompilationMetrics.NOT_MEASURED, m.cfgGenNanos(), "Unexecuted CFG stage must not report time");
                assertEquals(CompilationMetrics.NOT_MEASURED, m.depGraphNanos(), "Unexecuted DepGraph stage must not report time");

                if (runNative) {
                    AssemblyExecutionResult execRes = nativeExec.execute(
                            new AssemblyExecutionRequest(c.name().replace('.', '_') + "_" + opt.name(),
                                    hit.assembly().orElseThrow()));
                    assertTrue(execRes.succeededZeroExit(),
                            c.name() + " (" + opt + ") native err: " + execRes.stderr());
                    assertEquals(jvmExpected, normalizeNewlines(execRes.stdout()),
                            c.name() + " (" + opt + ") native stdout mismatch vs JVM");
                }
            }

            // Explicit TAC request on control flow must return a structured IR_GENERATION diagnostic
            CompilationResult tacRejected = pipeline.compile(new CompilationRequest(
                    c.name(), c.source(), true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, true));
            assertFalse(tacRejected.success(), c.name() + " should fail cleanly under --tac-codegen");
            assertEquals(CompilationStage.IR_GENERATION, tacRejected.failedStage().orElseThrow());
            assertEquals(DiagnosticCode.GEN_UNSUPPORTED_OPERATION, tacRejected.diagnostics().get(0).code());
        }
    }

    @Test
    void preservesSourceSpanDiagnosticsAcrossPipeline() {
        CompilerPipeline pipeline = new CompilerPipeline();
        CompilerStageJsonExporter exporter = new CompilerStageJsonExporter();

        CompilationResult lexRes = pipeline.compile("LexSpan.java", "int x = 10 @ 20;\n");
        assertFalse(lexRes.success());
        Diagnostic lexDiag = lexRes.diagnostics().get(0);
        assertEquals(DiagnosticCode.LEX_UNEXPECTED_CHARACTER, lexDiag.code());
        assertTrue(lexDiag.span().isPresent(), "Lexical SourceSpan must be preserved");
        assertTrue(exporter.toJson(lexRes).contains("\"span\": {"));

        CompilationResult synRes = pipeline.compile("SynSpan.java", "if (true) int scoped = 1;\n");
        assertFalse(synRes.success());
        Diagnostic synDiag = synRes.diagnostics().get(0);
        assertTrue(synDiag.location().isPresent());
        assertTrue(synDiag.span().isPresent(), "Syntax SourceSpan must be preserved");
    }

    private String runJvmReference(String rkccSource, List<String> vars) throws Exception {
        Path refDir = Files.createTempDirectory(tempDir, "cf-jvm-ref-");
        StringBuilder javaSrc = new StringBuilder();
        javaSrc.append("public class RefCfProg {\n");
        javaSrc.append("  public static void main(String[] args) {\n");
        for (String line : rkccSource.split("\\R")) {
            javaSrc.append("    ").append(line).append("\n");
        }
        for (String v : vars) {
            if (isBooleanVar(rkccSource, v)) {
                javaSrc.append("    System.out.println(\"").append(v).append("=\" + (").append(v).append(" ? 1 : 0));\n");
            } else {
                javaSrc.append("    System.out.println(\"").append(v).append("=\" + ").append(v).append(");\n");
            }
        }
        javaSrc.append("  }\n}\n");

        Path srcFile = refDir.resolve("RefCfProg.java");
        Files.writeString(srcFile, javaSrc.toString());
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        int rc = javac.run(null, null, null, "-d", refDir.toString(), srcFile.toString());
        assertEquals(0, rc, "javac reference compile failed");

        Process proc = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", refDir.toString(), "RefCfProg")
                .redirectErrorStream(true)
                .start();
        String out = new String(proc.getInputStream().readAllBytes());
        assertEquals(0, proc.waitFor(), out);
        return normalizeNewlines(out);
    }

    private static boolean isBooleanVar(String src, String name) {
        return Pattern.compile("\\bboolean\\s+" + Pattern.quote(name) + "\\b").matcher(src).find();
    }

    private static String normalizeNewlines(String s) {
        return s.replace("\r\n", "\n");
    }
}
