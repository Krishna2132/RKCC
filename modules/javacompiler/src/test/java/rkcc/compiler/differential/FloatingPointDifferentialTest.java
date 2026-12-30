package rkcc.compiler.differential;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;

/**
 * Category D — IEEE 754 single/double floating-point edge-case differential verification,
 * preferring bit-exact {@code RAW_BITS} checking without tolerance slop.
 */
class FloatingPointDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.rawBits(
                        "FP-001",
                        """
                        float pz = 0.0f;
                        float nz = -0.0f;
                        float sumPzNz = pz + nz;
                        float sumNzNz = nz + nz;
                        float diffPzPz = pz - pz;
                        float diffNzPz = nz - pz;
                        float negNz = -nz;
                        float negPz = -pz;
                        """,
                        List.of(OutputVar.ofFloat("pz"), OutputVar.ofFloat("nz"),
                                OutputVar.ofFloat("sumPzNz"), OutputVar.ofFloat("sumNzNz"),
                                OutputVar.ofFloat("diffPzPz"), OutputVar.ofFloat("diffNzPz"),
                                OutputVar.ofFloat("negNz"), OutputVar.ofFloat("negPz"))),
                DifferentialTestCase.rawBits(
                        "FP-002",
                        """
                        double pz = 0.0;
                        double nz = -0.0;
                        double sumPzNz = pz + nz;
                        double sumNzNz = nz + nz;
                        double diffNzPz = nz - pz;
                        double diffPzNz = pz - nz;
                        double negNz = -nz;
                        double negPz = -pz;
                        """,
                        List.of(OutputVar.ofDouble("pz"), OutputVar.ofDouble("nz"),
                                OutputVar.ofDouble("sumPzNz"), OutputVar.ofDouble("sumNzNz"),
                                OutputVar.ofDouble("diffNzPz"), OutputVar.ofDouble("diffPzNz"),
                                OutputVar.ofDouble("negNz"), OutputVar.ofDouble("negPz"))),
                DifferentialTestCase.rawBits(
                        "FP-003",
                        """
                        float pz = 0.0f;
                        float nz = -0.0f;
                        float posInf = 1.0f / pz;
                        float negInf = 1.0f / nz;
                        float flipInf = -1.0f / nz;
                        float nan1 = pz / pz;
                        float nan2 = nz / nz;
                        """,
                        List.of(OutputVar.ofFloat("posInf"), OutputVar.ofFloat("negInf"),
                                OutputVar.ofFloat("flipInf"), OutputVar.ofFloat("nan1"),
                                OutputVar.ofFloat("nan2"))),
                DifferentialTestCase.rawBits(
                        "FP-004",
                        """
                        double pz = 0.0;
                        double nz = -0.0;
                        double posInf = 1.0 / pz;
                        double negInf = 1.0 / nz;
                        double flipInf = -1.0 / nz;
                        double nan1 = pz / pz;
                        double nan2 = nz / pz;
                        """,
                        List.of(OutputVar.ofDouble("posInf"), OutputVar.ofDouble("negInf"),
                                OutputVar.ofDouble("flipInf"), OutputVar.ofDouble("nan1"),
                                OutputVar.ofDouble("nan2"))),
                DifferentialTestCase.rawBits(
                        "FP-005",
                        """
                        double pInf = 1.0 / 0.0;
                        double nInf = -1.0 / 0.0;
                        double infAdd = pInf + pInf;
                        double infCancel = pInf - pInf;
                        double infMulZero = pInf * 0.0;
                        double infMulNegZero = pInf * -0.0;
                        double infDivInf = pInf / nInf;
                        double oneDivInf = 1.0 / pInf;
                        double oneDivNegInf = 1.0 / nInf;
                        """,
                        List.of(OutputVar.ofDouble("infAdd"), OutputVar.ofDouble("infCancel"),
                                OutputVar.ofDouble("infMulZero"), OutputVar.ofDouble("infMulNegZero"),
                                OutputVar.ofDouble("infDivInf"), OutputVar.ofDouble("oneDivInf"),
                                OutputVar.ofDouble("oneDivNegInf"))),
                DifferentialTestCase.rawBits(
                        "FP-006",
                        """
                        float fNan = 0.0f / 0.0f;
                        float fProp1 = fNan + 1.0f;
                        float fProp2 = -fNan;
                        float fProp3 = fNan * 0.0f;
                        double dNan = 0.0 / 0.0;
                        double dProp1 = dNan - 5.0;
                        double dProp2 = dNan / 0.0;
                        """,
                        List.of(OutputVar.ofFloat("fNan"), OutputVar.ofFloat("fProp1"),
                                OutputVar.ofFloat("fProp2"), OutputVar.ofFloat("fProp3"),
                                OutputVar.ofDouble("dNan"), OutputVar.ofDouble("dProp1"),
                                OutputVar.ofDouble("dProp2"))),
                DifferentialTestCase.rawBits(
                        "FP-007",
                        """
                        float fRem1 = -5.5f % 2.0f;
                        float fRem2 = 5.5f % -2.0f;
                        float fRemZero = 5.5f % 0.0f;
                        double pInf = 1.0 / 0.0;
                        double dRemNz = -0.0 % 1.0;
                        double dRemInfDiv = 5.5 % pInf;
                        double dRemInfNum = pInf % 2.0;
                        """,
                        List.of(OutputVar.ofFloat("fRem1"), OutputVar.ofFloat("fRem2"),
                                OutputVar.ofFloat("fRemZero"), OutputVar.ofDouble("dRemNz"),
                                OutputVar.ofDouble("dRemInfDiv"), OutputVar.ofDouble("dRemInfNum"))),
                DifferentialTestCase.rawBits(
                        "FP-008",
                        """
                        float fOne = 0.1f + 0.2f;
                        double dOne = 0.1 + 0.2;
                        double third = 1.0 / 3.0;
                        float hexF = 0x1.fffffep+127f;
                        double hexD = 0x1.fffffffffffffp+1023;
                        """,
                        List.of(OutputVar.ofFloat("fOne"), OutputVar.ofDouble("dOne"),
                                OutputVar.ofDouble("third"), OutputVar.ofFloat("hexF"),
                                OutputVar.ofDouble("hexD"))),
                DifferentialTestCase.rawBits(
                        "FP-009",
                        """
                        float fSubMin = 1.4e-45f;
                        float fSubTwo = fSubMin * 2.0f;
                        float fUnder = fSubMin / 2.0f;
                        float fNegUnder = -fSubMin / 2.0f;
                        double dSubMin = 4.9e-324;
                        double dSubTwo = dSubMin * 2.0;
                        double dUnder = dSubMin / 2.0;
                        double dNegUnder = -dSubMin / 2.0;
                        """,
                        List.of(OutputVar.ofFloat("fSubMin"), OutputVar.ofFloat("fSubTwo"),
                                OutputVar.ofFloat("fUnder"), OutputVar.ofFloat("fNegUnder"),
                                OutputVar.ofDouble("dSubMin"), OutputVar.ofDouble("dSubTwo"),
                                OutputVar.ofDouble("dUnder"), OutputVar.ofDouble("dNegUnder"))),
                DifferentialTestCase.rawBits(
                        "FP-010",
                        """
                        float fMax = 3.4028235e38f;
                        float fOverPos = fMax * 2.0f;
                        float fOverNeg = -fMax * 2.0f;
                        double dMax = 1.7976931348623157e308;
                        double dOverPos = dMax * 2.0;
                        double dOverNeg = -dMax * 2.0;
                        """,
                        List.of(OutputVar.ofFloat("fMax"), OutputVar.ofFloat("fOverPos"),
                                OutputVar.ofFloat("fOverNeg"), OutputVar.ofDouble("dMax"),
                                OutputVar.ofDouble("dOverPos"), OutputVar.ofDouble("dOverNeg"))),
                DifferentialTestCase.standard(
                        "FP-011",
                        """
                        float fz = 0.0f;
                        float fnz = -0.0f;
                        float finf = 1.0f / 0.0f;
                        float fninf = -1.0f / 0.0f;
                        float fnan = 0.0f / 0.0f;
                        double dz = 0.0;
                        double dnz = -0.0;
                        double dinf = 1.0 / 0.0;
                        double dninf = -1.0 / 0.0;
                        double dnan = 0.0 / 0.0;
                        """,
                        List.of(OutputVar.ofFloat("fz"), OutputVar.ofFloat("fnz"),
                                OutputVar.ofFloat("finf"), OutputVar.ofFloat("fninf"), OutputVar.ofFloat("fnan"),
                                OutputVar.ofDouble("dz"), OutputVar.ofDouble("dnz"),
                                OutputVar.ofDouble("dinf"), OutputVar.ofDouble("dninf"), OutputVar.ofDouble("dnan"))),
                DifferentialTestCase.rawBits(
                        "FP-012",
                        """
                        double a = 7.5;
                        double b = -2.25;
                        double c = 13.125;
                        double d = 0.5;
                        double deep = (((a + b) * (c - d)) / (a - b)) + ((c % 3.0) - (b * d));
                        float fDeep = (((1.25f + 2.5f) * 3.75f) - 4.5f) / 1.5f;
                        """,
                        List.of(OutputVar.ofDouble("deep"), OutputVar.ofFloat("fDeep"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesFloatingPointFourWay(DifferentialTestCase testCase, @TempDir Path tempDir) throws Exception {
        PhaseCTestSupport.verifySupportedCase("Category D: Floating-Point Semantics", testCase, tempDir);
    }
}
