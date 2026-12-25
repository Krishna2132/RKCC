package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category B — Integer and sub-word overflow, underflow, and Java wraparound semantics.
 */
class IntegerOverflowDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "OVF-001",
                        """
                        int cWrap = 2147483647 + 1;
                        int x = 2147483647;
                        int y = 1;
                        int rWrap = x + y;
                        int addTwo = x + 2;
                        """,
                        List.of(OutputVar.ofInt("cWrap"), OutputVar.ofInt("rWrap"), OutputVar.ofInt("addTwo"))),
                DifferentialTestCase.standard(
                        "OVF-002",
                        """
                        int cUnder = -2147483648 - 1;
                        int x = -2147483648;
                        int y = 1;
                        int rUnder = x - y;
                        int subTwo = x - 2;
                        """,
                        List.of(OutputVar.ofInt("cUnder"), OutputVar.ofInt("rUnder"), OutputVar.ofInt("subTwo"))),
                DifferentialTestCase.standard(
                        "OVF-003",
                        """
                        int cMul = 100000 * 100000;
                        int a = 65536;
                        int b = 65536;
                        int rMul = a * b;
                        int negMul = -2147483648 * 3;
                        """,
                        List.of(OutputVar.ofInt("cMul"), OutputVar.ofInt("rMul"), OutputVar.ofInt("negMul"))),
                DifferentialTestCase.standard(
                        "OVF-004",
                        """
                        int min = -2147483648;
                        int negMin = -min;
                        int doubleNeg = -(-min);
                        int litNegMin = -(-2147483648);
                        """,
                        List.of(OutputVar.ofInt("min"), OutputVar.ofInt("negMin"),
                                OutputVar.ofInt("doubleNeg"), OutputVar.ofInt("litNegMin"))),
                DifferentialTestCase.standard(
                        "OVF-005",
                        """
                        long lMaxPlus = 9223372036854775807L + 1L;
                        long lMinMinus = -9223372036854775808L - 1L;
                        long a = 9223372036854775807L;
                        long b = -9223372036854775808L;
                        long negLMin = -b;
                        long lMulOver = 3037000500L * 3037000500L;
                        """,
                        List.of(OutputVar.ofLong("lMaxPlus"), OutputVar.ofLong("lMinMinus"),
                                OutputVar.ofLong("negLMin"), OutputVar.ofLong("lMulOver"))),
                DifferentialTestCase.standard(
                        "OVF-006",
                        """
                        byte b = 127;
                        byte bWrap = (byte) (b + 1);
                        byte bUnder = (byte) (-128 - 1);
                        byte bFromBig = (byte) 1000;
                        byte bFromNeg = (byte) -1000;
                        """,
                        List.of(OutputVar.ofByte("bWrap"), OutputVar.ofByte("bUnder"),
                                OutputVar.ofByte("bFromBig"), OutputVar.ofByte("bFromNeg"))),
                DifferentialTestCase.standard(
                        "OVF-007",
                        """
                        short s = 32767;
                        short sWrap = (short) (s + 1);
                        short sUnder = (short) (-32768 - 1);
                        short sFromInt = (short) 100000;
                        short sFromLong = (short) -5000000000L;
                        """,
                        List.of(OutputVar.ofShort("sWrap"), OutputVar.ofShort("sUnder"),
                                OutputVar.ofShort("sFromInt"), OutputVar.ofShort("sFromLong"))),
                DifferentialTestCase.standard(
                        "OVF-008",
                        """
                        char cZero = '\\0';
                        char cUnder = (char) (cZero - 1);
                        char cMax = '\\uffff';
                        char cWrap = (char) (cMax + 2);
                        char cFromNeg = (char) -65;
                        """,
                        List.of(OutputVar.ofChar("cUnder"), OutputVar.ofChar("cWrap"), OutputVar.ofChar("cFromNeg"))),
                DifferentialTestCase.standard(
                        "OVF-009",
                        """
                        int x = 2000000000;
                        int y = 2000000000;
                        int z = (x + y) - 2000000000;
                        long lz = (long) x + (long) y;
                        """,
                        List.of(OutputVar.ofInt("z"), OutputVar.ofLong("lz"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesIntegerOverflowFourWay(DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category B: Integer Overflow", testCase, tempDir);
    }
}
