package rkcc.compiler.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** {@code requiresLibcLinking} no longer allocates a String per line; it must still answer exactly as the original did. */
class RequiresLibcLinkingEquivalenceTest {

    /** The original implementation, verbatim. */
    private static boolean original(String assemblySource) {
        for (String line : assemblySource.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.equals("global main") || trimmed.startsWith("extern ")) {
                return true;
            }
        }
        return false;
    }

    @Test
    void handPickedCases() {
        String[] cases = {"", "\n", "section .text\n_start:\n  ret\n", "global main\n", "  global main  \n", "\tglobal main\r\n",
                "extern printf\n", "   extern printf", "externprintf", "extern", "extern ", "global  main", "global mainx",
                "xglobal main", "; global main", "section .text\nglobal _start\n", "global main", "\n\n  extern puts\n\n",
                "global main\nextern a", "a\nb\nc", "global main\u0001", "\u0001global main", "extern\tx", " \u0000 extern x"};
        for (String c : cases) {
            assertEquals(original(c), NativeExecutionService.requiresLibcLinking(c), "'" + c.replace("\n", "\\n").replace("\r", "\\r") + "'");
        }
        assertTrue(NativeExecutionService.requiresLibcLinking("global main\n"));
        assertFalse(NativeExecutionService.requiresLibcLinking("global _start\n"));
    }

    @Test
    void randomizedAgreement() {
        Random random = new Random(11);
        String[] pieces = {"global main", "extern printf", "extern ", "global", "main", " ", "\t", "\n", "\r\n", "\r", "x", ";",
                "section .text", "  ", "\u0001", "extern", "global  main", "_start:", "mov rax, 1"};
        int positives = 0;
        for (int i = 0; i < 200_000; i++) {
            StringBuilder sb = new StringBuilder();
            int count = random.nextInt(8);
            for (int j = 0; j < count; j++) sb.append(pieces[random.nextInt(pieces.length)]);
            String s = sb.toString();
            boolean expected = original(s);
            assertEquals(expected, NativeExecutionService.requiresLibcLinking(s), "'" + s.replace("\n", "\\n").replace("\r", "\\r") + "'");
            if (expected) positives++;
        }
        assertTrue(positives > 1_000 && positives < 199_000, "both outcomes must be well represented: " + positives);
    }

    @Test
    void largeAssemblyIsScannedWithoutProblems() {
        String big = "    mov rax, 1\n".repeat(200_000);
        assertFalse(NativeExecutionService.requiresLibcLinking(big));
        assertTrue(NativeExecutionService.requiresLibcLinking(big + "extern printf\n"));
    }
}
