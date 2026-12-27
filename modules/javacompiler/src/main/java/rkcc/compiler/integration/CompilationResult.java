package rkcc.compiler.integration;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import rkcc.compiler.ast.CompilationUnit;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticFormatter;
import rkcc.compiler.lexer.Token;
import rkcc.compiler.metrics.CompilationMetrics;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticNode;

/**
 * Immutable output produced by {@link CompilerPipeline}, exposing intermediate
 * stage artifacts for testing, CLI inspection, and future RKCC Studio visualization.
 *
 * @param success {@code true} if compilation completed without error diagnostics
 * @param sourceName source filename or label from the request
 * @param targetArchitecture target backend identifier
 * @param failedStage stage at which compilation halted, if unsuccessful
 * @param tokens tokens produced by {@code Lexer} (empty if lexical analysis failed)
 * @param ast parsed {@link CompilationUnit} (empty if lex/parse failed)
 * @param formattedAst indented AST dump from {@code AstFormatter} (empty if lex/parse failed)
 * @param semanticNode adapted parser-neutral {@link SemanticNode} tree (empty if not reached)
 * @param semanticResult semantic analysis output (empty if not reached)
 * @param assembly generated x86 assembly text (present only when requested and all checks succeeded)
 * @param diagnostics all diagnostics collected across executed stages
 */
public record CompilationResult(
        boolean success,
        String sourceName,
        String targetArchitecture,
        Optional<CompilationStage> failedStage,
        List<Token> tokens,
        Optional<CompilationUnit> ast,
        Optional<String> formattedAst,
        Optional<SemanticNode> semanticNode,
        Optional<SemanticAnalysisResult> semanticResult,
        Optional<String> assembly,
        List<Diagnostic> diagnostics,
        CompilationMetrics metrics) {

    /**
     * Source-compatible constructor for callers that predate profiling: the result simply carries
     * {@link CompilationMetrics#none()}.
     */
    public CompilationResult(
            boolean success,
            String sourceName,
            String targetArchitecture,
            Optional<CompilationStage> failedStage,
            List<Token> tokens,
            Optional<CompilationUnit> ast,
            Optional<String> formattedAst,
            Optional<SemanticNode> semanticNode,
            Optional<SemanticAnalysisResult> semanticResult,
            Optional<String> assembly,
            List<Diagnostic> diagnostics) {
        this(success, sourceName, targetArchitecture, failedStage, tokens, ast, formattedAst, semanticNode,
                semanticResult, assembly, diagnostics, CompilationMetrics.none());
    }

    public CompilationResult {
        if (sourceName == null || sourceName.isBlank()) {
            throw new IllegalArgumentException("sourceName must not be null or blank");
        }
        if (targetArchitecture == null || targetArchitecture.isBlank()) {
            throw new IllegalArgumentException("targetArchitecture must not be null or blank");
        }
        tokens = List.copyOf(tokens);
        diagnostics = List.copyOf(diagnostics);
        metrics = metrics == null ? CompilationMetrics.none() : metrics;
    }

    /** The same result with different metrics (results are immutable; this returns a copy). */
    public CompilationResult withMetrics(CompilationMetrics newMetrics) {
        return new CompilationResult(success, sourceName, targetArchitecture, failedStage, tokens, ast, formattedAst,
                semanticNode, semanticResult, assembly, diagnostics, newMetrics);
    }

    /**
     * Two results are equal when everything the compiler produced is equal. {@link #metrics()} is intentionally
     * ignored: it contains timings, which differ on every run and between a cache hit and its original miss.
     *
     * <p>Note (pre-existing): {@code SemanticAnalysisResult} holds a {@code TypedAst} that has no {@code equals}, so the results
     * of two separate compilations of identical source are not equal. A result served from the cache <i>is</i> equal to the
     * result that was stored, because it shares the same instances.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CompilationResult r)) return false;
        return success == r.success
                && sourceName.equals(r.sourceName)
                && targetArchitecture.equals(r.targetArchitecture)
                && failedStage.equals(r.failedStage)
                && tokens.equals(r.tokens)
                && ast.equals(r.ast)
                && formattedAst.equals(r.formattedAst)
                && semanticNode.equals(r.semanticNode)
                && semanticResult.equals(r.semanticResult)
                && assembly.equals(r.assembly)
                && diagnostics.equals(r.diagnostics);
    }

    @Override
    public int hashCode() {
        return Objects.hash(success, sourceName, targetArchitecture, failedStage, tokens, ast, formattedAst,
                semanticNode, semanticResult, assembly, diagnostics);
    }

    /**
     * Returns {@code true} if any error-severity diagnostic was recorded.
     */
    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(d -> d.severity().isError());
    }

    /**
     * Returns {@code true} if any warning-severity diagnostic was recorded.
     */
    public boolean hasWarnings() {
        return diagnostics.stream().anyMatch(d -> d.severity().isWarning());
    }

    /**
     * Formats all collected diagnostics against {@code sourceCode} using {@link DiagnosticFormatter}.
     */
    public String formatDiagnostics(String sourceCode) {
        return new DiagnosticFormatter().formatAll(diagnostics, sourceCode);
    }
}
