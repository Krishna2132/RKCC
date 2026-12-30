package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category C — Signed division, remainder, truncation toward zero, {@code MIN_VALUE / -1},
 * and compile/runtime division-by-zero trap verification.
 */
class DivisionRemainderDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "DIV-001",
                        """
                        int ppQ = 17 / 5;   int ppR = 17 % 5;
                        int pnQ = 17 / -5;  int pnR = 17 % -5;
                        int npQ = -17 / 5;  int npR = -17 % 5;
                        int nnQ = -17 / -5; int nnR = -17 % -5;
                        """,
                        List.of(OutputVar.ofInt("ppQ"), OutputVar.ofInt("ppR"),
                                OutputVar.ofInt("pnQ"), OutputVar.ofInt("pnR"),
                                OutputVar.ofInt("npQ"), OutputVar.ofInt("npR"),
                                OutputVar.ofInt("nnQ"), OutputVar.ofInt("nnR"))),
                DifferentialTestCase.standard(
                        "DIV-002",
                        """
                        long a = 5000000007L;
                        long b = 1000000000L;
                        long ppQ = a / b;    long ppR = a % b;
                        long pnQ = a / -b;   long pnR = a % -b;
                        long npQ = -a / b;   long npR = -a % b;
                        long nnQ = -a / -b;  long nnR = -a % -b;
                        """,
                        List.of(OutputVar.ofLong("ppQ"), OutputVar.ofLong("ppR"),
                                OutputVar.ofLong("pnQ"), OutputVar.ofLong("pnR"),
                                OutputVar.ofLong("npQ"), OutputVar.ofLong("npR"),
                                OutputVar.ofLong("nnQ"), OutputVar.ofLong("nnR"))),
                DifferentialTestCase.standard(
                        "DIV-003",
                        """
                        int q1 = 1 / 2;   int q2 = -1 / 2;
                        int q3 = 1 / -2;  int q4 = -1 / -2;
                        int r1 = -3 % 4;  int r2 = 3 % -4;
                        """,
                        List.of(OutputVar.ofInt("q1"), OutputVar.ofInt("q2"),
                                OutputVar.ofInt("q3"), OutputVar.ofInt("q4"),
                                OutputVar.ofInt("r1"), OutputVar.ofInt("r2"))),
                DifferentialTestCase.standard(
                        "DIV-004",
                        """
                        int cMinDiv = -2147483648 / -1;
                        int cMinRem = -2147483648 % -1;
                        int min = -2147483648;
                        int neg = -1;
                        int rMinDiv = min / neg;
                        int rMinRem = min % neg;
                        """,
                        List.of(OutputVar.ofInt("cMinDiv"), OutputVar.ofInt("cMinRem"),
                                OutputVar.ofInt("rMinDiv"), OutputVar.ofInt("rMinRem"))),
                DifferentialTestCase.standard(
                        "DIV-005",
                        """
                        long cMinDiv = -9223372036854775808L / -1L;
                        long cMinRem = -9223372036854775808L % -1L;
                        long lMin = -9223372036854775808L;
                        long lNeg = -1L;
                        long rMinDiv = lMin / lNeg;
                        long rMinRem = lMin % lNeg;
                        """,
                        List.of(OutputVar.ofLong("cMinDiv"), OutputVar.ofLong("cMinRem"),
                                OutputVar.ofLong("rMinDiv"), OutputVar.ofLong("rMinRem"))),
                DifferentialTestCase.trapping(
                        "DIV-006",
                        "int q = 10 / 0;",
                        List.of(OutputVar.ofInt("q"))),
                DifferentialTestCase.trapping(
                        "DIV-007",
                        "int x = 100;\nint z = 5 - 5;\nint q = x / z;",
                        List.of(OutputVar.ofInt("q"))),
                DifferentialTestCase.trapping(
                        "DIV-008",
                        "int x = -42;\nint z = 0;\nint r = x % z;",
                        List.of(OutputVar.ofInt("r"))),
                DifferentialTestCase.trapping(
                        "DIV-009",
                        "long x = 0L;\nlong z = 0L;\nlong q = x / z;",
                        List.of(OutputVar.ofLong("q"))),
                DifferentialTestCase.standard(
                        "DIV-010",
                        """
                        int d = 7;
                        int q1 = 0 / d;
                        int q2 = 0 / -d;
                        int r1 = 0 % d;
                        int r2 = 0 % -d;
                        long lq = 0L / -99L;
                        long lr = 0L % -99L;
                        """,
                        List.of(OutputVar.ofInt("q1"), OutputVar.ofInt("q2"),
                                OutputVar.ofInt("r1"), OutputVar.ofInt("r2"),
                                OutputVar.ofLong("lq"), OutputVar.ofLong("lr"))),
                DifferentialTestCase.standard(
                        "DIV-011",
                        """
                        int a = 100;
                        int b = -3;
                        int c = 7;
                        int nested = ((a / b) % c) + ((-99 % 4) / -2);
                        int chain = (1000 / 7) / -3;
                        """,
                        List.of(OutputVar.ofInt("nested"), OutputVar.ofInt("chain"))),
                DifferentialTestCase.standard(
                        "DIV-012",
                        """
                        byte bMin = -128;
                        byte bNeg = -1;
                        int promotedDiv = bMin / bNeg;
                        int promotedRem = bMin % bNeg;
                        char ch = 'Z';
                        int charDiv = ch / -5;
                        """,
                        List.of(OutputVar.ofInt("promotedDiv"), OutputVar.ofInt("promotedRem"),
                                OutputVar.ofInt("charDiv"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesDivisionAndRemainderFourWay(DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category C: Division and Remainder", testCase, tempDir);
    }
}
