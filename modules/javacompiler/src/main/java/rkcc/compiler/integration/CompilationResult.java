package rkcc.compiler.integration;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import rkcc.compiler.ast.CompilationUnit;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticFormatter;
import rkcc.compiler.graph.CallGraph;
import rkcc.compiler.graph.ControlFlowGraph;
import rkcc.compiler.graph.DependencyGraph;
import rkcc.compiler.ir.TacProgram;
import rkcc.compiler.lexer.Token;
import rkcc.compiler.metrics.CompilationMetrics;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticNode;

/**
 * Immutable output produced by {@link CompilerPipeline}, exposing intermediate
 * stage artifacts, TAC, analysis graphs, and benchmarking metrics.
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
        Optional<TacProgram> tacProgram,
        Optional<TacProgram> optimizedTacProgram,
        Optional<DependencyGraph> dependencyGraph,
        Optional<ControlFlowGraph> controlFlowGraph,
        Optional<CallGraph> callGraph,
        Optional<CompilerMetrics> metrics,
        Optional<String> assembly,
        List<Diagnostic> diagnostics,
        Optional<CompilationMetrics> accelerationMetrics) {

    /**
     * Backward-compatible 17-argument constructor preserving PR #15 callers without acceleration metrics.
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
            Optional<TacProgram> tacProgram,
            Optional<TacProgram> optimizedTacProgram,
            Optional<DependencyGraph> dependencyGraph,
            Optional<ControlFlowGraph> controlFlowGraph,
            Optional<CallGraph> callGraph,
            Optional<CompilerMetrics> metrics,
            Optional<String> assembly,
            List<Diagnostic> diagnostics) {
        this(
                success,
                sourceName,
                targetArchitecture,
                failedStage,
                tokens,
                ast,
                formattedAst,
                semanticNode,
                semanticResult,
                tacProgram,
                optimizedTacProgram,
                dependencyGraph,
                controlFlowGraph,
                callGraph,
                metrics,
                assembly,
                diagnostics,
                Optional.empty());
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
        metrics = metrics == null ? Optional.empty() : metrics;
        accelerationMetrics = accelerationMetrics == null ? Optional.empty() : accelerationMetrics;
    }

    /** The same result with different acceleration metrics (results are immutable; this returns a copy). */
    public CompilationResult withAccelerationMetrics(CompilationMetrics newMetrics) {
        return new CompilationResult(
                success,
                sourceName,
                targetArchitecture,
                failedStage,
                tokens,
                ast,
                formattedAst,
                semanticNode,
                semanticResult,
                tacProgram,
                optimizedTacProgram,
                dependencyGraph,
                controlFlowGraph,
                callGraph,
                metrics,
                assembly,
                diagnostics,
                Optional.ofNullable(newMetrics));
    }

    /**
     * Two results are equal when everything the compiler produced is equal. Timing/metrics fields are intentionally
     * excluded because durations differ between runs and between cache misses and hits.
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
                && tacProgram.equals(r.tacProgram)
                && optimizedTacProgram.equals(r.optimizedTacProgram)
                && dependencyGraph.equals(r.dependencyGraph)
                && controlFlowGraph.equals(r.controlFlowGraph)
                && callGraph.equals(r.callGraph)
                && assembly.equals(r.assembly)
                && diagnostics.equals(r.diagnostics);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                success,
                sourceName,
                targetArchitecture,
                failedStage,
                tokens,
                ast,
                formattedAst,
                semanticNode,
                semanticResult,
                tacProgram,
                optimizedTacProgram,
                dependencyGraph,
                controlFlowGraph,
                callGraph,
                assembly,
                diagnostics);
    }

    /**
     * Backward-compatible 11-argument constructor omitting TAC, graphs, and metrics.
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
        this(
                success,
                sourceName,
                targetArchitecture,
                failedStage,
                tokens,
                ast,
                formattedAst,
                semanticNode,
                semanticResult,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                assembly,
                diagnostics,
                Optional.empty());
    }

    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(d -> d.severity().isError());
    }

    public boolean hasWarnings() {
        return diagnostics.stream().anyMatch(d -> d.severity().isWarning());
    }

    public String formatDiagnostics(String sourceCode) {
        return new DiagnosticFormatter().formatAll(diagnostics, sourceCode);
    }
}
