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
 * Category H — Trap-preserving evaluation order and complete Java boolean, relational,
 * short-circuit, branching, loop, break/continue, and update expression verification (4-way:
 * Default -O0/-O1 and TAC -O0/-O1 vs JVM), plus clean rejection of still-unsupported syntax.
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
                        List.of(OutputVar.ofInt("result"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-008",
                        """
                        boolean a = true;
                        boolean b = false;
                        boolean c = true;
                        boolean eq1 = (a == c);
                        boolean ne1 = (a != b);
                        boolean logic = !(a == b) && ((b != c) || !a);
                        """,
                        List.of(OutputVar.ofBoolean("eq1"), OutputVar.ofBoolean("ne1"),
                                OutputVar.ofBoolean("logic"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-009",
                        """
                        double nanV = 0.0 / 0.0;
                        double nz = -0.0;
                        double pz = 0.0;
                        double infV = 1.0 / 0.0;
                        boolean zEq = (nz == pz);
                        boolean nanEq = (nanV == nanV);
                        boolean nanNe = (nanV != nanV);
                        boolean nanLt = (nanV < 1.0) || (nanV > 1.0) || (nanV <= 0.0) || (nanV >= 0.0);
                        boolean mixedRel = (1.5f < 2.0) && (infV > 1e9) && (5 <= 5.0);
                        """,
                        List.of(OutputVar.ofBoolean("zEq"), OutputVar.ofBoolean("nanEq"),
                                OutputVar.ofBoolean("nanNe"), OutputVar.ofBoolean("nanLt"),
                                OutputVar.ofBoolean("mixedRel"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-010",
                        """
                        int outerSum = 0;
                        for (int i = 0; i < 4; i++) {
                            if (i == 1) {
                                continue;
                            }
                            int k = 0;
                            while (k < 4) {
                                k++;
                                if (k == 2) {
                                    continue;
                                }
                                if (k == 4) {
                                    break;
                                }
                                outerSum = outerSum + i * 10 + k;
                            }
                        }
                        """,
                        List.of(OutputVar.ofInt("outerSum"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-011",
                        """
                        int acc = 0;
                        for (int i = 0; i < 3; i++) {
                            acc = acc + i;
                        }
                        for (int i = 10; i < 12; i++) {
                            acc = acc + i;
                        }
                        int infCount = 0;
                        for (;;) {
                            infCount++;
                            if (infCount >= 3) {
                                break;
                            }
                        }
                        if (acc > 0) {
                            int accShadowed = 999;
                            acc = acc + 1;
                        }
                        """,
                        List.of(OutputVar.ofInt("acc"), OutputVar.ofInt("infCount"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-012",
                        """
                        byte by = 127;
                        byte afterInc = ++by;
                        char ch = 'A';
                        char oldCh = ch++;
                        int c = 3;
                        int condHits = 0;
                        while (c-- > 0) {
                            if (++condHits == 2) {
                                condHits = condHits + 10;
                            }
                        }
                        long lv = 100L;
                        long preL = --lv;
                        """,
                        List.of(OutputVar.ofByte("by"), OutputVar.ofByte("afterInc"),
                                OutputVar.ofChar("ch"), OutputVar.ofChar("oldCh"),
                                OutputVar.ofInt("c"), OutputVar.ofInt("condHits"),
                                OutputVar.ofLong("lv"), OutputVar.ofLong("preL"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-013",
                        """
                        int sum = 0;
                        for (int d = -2; d <= 3; d++) {
                            if (d != 0 && (12 / d) >= 3) {
                                sum = sum + d;
                            }
                        }
                        """,
                        List.of(OutputVar.ofInt("sum"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-014",
                        """
                        int s1 = 1;
                        boolean scOr = (s1++ > 0) || (s1++ > 10);
                        int s2 = 1;
                        boolean scAnd = (s2++ > 5) && (s2++ > 0);
                        """,
                        List.of(OutputVar.ofInt("s1"), OutputVar.ofBoolean("scOr"),
                                OutputVar.ofInt("s2"), OutputVar.ofBoolean("scAnd"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-015",
                        """
                        int sum = 0;
                        for (int i = 0; i < 5; i++) {
                            if (i == 2) {
                                sum = sum + 100;
                                if (true) {
                                    break;
                                }
                                sum = 9999;
                            }
                            sum = sum + i;
                        }
                        """,
                        List.of(OutputVar.ofInt("sum"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-016",
                        """
                        int w = 10;
                        int wCount = 0;
                        while (w < 10) {
                            wCount = wCount + 1;
                            w++;
                        }
                        int fCount = 0;
                        for (int i = 5; i < 5; i++) {
                            fCount = fCount + i;
                        }
                        boolean ran = (wCount > 0) || (fCount > 0);
                        """,
                        List.of(OutputVar.ofInt("wCount"), OutputVar.ofInt("fCount"),
                                OutputVar.ofBoolean("ran"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-017",
                        """
                        int val = 2147483645;
                        for (int step = 0; step < 5; step++) {
                            val = val + 1;
                        }
                        byte bv = 125;
                        for (int k = 0; k < 5; k++) {
                            bv++;
                        }
                        """,
                        List.of(OutputVar.ofInt("val"), OutputVar.ofByte("bv"))),
                DifferentialTestCase.standard(
                        "CTRL-CF-018",
                        """
                        int base = 6;
                        int inv = base * 2 + 1;
                        int dead = 999;
                        int acc = 0;
                        for (int i = 0; i < 4; i++) {
                            int temp = i * 4;
                            if (i % 2 == 0) {
                                acc = acc + inv + temp;
                            } else {
                                acc = acc + (i * 4);
                            }
                        }
                        dead = acc - 1;
                        """,
                        List.of(OutputVar.ofInt("inv"), OutputVar.ofInt("acc"),
                                OutputVar.ofInt("dead"))));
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
    void verifiesBooleanAndControlFlowFourWay(
            DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase(
                "Category H: Boolean & Control Flow (4-Way)", testCase, tempDir);
    }

    @Test
    void cleanlyRejectsStillUnsupportedJavaSyntax() {
        List<String> unsupported = List.of(
                "int x = 1; int y = 2; int z = x < y;",
                "switch (1) { default: break; }",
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
