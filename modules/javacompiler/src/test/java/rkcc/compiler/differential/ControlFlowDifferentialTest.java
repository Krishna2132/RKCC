package rkcc.compiler.differential;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;
import rkcc.compiler.integration.CompilationResult;

/**
 * Category H — Trap-preserving evaluation order (4-way), integrated Java boolean/control-flow
 * differential verification (Default -O0/-O1 vs JVM + explicit TAC IR_GENERATION rejection),
 * and clean rejection of still-unsupported Java syntax.
 */
class ControlFlowDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.trapping(
                        "CTRL-001",
                        "int x = 10;\nint z = 0;\nint r = 0 * (x / z);\n",
                        List.of(OutputVar.ofInt("r"))),
                DifferentialTestCase.trapping(
                        "CTRL-002",
                        "int x = 10;\nint z = 0;\nint r = (x / z) - (x / z);\n",
                        List.of(OutputVar.ofInt("r"))),
                DifferentialTestCase.trapping(
                        "CTRL-003",
                        "int x = 10;\nint z = 0;\nint r = (0 & (x / z)) | ((x / z) & 0);\n",
                        List.of(OutputVar.ofInt("r"))),
                DifferentialTestCase.trapping(
                        "CTRL-004",
                        "int x = 10;\nint z = 0;\nint r = (x / z) % 1;\n",
                        List.of(OutputVar.ofInt("r"))),
                DifferentialTestCase.trapping(
                        "CTRL-005",
                        "int ok = 10 / 2;\nint z = 0;\nint boom = ok / z;\n",
                        List.of(OutputVar.ofInt("ok"), OutputVar.ofInt("z"), OutputVar.ofInt("boom"))),
                DifferentialTestCase.standard(
                        "CTRL-006",
                        """
                        int a = 10;
                        int b = a * 2;
                        a = b - 3;
                        int c = a / 5;
                        int d = c + b;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"),
                                OutputVar.ofInt("c"), OutputVar.ofInt("d"))));
    }

    static Stream<DifferentialTestCase> controlFlowCases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "CTRL-CF-001",
                        """
                        boolean t = true;
                        boolean f = false;
                        boolean neg = !f;
                        int x = 12;
                        int z = 0;
                        boolean andSc = (z != 0) && ((x / z) > 1);
                        boolean orSc = (z == 0) || ((x / z) > 1);
                        """,
                        List.of(OutputVar.ofBoolean("t"), OutputVar.ofBoolean("f"),
                                OutputVar.ofBoolean("neg"), OutputVar.ofBoolean("andSc"),
                                OutputVar.ofBoolean("orSc"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-002",
                        """
                        boolean prec = false || true && (10 >= 10) && !(10 < 5);
                        boolean rel = (5 < 6) && (6 <= 6) && (8 > 7) && (8 >= 8) && (9 != 8);
                        """,
                        List.of(OutputVar.ofBoolean("prec"), OutputVar.ofBoolean("rel"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-003",
                        """
                        int score = 76;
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
                        """,
                        List.of(OutputVar.ofInt("score"), OutputVar.ofInt("grade"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-004",
                        """
                        int w = 0;
                        int sumWhile = 0;
                        while (w < 7) {
                            w++;
                            if (w == 2 || w == 4) {
                                continue;
                            }
                            if (w == 6) {
                                break;
                            }
                            sumWhile = sumWhile + w;
                        }
                        """,
                        List.of(OutputVar.ofInt("w"), OutputVar.ofInt("sumWhile"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-005",
                        """
                        int nested = 0;
                        for (int i = 0; i < 4; i++) {
                            for (int j = 0; j < 5; j++) {
                                if (j == 1) {
                                    continue;
                                }
                                if (j == 4) {
                                    break;
                                }
                                nested = nested + 1;
                            }
                        }
                        """,
                        List.of(OutputVar.ofInt("nested"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-006",
                        """
                        int a = 5;
                        a++;
                        ++a;
                        a--;
                        int b = 10;
                        --b;
                        b++;
                        int prePlus = ++a;
                        int postMinus = b--;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"),
                                OutputVar.ofInt("prePlus"), OutputVar.ofInt("postMinus"))),
                DifferentialTestCase.trapping(
                        "CTRL-CF-007",
                        """
                        int denom = 0;
                        boolean guard = true;
                        int result = 1;
                        if (guard && (10 / denom) > 0) {
                            result = 99;
                        }
                        """,
                        List.of(OutputVar.ofInt("result"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesTrapPreservingEvaluationOrderFourWay(DifferentialTestCase testCase, @TempDir Path tempDir)
            throws Exception {
        PhaseCTestSupport.verifySupportedCase(
                "Category H: Evaluation Order & Supported Control Flow", testCase, tempDir);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("controlFlowCases")
    void verifiesBooleanAndControlFlowDefaultBackendsAndRejectsTac(
            DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifyDefaultControlFlowCase(
                "Category H: Boolean & Control Flow (Default -O0/-O1)", testCase, tempDir);
    }

    @Test
    void cleanlyRejectsStillUnsupportedJavaSyntax() {
        List<String> unsupported = List.of(
                "int x = 1; int y = 2; int z = x < y;",
                "int a = 1; a += 2;",
                "do { int k = 1; } while (false);",
                "switch (1) { default: break; }",
                "int[] arr = {1};");
        int idx = 1;
        for (String src : unsupported) {
            CompilationResult res = PhaseCTestSupport.compileUnsupportedOrInvalid("CTRL-UNSUP-" + idx++, src);
            assertFalse(res.success(), () -> "Expected unsupported syntax rejection for: " + src);
            assertTrue(res.assembly().isEmpty());
            assertTrue(res.hasErrors(), () -> "Expected error diagnostic for: " + src);
        }
    }
}
