package rkcc.compiler.differential;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.differential.DifferentialTestCase.OutputVar;
import rkcc.compiler.integration.CompilationRequest;
import rkcc.compiler.integration.CompilationResult;
import rkcc.compiler.ir.OptimizationLevel;

/**
 * Category I — Semantic equivalence verification between {@code -O0} and {@code -O1}
 * across both Default AST and TAC backends, plus optimization reduction checks.
 */
class OptimizationEquivalenceDifferentialTest {

    static Stream<DifferentialTestCase> cases() {
        return Stream.of(
                DifferentialTestCase.standard(
                        "OPT-001",
                        """
                        int x = 19;
                        int a = x + 0;
                        int b = 0 + x;
                        int c = x - 0;
                        int d = x * 1;
                        int e = 1 * x;
                        int f = x / 1;
                        int g = x | 0;
                        int h = x ^ 0;
                        int k = x & -1;
                        int s0 = x << 0;
                        int s32 = x >> 32;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"), OutputVar.ofInt("c"),
                                OutputVar.ofInt("d"), OutputVar.ofInt("e"), OutputVar.ofInt("f"),
                                OutputVar.ofInt("g"), OutputVar.ofInt("h"), OutputVar.ofInt("k"),
                                OutputVar.ofInt("s0"), OutputVar.ofInt("s32"))),
                DifferentialTestCase.standard(
                        "OPT-002",
                        """
                        int x = 23;
                        int y = 7;
                        int z1 = x * 0;
                        int z2 = x - x;
                        int z3 = x ^ x;
                        int z4 = 0 / y;
                        int z5 = 0 % y;
                        int z6 = x % 1;
                        int z7 = x % -1;
                        """,
                        List.of(OutputVar.ofInt("z1"), OutputVar.ofInt("z2"), OutputVar.ofInt("z3"),
                                OutputVar.ofInt("z4"), OutputVar.ofInt("z5"), OutputVar.ofInt("z6"),
                                OutputVar.ofInt("z7"))),
                DifferentialTestCase.standard(
                        "OPT-003",
                        """
                        int x = -2147483648;
                        int neg1 = 0 - x;
                        int mulN1 = x * -1;
                        int mulN1L = -1 * x;
                        int divN1 = x / -1;
                        int dblNeg = -(-x);
                        int dblNot = ~~x;
                        """,
                        List.of(OutputVar.ofInt("neg1"), OutputVar.ofInt("mulN1"), OutputVar.ofInt("mulN1L"),
                                OutputVar.ofInt("divN1"), OutputVar.ofInt("dblNeg"), OutputVar.ofInt("dblNot"))),
                DifferentialTestCase.standard(
                        "OPT-004",
                        """
                        int p = 13;
                        int n = -13;
                        int o = 1073741824;
                        int p2 = p * 2;
                        int n8 = n * 8;
                        int l16 = 16 * p;
                        int overMul = o * 4;
                        """,
                        List.of(OutputVar.ofInt("p2"), OutputVar.ofInt("n8"),
                                OutputVar.ofInt("l16"), OutputVar.ofInt("overMul"))),
                DifferentialTestCase.rawBits(
                        "OPT-005",
                        """
                        double d = 3.25;
                        double dInf = 1.0 / 0.0;
                        double dNan = 0.0 / 0.0;
                        double dNz = -0.0;
                        double m1 = d * 1.0;
                        double mn1 = d * -1.0;
                        double d1 = d / 1.0;
                        double dn1 = d / -1.0;
                        double infN1 = dInf * -1.0;
                        double nan1 = dNan * 1.0;
                        double nz1 = dNz * 1.0;
                        double nzN1 = dNz * -1.0;
                        """,
                        List.of(OutputVar.ofDouble("m1"), OutputVar.ofDouble("mn1"),
                                OutputVar.ofDouble("d1"), OutputVar.ofDouble("dn1"),
                                OutputVar.ofDouble("infN1"), OutputVar.ofDouble("nan1"),
                                OutputVar.ofDouble("nz1"), OutputVar.ofDouble("nzN1"))),
                DifferentialTestCase.rawBits(
                        "OPT-006",
                        """
                        double nz = -0.0;
                        double pz = 0.0;
                        double addPz = nz + pz;
                        double subSelf = nz - nz;
                        double mulPz = nz * pz;
                        double divN1 = nz / -1.0;
                        """,
                        List.of(OutputVar.ofDouble("addPz"), OutputVar.ofDouble("subSelf"),
                                OutputVar.ofDouble("mulPz"), OutputVar.ofDouble("divN1"))),
                DifferentialTestCase.standard(
                        "OPT-007",
                        """
                        byte b = -128;
                        short s = -100;
                        int bDiv = b / -1;
                        int bSelf = b - b;
                        int bXor = b ^ b;
                        int sZero = s + 0;
                        int sShift = b >>> 0;
                        """,
                        List.of(OutputVar.ofInt("bDiv"), OutputVar.ofInt("bSelf"),
                                OutputVar.ofInt("bXor"), OutputVar.ofInt("sZero"),
                                OutputVar.ofInt("sShift"))),
                DifferentialTestCase.standard(
                        "OPT-008",
                        """
                        int a = 5;
                        int b = a + 3;
                        int c = a + 3;
                        a = 9;
                        int d = a + 3;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"),
                                OutputVar.ofInt("c"), OutputVar.ofInt("d"))),
                DifferentialTestCase.standard(
                        "OPT-009",
                        """
                        int a = 7;
                        int b = 11;
                        int s1 = a + b;
                        int s2 = b + a;
                        int p1 = a * b;
                        int p2 = b * a;
                        """,
                        List.of(OutputVar.ofInt("s1"), OutputVar.ofInt("s2"),
                                OutputVar.ofInt("p1"), OutputVar.ofInt("p2"))),
                DifferentialTestCase.standard(
                        "OPT-010",
                        """
                        int a = 1;
                        a = 2;
                        a = 3;
                        int b = a * 4;
                        """,
                        List.of(OutputVar.ofInt("a"), OutputVar.ofInt("b"))),
                DifferentialTestCase.standard(
                        "OPT-011",
                        """
                        byte b = (byte) 300;
                        char c = (char) -1;
                        short s = (short) 40000;
                        int mix = b + c + s;
                        """,
                        List.of(OutputVar.ofByte("b"), OutputVar.ofChar("c"),
                                OutputVar.ofShort("s"), OutputVar.ofInt("mix"))),
                DifferentialTestCase.trapping(
                        "OPT-012",
                        """
                        int a = 5;
                        int b = a - 5;
                        int dead = 99;
                        int trap = 100 / b;
                        """,
                        List.of(OutputVar.ofInt("dead"), OutputVar.ofInt("trap"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesOptimizationEquivalenceFourWay(DifferentialTestCase testCase, @TempDir Path tempDir)
            throws Exception {
        PhaseCTestSupport.assertO0AndO1ProduceEqualNativeOrAssemble(
                "Category I: Optimization Equivalence", testCase, tempDir);
    }

    @Test
    void verifiesO1ReducesTacAndAssemblySizeWithoutDroppingZeroTrap() {
        String source = """
                int a = 10;
                int b = 20;
                int x = a + b;
                int y = a + b;
                int z = (x + y) * 1 + 0;
                """;
        CompilationResult tacO0 = PhaseCTestSupport.PIPELINE.compile(
                CompilerConfiguration.TAC_O0.toCompilationRequest("opt_eff.java", source));
        CompilationResult tacO1 = PhaseCTestSupport.PIPELINE.compile(
                CompilerConfiguration.TAC_O1.toCompilationRequest("opt_eff.java", source));
        assertTrue(tacO0.success());
        assertTrue(tacO1.success());
        assertTrue(tacO1.metrics().orElseThrow().tacInstructionCountAfterOpt()
                < tacO1.metrics().orElseThrow().tacInstructionCountBeforeOpt());
        assertTrue(tacO1.assembly().orElseThrow().lines().count()
                < tacO0.assembly().orElseThrow().lines().count());

        CompilationResult trapO1 = PhaseCTestSupport.PIPELINE.compile(
                new CompilationRequest("trap.java", "int zero = 0; int t = 10 / zero;",
                        true, "x86_64-nasm-proposed", OptimizationLevel.STANDARD, true));
        assertTrue(trapO1.success());
        assertTrue(trapO1.assembly().orElseThrow().contains("jz __div_zero"),
                "TAC -O1 must preserve runtime __div_zero guard");
    }
}
