package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.ir.OptimizationLevel;

/**
 * End-to-end tests for Java compound assignment operators across O0/O1 and Default/TAC backends.
 */
class CompoundAssignmentTest {

    private final CompilerPipeline pipeline = new CompilerPipeline();

    private void assertAllConfigsSucceed(String source, String varName) {
        for (boolean useTac : List.of(false, true)) {
            for (OptimizationLevel opt : OptimizationLevel.values()) {
                CompilationResult result = pipeline.compile(
                        new CompilationRequest(
                                "CompoundTest", source, true, X86AssemblyGenerator.TARGET_NAME, opt, useTac));
                assertTrue(result.success(),
                        "Expected success for tac=" + useTac + "/" + opt + " but got: " + result.diagnostics());
                assertTrue(result.assembly().isPresent(),
                        "Expected assembly for tac=" + useTac + "/" + opt);
            }
        }
    }

    @Test
    void supportsAllArithmeticCompoundAssignments() {
        String source = """
                int a = 10;
                a += 5;
                a -= 3;
                a *= 4;
                a /= 6;
                a %= 5;
                """;
        assertAllConfigsSucceed(source, "a");
    }

    @Test
    void supportsBitwiseAndShiftCompoundAssignments() {
        String source = """
                int x = 0b1010;
                x &= 0b1100;
                x |= 0b0011;
                x ^= 0b0101;
                x <<= 2;
                x >>= 1;
                x >>>= 1;
                """;
        assertAllConfigsSucceed(source, "x");
    }

    @Test
    void supportsNarrowingAndOverflowSemantics() {
        String source = """
                byte b = 127;
                b += 1;
                short s = 32767;
                s += 1;
                char c = 'a';
                c += 2;
                int i = 5;
                i /= 2.5;
                """;
        assertAllConfigsSucceed(source, "b");
    }

    @Test
    void supportsFloatingPointAndBooleanCompoundAssignments() {
        String source = """
                float f = 1.5f;
                f += 2.5;
                double d = 10.0;
                d *= 0.5;
                boolean flag = true;
                flag &= false;
                flag |= true;
                flag ^= true;
                """;
        assertAllConfigsSucceed(source, "d");
    }

    @Test
    void supportsEvaluationOrderAndControlFlow() {
        String source = """
                int x = 10;
                x += x++;
                int y = 10;
                y += ++y;
                int sum = 0;
                for (int i = 1; i <= 10; i += 2) {
                    sum += i;
                }
                int z = 0;
                z += (x += 1);
                """;
        assertAllConfigsSucceed(source, "sum");
    }

    @Test
    void rejectsInvalidCompoundAssignments() {
        String incompatible = """
                boolean b = true;
                b += 1;
                """;
        CompilationResult r1 = pipeline.compile(
                new CompilationRequest("Invalid1", incompatible, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false));
        assertFalse(r1.success());

        String undeclared = """
                missing += 1;
                """;
        CompilationResult r2 = pipeline.compile(
                new CompilationRequest("Invalid2", undeclared, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false));
        assertFalse(r2.success());

        String finalVar = """
                final int k = 5;
                k += 2;
                """;
        CompilationResult r3 = pipeline.compile(
                new CompilationRequest("Invalid3", finalVar, true, X86AssemblyGenerator.TARGET_NAME, OptimizationLevel.NONE, false));
        assertFalse(r3.success());
    }
}
