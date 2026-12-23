package rkcc.benchmark;

import java.util.List;
import rkcc.compiler.ast.AssignmentNode;
import rkcc.compiler.ast.AstNode;
import rkcc.compiler.ast.BinaryExpressionNode;
import rkcc.compiler.ast.CastExpressionNode;
import rkcc.compiler.ast.CompilationUnit;
import rkcc.compiler.ast.Statement;
import rkcc.compiler.ast.UnaryExpressionNode;
import rkcc.compiler.ast.VariableDeclarationNode;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.core.TypeRegistry;
import rkcc.compiler.diagnostics.CompilerException;
import rkcc.compiler.diagnostics.DiagnosticCollector;
import rkcc.compiler.integration.AstSemanticAdapter;
import rkcc.compiler.integration.CompilationStage;
import rkcc.compiler.lexer.Lexer;
import rkcc.compiler.lexer.ListTokenStream;
import rkcc.compiler.lexer.Token;
import rkcc.compiler.parser.FloatingPointTypeParser;
import rkcc.compiler.parser.IntegralTypeParser;
import rkcc.compiler.parser.Parser;
import rkcc.compiler.semantic.OptimizationLevel;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticAnalyzer;
import rkcc.compiler.semantic.SemanticAstOptimizer;
import rkcc.compiler.semantic.SemanticNode;

/**
 * Measures individual compiler stages in-process using {@link System#nanoTime()} without adding
 * formatting, source generation, or process-spawn overhead to stage timings.
 */
public final class InProcessJavaCompilerAdapter implements CompilerAdapter {

    @Override
    public CompileExecutionResult compileTimed(GeneratedProgram program, BenchmarkConfigId config) {
        if (config.accelerationEnabled()) {
            TimingMetrics empty = new TimingMetrics(null, null, null, null, null, null, null, null, null, null, null);
            StructuralMetrics emptyStruct = new StructuralMetrics(program.statementCount(), null, null, null, null, null, null, null, null);
            return new CompileExecutionResult(
                    false, null, null, null, List.of(), empty, emptyStruct,
                    "Config " + config + " unavailable: acceleration/caching not implemented on upstream/main.");
        }

        X86AssemblyGenerator assemblyGenerator = new X86AssemblyGenerator();
        TypeRegistry typeRegistry = new TypeRegistry();
        typeRegistry.register(new IntegralTypeParser(assemblyGenerator));
        typeRegistry.register(new FloatingPointTypeParser(assemblyGenerator));

        Lexer lexer = new Lexer();
        Parser parser = new Parser(typeRegistry);
        AstSemanticAdapter adapter = new AstSemanticAdapter();
        SemanticAnalyzer semanticAnalyzer = new SemanticAnalyzer();
        SemanticAstOptimizer astOptimizer = new SemanticAstOptimizer();
        DiagnosticCollector diagnostics = new DiagnosticCollector();

        long compileStart = System.nanoTime();
        Long lexerNs = null;
        Long parserNs = null;
        Long semanticNs = null;
        Long optNs = null;
        Long codegenNs = null;

        List<Token> tokens = List.of();
        CompilationUnit ast = null;
        SemanticNode semanticNode = null;
        SemanticAnalysisResult semanticResult = null;
        int tokenCount = 0;
        Integer astCount = null;

        try {
            long t0 = System.nanoTime();
            tokens = lexer.tokenize(program.sourceCode(), diagnostics);
            lexerNs = System.nanoTime() - t0;
            tokenCount = tokens.size();
        } catch (CompilerException ex) {
            long total = System.nanoTime() - compileStart;
            return new CompileExecutionResult(
                    false, CompilationStage.LEXICAL_ANALYSIS, null, null, diagnostics.getDiagnostics(),
                    new TimingMetrics(lexerNs, null, null, null, null, null, null, total, null, null, null),
                    new StructuralMetrics(program.statementCount(), tokenCount, null, null, null, null, null, null, null),
                    ex.getMessage());
        }

        try {
            long t0 = System.nanoTime();
            ast = parser.parse(new ListTokenStream(tokens), diagnostics);
            parserNs = System.nanoTime() - t0;
            astCount = countAstNodes(ast);
        } catch (CompilerException ex) {
            long total = System.nanoTime() - compileStart;
            return new CompileExecutionResult(
                    false, CompilationStage.SYNTAX_ANALYSIS, null, null, diagnostics.getDiagnostics(),
                    new TimingMetrics(lexerNs, parserNs, null, null, null, null, null, total, null, null, null),
                    new StructuralMetrics(program.statementCount(), tokenCount, null, null, null, null, null, null, null),
                    ex.getMessage());
        }

        try {
            long t0 = System.nanoTime();
            semanticNode = adapter.adapt(ast);
            semanticResult = semanticAnalyzer.analyze(semanticNode, diagnostics);
            semanticNs = System.nanoTime() - t0;
        } catch (CompilerException ex) {
            long total = System.nanoTime() - compileStart;
            return new CompileExecutionResult(
                    false, CompilationStage.SEMANTIC_ANALYSIS, null, null, diagnostics.getDiagnostics(),
                    new TimingMetrics(lexerNs, parserNs, semanticNs, null, null, null, null, total, null, null, null),
                    new StructuralMetrics(program.statementCount(), tokenCount, astCount, null, null, null, null, null, null),
                    ex.getMessage());
        }

        if (!semanticResult.success() || diagnostics.hasErrors()) {
            long total = System.nanoTime() - compileStart;
            return new CompileExecutionResult(
                    false, CompilationStage.SEMANTIC_ANALYSIS, null, null, diagnostics.getDiagnostics(),
                    new TimingMetrics(lexerNs, parserNs, semanticNs, null, null, null, null, total, null, null, null),
                    new StructuralMetrics(program.statementCount(), tokenCount, astCount, null, null, null, null, null, null),
                    "Semantic error");
        }

        try {
            OptimizationLevel level = config.optimizationLevel();
            SemanticNode targetProgram = semanticNode;
            SemanticAnalysisResult targetAnalysis = semanticResult;
            if (level.isEnabled()) {
                long optStart = System.nanoTime();
                SemanticAstOptimizer.OptimizedProgram optimized =
                        astOptimizer.optimize(semanticNode, semanticResult.typedAst());
                optNs = System.nanoTime() - optStart;
                targetProgram = optimized.program();
                targetAnalysis = new SemanticAnalysisResult(
                        optimized.typedAst(),
                        semanticResult.visibleSymbols(),
                        semanticResult.diagnostics());
            }

            long cgStart = System.nanoTime();
            String assembly = assemblyGenerator.generate(
                    targetProgram, targetAnalysis, X86AssemblyGenerator.OutputMode.DEFAULT, level);
            codegenNs = System.nanoTime() - cgStart;
            long compileTotal = System.nanoTime() - compileStart;

            long asmBytes = assembly.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            int asmInsns = countNasmInstructions(assembly);

            String note = level.isEnabled()
                    ? "O1 measures SemanticAstOptimizer separately; Codegen includes immediate lowering and PeepholeOptimizer."
                    : "O0 unoptimized baseline.";
            return new CompileExecutionResult(
                    true, null, assembly, null, diagnostics.getDiagnostics(),
                    new TimingMetrics(lexerNs, parserNs, semanticNs, null, null, optNs, codegenNs, compileTotal, null, null, null, null),
                    new StructuralMetrics(program.statementCount(), tokenCount, astCount, null, null, null, null, null, asmBytes, asmInsns, null, null),
                    note);
        } catch (CompilerException ex) {
            long compileTotal = System.nanoTime() - compileStart;
            return new CompileExecutionResult(
                    false, CompilationStage.CODE_GENERATION, null, null, diagnostics.getDiagnostics(),
                    new TimingMetrics(lexerNs, parserNs, semanticNs, null, null, optNs, codegenNs, compileTotal, null, null, null),
                    new StructuralMetrics(program.statementCount(), tokenCount, astCount, null, null, null, null, null, null),
                    ex.getMessage());
        }
    }

    public static int countAstNodes(AstNode node) {
        if (node == null) {
            return 0;
        }
        int count = 1;
        if (node instanceof CompilationUnit unit) {
            for (Statement s : unit.statements()) {
                count += countAstNodes(s);
            }
        } else if (node instanceof VariableDeclarationNode decl) {
            if (decl.initializer().isPresent()) {
                count += countAstNodes(decl.initializer().get());
            }
        } else if (node instanceof AssignmentNode assign) {
            count += countAstNodes(assign.value());
        } else if (node instanceof BinaryExpressionNode bin) {
            count += countAstNodes(bin.left());
            count += countAstNodes(bin.right());
        } else if (node instanceof UnaryExpressionNode un) {
            count += countAstNodes(un.operand());
        } else if (node instanceof CastExpressionNode cast) {
            count += countAstNodes(cast.operand());
        }
        return count;
    }

    public static int countNasmInstructions(String assembly) {
        if (assembly == null || assembly.isBlank()) {
            return 0;
        }
        int insns = 0;
        for (String line : assembly.split("\\R")) {
            int comment = line.indexOf(';');
            String code = (comment >= 0 ? line.substring(0, comment) : line).trim();
            if (code.isEmpty() || code.endsWith(":")) {
                continue;
            }
            String lower = code.toLowerCase(java.util.Locale.ROOT);
            if (lower.startsWith("section ") || lower.startsWith("global ")
                    || lower.startsWith("extern ") || lower.startsWith("bits ")
                    || lower.startsWith("default ") || lower.contains(" equ ")
                    || lower.startsWith("resb ") || lower.startsWith("resw ")
                    || lower.startsWith("resd ") || lower.startsWith("resq ")) {
                continue;
            }
            if (lower.matches("^[a-z0-9_.$]+:\\s+(db|dw|dd|dq|resb|resw|resd|resq)\\b.*")) {
                continue;
            }
            insns++;
        }
        return insns;
    }
}
