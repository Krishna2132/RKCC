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
 * Category H — Trap-preserving evaluation order on supported expressions and explicit
 * verification that unsupported control-flow / boolean constructs are cleanly rejected.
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

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void verifiesTrapPreservingEvaluationOrderFourWay(DifferentialTestCase testCase, @TempDir Path tempDir)
            throws Exception {
        PhaseCTestSupport.verifySupportedCase(
                "Category H: Evaluation Order & Supported Control Flow", testCase, tempDir);
    }

    @Test
    void cleanlyRejectsUnsupportedControlFlowAndBooleanSyntax() {
        List<String> unsupported = List.of(
                "boolean flag = true;",
                "int x = 1; int y = 2; int z = x < y;",
                "if (1 == 1) { int a = 1; }",
                "while (1 == 1) { int a = 1; }",
                "for (int i = 0; i < 3; i = i + 1) { int s = i; }",
                "{ int scoped = 1; }",
                "int a = 1; a += 2;",
                "int b = 1; b++;");
        int idx = 1;
        for (String src : unsupported) {
            CompilationResult res = PhaseCTestSupport.compileUnsupportedOrInvalid("CTRL-UNSUP-" + idx++, src);
            assertFalse(res.success(), () -> "Expected unsupported syntax rejection for: " + src);
            assertTrue(res.assembly().isEmpty());
            assertTrue(res.hasErrors(), () -> "Expected error diagnostic for: " + src);
        }
    }
}
