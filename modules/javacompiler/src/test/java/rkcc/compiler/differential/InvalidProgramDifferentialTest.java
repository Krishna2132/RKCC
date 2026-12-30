package rkcc.compiler.differential;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import rkcc.compiler.integration.CompilationResult;

/**
 * Category J — Separate invalid-program rejection and diagnostic suite across all
 * four RKCC compiler configurations without performing native execution.
 */
class InvalidProgramDifferentialTest {

    record InvalidCase(String id, String source, boolean expectJavacRejectToo) {
        @Override
        public String toString() {
            return id;
        }
    }

    static Stream<InvalidCase> cases() {
        return Stream.of(
                new InvalidCase("INVALID-001", "int x = missing + 1;", true),
                new InvalidCase("INVALID-002", "missing = 5;", true),
                new InvalidCase("INVALID-003", "int x = 5", true),
                new InvalidCase("INVALID-004", "int x = 1; int x = 2;", true),
                new InvalidCase("INVALID-005", "int x = 1.5;", true),
                new InvalidCase("INVALID-006", "byte b = 128;", true),
                new InvalidCase("INVALID-007", "char c = -1;", true),
                new InvalidCase("INVALID-008", "float x = 1.0f & 2.0f;", true),
                new InvalidCase("INVALID-009", "double d = 1.0 << 2;", true),
                new InvalidCase("INVALID-010", "int x; int y = x + 1;", true),
                new InvalidCase("INVALID-011", "int x = (String) 1.5;", true),
                new InvalidCase("INVALID-012", "int x = 2147483648; float f = 1.0e50f;", true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void rejectsInvalidProgramsAcrossAllFourConfigurations(InvalidCase testCase, @TempDir Path tempDir)
            throws Exception {
        for (CompilerConfiguration cfg : CompilerConfiguration.values()) {
            CompilationResult res = PhaseCTestSupport.PIPELINE.compile(
                    cfg.toCompilationRequest(testCase.id() + ".java", testCase.source()));
            assertFalse(res.success(), () -> testCase.id() + " unexpectedly compiled under " + cfg);
            assertTrue(res.assembly().isEmpty(), () -> testCase.id() + " emitted assembly under " + cfg);
            assertTrue(res.hasErrors(), () -> testCase.id() + " emitted no error diagnostic under " + cfg);
        }

        if (testCase.expectJavacRejectToo()) {
            JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
            assertNotNull(javac);
            String cls = "Invalid_" + testCase.id().replace('-', '_');
            Path javaFile = tempDir.resolve(cls + ".java");
            Files.writeString(
                    javaFile,
                    "public class " + cls + " { public static void main(String[] args) { "
                            + testCase.source() + " } }\n",
                    StandardCharsets.UTF_8);
            int jc = javac.run(null, null, new java.io.ByteArrayOutputStream(), javaFile.toString());
            assertNotEquals(0, jc, () -> "Expected javac rejection for " + testCase.id());
        }
    }
}
