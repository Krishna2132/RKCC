package rkcc.compiler.integration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import rkcc.compiler.semantic.SemanticAnalysisResult;

/**
 * Compares everything observable that a compilation produced.
 *
 * <p>{@code CompilationResult.equals} cannot be used between two <i>independent</i> compilations: its
 * {@code SemanticAnalysisResult} holds a {@code TypedAst}, which has no {@code equals} and therefore compares by object
 * identity (this is true of the original code too). Every other component (tokens, AST, semantic tree, diagnostics,
 * assembly) compares by value, so this helper compares those, plus the semantic result's symbols and diagnostics.
 */
final class CompilationAssertions {

    private CompilationAssertions() {}

    static void assertSameOutput(CompilationResult expected, CompilationResult actual, String label) {
        assertEquals(expected.success(), actual.success(), label + ": success");
        assertEquals(expected.sourceName(), actual.sourceName(), label + ": source name");
        assertEquals(expected.targetArchitecture(), actual.targetArchitecture(), label + ": target");
        assertEquals(expected.failedStage(), actual.failedStage(), label + ": failed stage");
        assertEquals(expected.tokens(), actual.tokens(), label + ": tokens");
        assertEquals(expected.ast(), actual.ast(), label + ": AST");
        assertEquals(expected.formattedAst(), actual.formattedAst(), label + ": formatted AST");
        assertEquals(expected.semanticNode(), actual.semanticNode(), label + ": semantic tree");
        assertEquals(expected.diagnostics(), actual.diagnostics(), label + ": diagnostics");
        assertEquals(expected.semanticResult().map(SemanticAnalysisResult::visibleSymbols),
                actual.semanticResult().map(SemanticAnalysisResult::visibleSymbols), label + ": symbols");
        assertEquals(expected.semanticResult().map(SemanticAnalysisResult::diagnostics),
                actual.semanticResult().map(SemanticAnalysisResult::diagnostics), label + ": semantic diagnostics");
        assertEquals(expected.assembly().isPresent(), actual.assembly().isPresent(), label + ": assembly present");
        if (expected.assembly().isPresent()) {
            assertArrayEquals(expected.assembly().get().getBytes(StandardCharsets.UTF_8),
                    actual.assembly().get().getBytes(StandardCharsets.UTF_8), label + ": generated assembly, byte for byte");
        }
    }
}
