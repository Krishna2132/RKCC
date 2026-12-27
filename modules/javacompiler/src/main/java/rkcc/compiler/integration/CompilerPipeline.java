package rkcc.compiler.integration;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import rkcc.compiler.ast.AstFormatter;
import rkcc.compiler.ast.CompilationUnit;
import rkcc.compiler.cache.CacheKey;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.core.TypeRegistry;
import rkcc.compiler.diagnostics.CompilerException;
import rkcc.compiler.diagnostics.CompilerPhase;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticCode;
import rkcc.compiler.diagnostics.DiagnosticCollector;
import rkcc.compiler.diagnostics.DiagnosticSeverity;
import rkcc.compiler.lexer.Lexer;
import rkcc.compiler.lexer.ListTokenStream;
import rkcc.compiler.lexer.Token;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;
import rkcc.compiler.parser.FloatingPointTypeParser;
import rkcc.compiler.parser.IntegralTypeParser;
import rkcc.compiler.parser.Parser;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticAnalyzer;
import rkcc.compiler.semantic.SemanticAstAdapter;
import rkcc.compiler.semantic.SemanticNode;

/**
 * Unified compiler pipeline orchestrating the real team modules in sequence:
 *
 * <pre>
 * Java Source -&gt; Lexer -&gt; TokenStream -&gt; Parser (with TypeRegistry)
 *             -&gt; AstSemanticAdapter -&gt; SemanticAnalyzer -&gt; X86AssemblyGenerator
 * </pre>
 *
 * <p>Each compilation runs with a fresh session-scoped {@link DiagnosticCollector}.
 * Compilation halts immediately on lexical or syntax failures, and skips assembly
 * generation whenever semantic or type validation produces errors.</p>
 */
public final class CompilerPipeline {

    private final Lexer lexer;
    private final TypeRegistry typeRegistry;
    private final Parser parser;
    private final SemanticAstAdapter semanticAdapter;
    private final SemanticAnalyzer semanticAnalyzer;
    private final X86AssemblyGenerator assemblyGenerator;
    private final AstFormatter astFormatter;
    /** Optional result cache; {@code null} means every call runs the full pipeline. */
    private final CompilationCache cache;

    /**
     * Creates a pipeline wired with the default production team implementations
     * and an integral {@link TypeRegistry} bound to {@link X86AssemblyGenerator}.
     */
    public CompilerPipeline() {
        this(createDefaultAssemblyGenerator());
    }

    /**
     * Same as {@link #CompilerPipeline()} but results are looked up in / stored into {@code cache}, keyed by a SHA-256
     * hash of the request. A hit skips every stage; see {@link CompilationMetrics#cacheStatus()}.
     */
    public CompilerPipeline(CompilationCache cache) {
        this(createDefaultAssemblyGenerator(), cache);
    }

    private CompilerPipeline(X86AssemblyGenerator generator) {
        this(generator, null);
    }

    private CompilerPipeline(X86AssemblyGenerator generator, CompilationCache cache) {
        this(
                new Lexer(),
                createDefaultTypeRegistry(generator),
                new SemanticAstAdapter() {
                    private final AstSemanticAdapter delegate = new AstSemanticAdapter();

                    @Override
                    public SemanticNode adapt(rkcc.compiler.ast.AstNode root) {
                        return delegate.adapt(root);
                    }
                },
                new SemanticAnalyzer(),
                generator,
                cache);
    }

    private CompilerPipeline(
            Lexer lexer,
            TypeRegistry typeRegistry,
            SemanticAstAdapter semanticAdapter,
            SemanticAnalyzer semanticAnalyzer,
            X86AssemblyGenerator assemblyGenerator,
            CompilationCache cache) {
        this(
                lexer,
                typeRegistry,
                new Parser(typeRegistry),
                semanticAdapter,
                semanticAnalyzer,
                assemblyGenerator,
                cache);
    }

    /**
     * Creates a pipeline with explicit dependency injection for every compiler stage.
     */
    public CompilerPipeline(
            Lexer lexer,
            TypeRegistry typeRegistry,
            Parser parser,
            SemanticAstAdapter semanticAdapter,
            SemanticAnalyzer semanticAnalyzer,
            X86AssemblyGenerator assemblyGenerator) {
        this(lexer, typeRegistry, parser, semanticAdapter, semanticAnalyzer, assemblyGenerator, null);
    }

    /**
     * Full dependency injection plus an optional {@link CompilationCache} ({@code null} disables caching).
     */
    public CompilerPipeline(
            Lexer lexer,
            TypeRegistry typeRegistry,
            Parser parser,
            SemanticAstAdapter semanticAdapter,
            SemanticAnalyzer semanticAnalyzer,
            X86AssemblyGenerator assemblyGenerator,
            CompilationCache cache) {
        this.lexer = Objects.requireNonNull(lexer, "lexer must not be null");
        this.typeRegistry = Objects.requireNonNull(typeRegistry, "typeRegistry must not be null");
        this.parser = Objects.requireNonNull(parser, "parser must not be null");
        this.semanticAdapter = Objects.requireNonNull(semanticAdapter, "semanticAdapter must not be null");
        this.semanticAnalyzer = Objects.requireNonNull(semanticAnalyzer, "semanticAnalyzer must not be null");
        this.assemblyGenerator = Objects.requireNonNull(assemblyGenerator, "assemblyGenerator must not be null");
        this.astFormatter = new AstFormatter();
        this.cache = cache;
    }

    /**
     * Compiles inline Java source code into x86-64 NASM assembly.
     */
    public CompilationResult compile(String sourceCode) {
        return compile(CompilationRequest.of(sourceCode));
    }

    /**
     * Compiles named Java source code into x86-64 NASM assembly.
     */
    public CompilationResult compile(String sourceName, String sourceCode) {
        return compile(CompilationRequest.of(sourceName, sourceCode));
    }

    /**
     * Executes the full compilation pipeline for the supplied {@link CompilationRequest}.
     *
     * @param request non-null compilation request
     * @return immutable {@link CompilationResult} containing diagnostics and stage outputs
     */
    public CompilationResult compile(CompilationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        if (cache == null) {
            return compileMeasured(request);                       // metrics: cacheStatus NOT_USED
        }

        long callStart = System.nanoTime();
        CacheKey key = CacheKey.of(request);
        long[] computeNanos = {0L};
        CompilationCache.Lookup lookup = cache.getOrCompute(key, () -> {
            long computeStart = System.nanoTime();
            CompilationResult fresh = compileMeasured(request);
            computeNanos[0] = System.nanoTime() - computeStart;
            return fresh;
        });
        long callNanos = System.nanoTime() - callStart;
        CompilationMetrics original = lookup.result().metrics();
        return lookup.hit()
                ? lookup.result().withMetrics(original.asCacheHit(callNanos))
                : lookup.result().withMetrics(original.forCacheMiss(callNanos - computeNanos[0], callNanos));
    }

    /**
     * Runs a tiny integer + floating-point program through every stage (never touching the cache) so that class loading
     * and JIT warm-up happen now instead of during the user's first real compilation.
     *
     * <p>Measured in fresh JVMs: the first real compile takes about 85-150 ms without this call and about 2-16 ms after it,
     * but the warm-up itself costs about 125-205 ms. It therefore only helps when run <b>on a background thread at
     * application start</b> (e.g. while Studio's window is opening), never right before a compile the user is waiting for.
     * Safe to call from any thread, any number of times.
     */
    public void warmUp() {
        compileMeasured(CompilationRequest.of("warmup",
                "int a = 7; long b = 3L; double d = 1.5; float f = 2.5f; "
                        + "int c = (a + (int) d) * 3 - 1; double r = d * f + b;"));
        compileMeasured(CompilationRequest.of("warmup-invalid", "int x = ;"));   // also exercises the failure path
    }

    /** Runs the stages once, recording each stage's nanosecond duration into the returned result's metrics. */
    private CompilationResult compileMeasured(CompilationRequest request) {
        long start = System.nanoTime();
        StageClock clock = new StageClock();
        CompilationResult result = compileStages(request, clock);
        long total = System.nanoTime() - start;
        return result.withMetrics(new CompilationMetrics(
                clock.lex, clock.parse, clock.astFormat, clock.semantic, clock.codegen, total,
                CacheStatus.NOT_USED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED));
    }

    /** Per-call stage durations; a stage that never ran stays {@link CompilationMetrics#NOT_MEASURED}. */
    private static final class StageClock {
        long lex = CompilationMetrics.NOT_MEASURED;
        long parse = CompilationMetrics.NOT_MEASURED;
        long astFormat = CompilationMetrics.NOT_MEASURED;
        long semantic = CompilationMetrics.NOT_MEASURED;
        long codegen = CompilationMetrics.NOT_MEASURED;
    }

    private CompilationResult compileStages(CompilationRequest request, StageClock clock) {
        DiagnosticCollector diagnostics = new DiagnosticCollector();
        List<Token> tokens = List.of();
        CompilationUnit ast = null;
        String formattedAst = null;
        SemanticNode semanticNode = null;
        SemanticAnalysisResult semanticResult = null;

        // Stage 1: Lexical analysis
        long stageStart = System.nanoTime();
        try {
            tokens = lexer.tokenize(request.sourceCode(), diagnostics);
        } catch (CompilerException ex) {
            ensureDiagnosticRecorded(diagnostics, ex.getDiagnostic());
            return failure(
                    request,
                    CompilationStage.LEXICAL_ANALYSIS,
                    tokens,
                    null,
                    null,
                    null,
                    null,
                    diagnostics);
        } finally {
            clock.lex = System.nanoTime() - stageStart;
        }

        // Stage 2: Syntax analysis
        stageStart = System.nanoTime();
        try {
            ast = parser.parse(new ListTokenStream(tokens), diagnostics);
            long parsed = System.nanoTime();
            clock.parse = parsed - stageStart;
            formattedAst = astFormatter.format(ast);
            clock.astFormat = System.nanoTime() - parsed;
        } catch (CompilerException ex) {
            ensureDiagnosticRecorded(diagnostics, ex.getDiagnostic());
            return failure(
                    request,
                    CompilationStage.SYNTAX_ANALYSIS,
                    tokens,
                    null,
                    null,
                    null,
                    null,
                    diagnostics);
        } finally {
            if (clock.parse == CompilationMetrics.NOT_MEASURED) {
                clock.parse = System.nanoTime() - stageStart;      // the parser threw before finishing
            }
        }

        // Stage 3: Semantic analysis and type validation
        stageStart = System.nanoTime();
        try {
            semanticNode = semanticAdapter.adapt(ast);
            semanticResult = semanticAnalyzer.analyze(semanticNode, diagnostics);
        } catch (CompilerException ex) {
            ensureDiagnosticRecorded(diagnostics, ex.getDiagnostic());
            return failure(
                    request,
                    CompilationStage.SEMANTIC_ANALYSIS,
                    tokens,
                    ast,
                    formattedAst,
                    semanticNode,
                    semanticResult,
                    diagnostics);
        } finally {
            clock.semantic = System.nanoTime() - stageStart;
        }

        if (!semanticResult.success() || diagnostics.hasErrors()) {
            return failure(
                    request,
                    CompilationStage.SEMANTIC_ANALYSIS,
                    tokens,
                    ast,
                    formattedAst,
                    semanticNode,
                    semanticResult,
                    diagnostics);
        }

        if (!request.generateAssembly()) {
            return new CompilationResult(
                    true,
                    request.sourceName(),
                    request.targetArchitecture(),
                    Optional.empty(),
                    tokens,
                    Optional.of(ast),
                    Optional.of(formattedAst),
                    Optional.of(semanticNode),
                    Optional.of(semanticResult),
                    Optional.empty(),
                    diagnostics.getDiagnostics());
        }

        // Target compatibility check before code generation
        if (!assemblyGenerator.targetName().equals(request.targetArchitecture())) {
            diagnostics.report(new Diagnostic(
                    DiagnosticCode.GEN_UNSUPPORTED_TARGET,
                    DiagnosticSeverity.ERROR,
                    CompilerPhase.CODE_GENERATION,
                    "Unsupported target architecture '" + request.targetArchitecture()
                            + "' (expected '" + assemblyGenerator.targetName() + "')",
                    null));
            return failure(
                    request,
                    CompilationStage.CODE_GENERATION,
                    tokens,
                    ast,
                    formattedAst,
                    semanticNode,
                    semanticResult,
                    diagnostics);
        }

        // Stage 4: x86 assembly generation
        stageStart = System.nanoTime();
        try {
            String assembly = assemblyGenerator.generate(semanticNode, semanticResult);
            return new CompilationResult(
                    true,
                    request.sourceName(),
                    request.targetArchitecture(),
                    Optional.empty(),
                    tokens,
                    Optional.of(ast),
                    Optional.of(formattedAst),
                    Optional.of(semanticNode),
                    Optional.of(semanticResult),
                    Optional.of(assembly),
                    diagnostics.getDiagnostics());
        } catch (CompilerException ex) {
            ensureDiagnosticRecorded(diagnostics, ex.getDiagnostic());
            return failure(
                    request,
                    CompilationStage.CODE_GENERATION,
                    tokens,
                    ast,
                    formattedAst,
                    semanticNode,
                    semanticResult,
                    diagnostics);
        } finally {
            clock.codegen = System.nanoTime() - stageStart;
        }
    }

    /**
     * Returns the {@link TypeRegistry} configured for this pipeline.
     */
    public TypeRegistry getTypeRegistry() {
        return typeRegistry;
    }

    /**
     * Returns the {@link X86AssemblyGenerator} configured for this pipeline.
     */
    public X86AssemblyGenerator getAssemblyGenerator() {
        return assemblyGenerator;
    }

    private static X86AssemblyGenerator createDefaultAssemblyGenerator() {
        return new X86AssemblyGenerator();
    }

    private static TypeRegistry createDefaultTypeRegistry(X86AssemblyGenerator generator) {
        TypeRegistry registry = new TypeRegistry();
        registry.register(new IntegralTypeParser(generator));
        registry.register(new FloatingPointTypeParser(generator));
        return registry;
    }

    private static void ensureDiagnosticRecorded(DiagnosticCollector collector, Diagnostic diagnostic) {
        if (!collector.getDiagnostics().contains(diagnostic)) {
            collector.report(diagnostic);
        }
    }

    private static CompilationResult failure(
            CompilationRequest request,
            CompilationStage failedStage,
            List<Token> tokens,
            CompilationUnit ast,
            String formattedAst,
            SemanticNode semanticNode,
            SemanticAnalysisResult semanticResult,
            DiagnosticCollector diagnostics) {
        return new CompilationResult(
                false,
                request.sourceName(),
                request.targetArchitecture(),
                Optional.of(failedStage),
                tokens,
                Optional.ofNullable(ast),
                Optional.ofNullable(formattedAst),
                Optional.ofNullable(semanticNode),
                Optional.ofNullable(semanticResult),
                Optional.empty(),
                diagnostics.getDiagnostics());
    }
}
