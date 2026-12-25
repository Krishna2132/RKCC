package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category A — Deterministic integer arithmetic differential verification across
 * {@code DEFAULT_O0}, {@code DEFAULT_O1}, {@code TAC_O0}, and {@code TAC_O1}.
 */
class IntegerArithmeticDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "INT-001",
                        "int a = 15;\nint b = 27;\nint sum = a + b;\nint diff = a - b;\nint prod = a * b;\n",
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"),
                                OutputVar.ofInt("sum"), OutputVar.ofInt("diff"), OutputVar.ofInt("prod"))),
                DifferentialTestCase.standard(
                        "INT-002",
                        "int neg = -42;\nint pos = 19;\nint add = neg + pos;\nint sub = neg - pos;\nint mul = neg * pos;\n",
                        List.of(OutputVar.ofInt("neg"), OutputVar.ofInt("pos"),
                                OutputVar.ofInt("add"), OutputVar.ofInt("sub"), OutputVar.ofInt("mul"))),
                DifferentialTestCase.standard(
                        "INT-003",
                        "int zero = 0;\nint x = 12345;\nint a = x + zero;\nint b = zero - x;\nint c = x * zero;\n",
                        List.of(OutputVar.ofInt("zero"), OutputVar.ofInt("x"),
                                OutputVar.ofInt("a"), OutputVar.ofInt("b"), OutputVar.ofInt("c"))),
                DifferentialTestCase.standard(
                        "INT-004",
                        "int prec = 2 + 3 * 4 - 5 * 6 + 7;\nint assoc = 100 - 20 - 30 - 5;\n",
                        List.of(OutputVar.ofInt("prec"), OutputVar.ofInt("assoc"))),
                DifferentialTestCase.standard(
                        "INT-005",
                        """
                        int a = 7;
                        int b = -3;
                        int c = 11;
                        int nested = ((a + b) * (c - a)) - ((b * -2) + (a - c));
                        """,
                        List.of(OutputVar.ofInt("nested"))),
                DifferentialTestCase.standard(
                        "INT-006",
                        """
                        int x = 42;
                        int u1 = -x;
                        int u2 = +x;
                        int u3 = -(-x);
                        int u4 = -(-(-x));
                        int lit = -(10 + 5) + +(-3);
                        """,
                        List.of(OutputVar.ofInt("u1"), OutputVar.ofInt("u2"),
                                OutputVar.ofInt("u3"), OutputVar.ofInt("u4"), OutputVar.ofInt("lit"))),
                DifferentialTestCase.standard(
                        "INT-007",
                        """
                        int min = -2147483648;
                        int max = 2147483647;
                        int sumBound = max + min;
                        long lMin = -9223372036854775808L;
                        long lMax = 9223372036854775807L;
                        long lSum = lMax + lMin;
                        """,
                        List.of(OutputVar.ofInt("min"), OutputVar.ofInt("max"), OutputVar.ofInt("sumBound"),
                                OutputVar.ofLong("lMin"), OutputVar.ofLong("lMax"), OutputVar.ofLong("lSum"))),
                DifferentialTestCase.standard(
                        "INT-008",
                        """
                        int deep = 1 + (2 + (3 + (4 + (5 + (6 + (7 + (8 + (9 + (10 + (11 + 12))))))))));
                        long deepLong = 10000000000L * 3L - 5000000000L + 7L;
                        """,
                        List.of(OutputVar.ofInt("deep"), OutputVar.ofLong("deepLong"))),
                DifferentialTestCase.standard(
                        "INT-009",
                        """
                        int hex = 0x7F_FF;
                        int bin = 0b1010_0101;
                        int negLit = -0x10;
                        long bigHex = 0x1_0000_0000L + hex - bin + negLit;
                        """,
                        List.of(OutputVar.ofInt("hex"), OutputVar.ofInt("bin"),
                                OutputVar.ofInt("negLit"), OutputVar.ofLong("bigHex"))),
                DifferentialTestCase.standard(
                        "INT-010",
                        """
                        int x = 9;
                        int y = -4;
                        int z = 6;
                        int step1 = x * y - z;
                        int step2 = step1 + x * (z - y);
                        x = step2 - 10;
                        int step3 = x * 3 + y * z;
                        """,
                        List.of(OutputVar.ofInt("x"), OutputVar.ofInt("step1"),
                                OutputVar.ofInt("step2"), OutputVar.ofInt("step3"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesIntegerArithmeticFourWay(DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category A: Integer Arithmetic", testCase, tempDir);
    }
}
