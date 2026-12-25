package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category E — Numeric promotions, widening/narrowing casts, and IEEE 754 to integral
 * saturation followed by sub-word narrowing conversions.
 */
class NumericConversionDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "CAST-001",
                        """
                        byte a = 100;
                        byte b = 50;
                        int promoted = a + b;
                        short s = -30000;
                        int diff = s - a;
                        byte narrowed = (byte) (a + b);
                        """,
                        List.of(OutputVar.ofInt("promoted"), OutputVar.ofInt("diff"),
                                OutputVar.ofByte("narrowed"))),
                DifferentialTestCase.standard(
                        "CAST-002",
                        """
                        char c1 = 'A';
                        char c2 = 'Z';
                        int diff = c2 - c1;
                        char lower = (char) (c1 + 32);
                        int negPromote = +c1;
                        """,
                        List.of(OutputVar.ofInt("diff"), OutputVar.ofChar("lower"), OutputVar.ofInt("negPromote"))),
                DifferentialTestCase.standard(
                        "CAST-003",
                        """
                        int i = -1;
                        long l = i + 5000000000L;
                        int back = (int) l;
                        long signExt = i;
                        """,
                        List.of(OutputVar.ofLong("l"), OutputVar.ofInt("back"), OutputVar.ofLong("signExt"))),
                DifferentialTestCase.rawBits(
                        "CAST-004",
                        """
                        int exact24 = 16777216;
                        int roundOdd = 16777217;
                        float fFrom24 = exact24;
                        float fFromOdd = roundOdd;
                        long lPrecision = 9007199254740993L;
                        double dFromLong = lPrecision;
                        float mixedSum = roundOdd + 1.0f;
                        """,
                        List.of(OutputVar.ofFloat("fFrom24"), OutputVar.ofFloat("fFromOdd"),
                                OutputVar.ofDouble("dFromLong"), OutputVar.ofFloat("mixedSum"))),
                DifferentialTestCase.rawBits(
                        "CAST-005",
                        """
                        double big = 1.0e40;
                        float fOver = (float) big;
                        double backInf = fOver;
                        float fnz = -0.0f;
                        double dnz = fnz;
                        double dNegZero = -0.0;
                        float fnz2 = (float) dNegZero;
                        """,
                        List.of(OutputVar.ofFloat("fOver"), OutputVar.ofDouble("backInf"),
                                OutputVar.ofDouble("dnz"), OutputVar.ofFloat("fnz2"))),
                DifferentialTestCase.standard(
                        "CAST-006",
                        """
                        double pInf = 1.0 / 0.0;
                        double nInf = -1.0 / 0.0;
                        double nan = 0.0 / 0.0;
                        int iPInf = (int) pInf;
                        int iNInf = (int) nInf;
                        int iNan = (int) nan;
                        long lPInf = (long) pInf;
                        long lNInf = (long) nInf;
                        long lNan = (long) nan;
                        """,
                        List.of(OutputVar.ofInt("iPInf"), OutputVar.ofInt("iNInf"), OutputVar.ofInt("iNan"),
                                OutputVar.ofLong("lPInf"), OutputVar.ofLong("lNInf"), OutputVar.ofLong("lNan"))),
                DifferentialTestCase.standard(
                        "CAST-007",
                        """
                        double pInf = 1.0 / 0.0;
                        double nInf = -1.0 / 0.0;
                        double nan = 0.0 / 0.0;
                        byte bPInf = (byte) pInf;
                        short sPInf = (short) pInf;
                        char cPInf = (char) pInf;
                        byte bNInf = (byte) nInf;
                        short sNInf = (short) nInf;
                        char cNInf = (char) nInf;
                        byte bNan = (byte) nan;
                        short sNan = (short) nan;
                        char cNan = (char) nan;
                        """,
                        List.of(OutputVar.ofByte("bPInf"), OutputVar.ofShort("sPInf"), OutputVar.ofChar("cPInf"),
                                OutputVar.ofByte("bNInf"), OutputVar.ofShort("sNInf"), OutputVar.ofChar("cNInf"),
                                OutputVar.ofByte("bNan"), OutputVar.ofShort("sNan"), OutputVar.ofChar("cNan"))),
                DifferentialTestCase.standard(
                        "CAST-008",
                        """
                        double justOverInt = 2147483648.0;
                        double justUnderInt = -2147483649.0;
                        double huge = 1.0e20;
                        double negHuge = -1.0e20;
                        int a = (int) justOverInt;
                        int b = (int) justUnderInt;
                        int c = (int) -1.9999;
                        long d = (long) huge;
                        long e = (long) negHuge;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"), OutputVar.ofInt("c"),
                                OutputVar.ofLong("d"), OutputVar.ofLong("e"))),
                DifferentialTestCase.rawBits(
                        "CAST-009",
                        """
                        double start = -65432.875;
                        float stepF = (float) start;
                        long stepL = (long) stepF;
                        int stepI = (int) stepL;
                        short stepS = (short) stepI;
                        char stepC = (char) stepS;
                        byte stepB = (byte) stepC;
                        double endD = stepB;
                        """,
                        List.of(OutputVar.ofFloat("stepF"), OutputVar.ofLong("stepL"),
                                OutputVar.ofInt("stepI"), OutputVar.ofShort("stepS"),
                                OutputVar.ofChar("stepC"), OutputVar.ofByte("stepB"),
                                OutputVar.ofDouble("endD"))),
                DifferentialTestCase.standard(
                        "CAST-010",
                        """
                        byte negB = -1;
                        short negS = -2;
                        char maxC = '\\uffff';
                        long lFromB = negB;
                        long lFromS = negS;
                        long lFromC = maxC;
                        """,
                        List.of(OutputVar.ofLong("lFromB"), OutputVar.ofLong("lFromS"),
                                OutputVar.ofLong("lFromC"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesNumericConversionFourWay(DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category E: Numeric Promotion and Casts", testCase, tempDir);
    }
}
