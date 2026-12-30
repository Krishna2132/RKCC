package rkcc.compiler.integration;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import rkcc.compiler.ast.AstFormatter;
import rkcc.compiler.ast.CompilationUnit;
import rkcc.compiler.cache.CacheKey;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.codegen.TacAssemblyGenerator;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.core.TypeRegistry;
import rkcc.compiler.diagnostics.CompilerException;
import rkcc.compiler.diagnostics.CompilerPhase;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticCode;
import rkcc.compiler.diagnostics.DiagnosticCollector;
import rkcc.compiler.diagnostics.DiagnosticSeverity;
import rkcc.compiler.graph.CallGraph;
import rkcc.compiler.graph.CallGraphBuilder;
import rkcc.compiler.graph.ControlFlowGraph;
import rkcc.compiler.graph.ControlFlowGraphBuilder;
import rkcc.compiler.graph.DependencyGraph;
import rkcc.compiler.graph.DependencyGraphBuilder;
import rkcc.compiler.ir.AstToTacGenerator;
import rkcc.compiler.ir.TacOptimizer;
import rkcc.compiler.ir.TacProgram;
import rkcc.compiler.ir.TacValidator;
import rkcc.compiler.lexer.Lexer;
import rkcc.compiler.lexer.ListTokenStream;
import rkcc.compiler.lexer.Token;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.metrics.CompilationMetrics;
import rkcc.compiler.parser.FloatingPointTypeParser;
import rkcc.compiler.parser.IntegralTypeParser;
import rkcc.compiler.parser.BooleanTypeParser;
import rkcc.compiler.parser.Parser;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticAnalyzer;
import rkcc.compiler.semantic.SemanticAstAdapter;
import rkcc.compiler.semantic.SemanticAstOptimizer;
import rkcc.compiler.semantic.SemanticNode;

/**
 * Unified compiler pipeline combining modular PR #10 {@link CompilationPhase} contracts with
 * PR #15 typed TAC/graphs/{@code -O1} optimization and PR #16 {@link CompilationCache} and
 * nanosecond {@link CompilationMetrics}.
 */
public final class CompilerPipeline {

    private final Lexer lexer;
    private final TypeRegistry typeRegistry;
    private final Parser parser;
    private final SemanticAstAdapter semanticAdapter;
    private final SemanticAnalyzer semanticAnalyzer;
    private final SemanticAstOptimizer astOptimizer;
    private final X86AssemblyGenerator assemblyGenerator;
    private final TacAssemblyGenerator tacAssemblyGenerator;
    private final AstToTacGenerator astToTacGenerator;
    private final TacValidator tacValidator;
    private final TacOptimizer tacOptimizer;
    private final DependencyGraphBuilder dependencyGraphBuilder;
    private final ControlFlowGraphBuilder cfgBuilder;
    private final CallGraphBuilder callGraphBuilder;
    private final AstFormatter astFormatter;
    private final LexicalAnalysisPhase lexicalPhase;
    private final SyntaxAnalysisPhase syntaxPhase;
    private final SemanticAnalysisPhase semanticPhase;
    private final CodeGenerationPhase codeGenerationPhase;
    /** Optional result cache; {@code null} means every call runs the full pipeline. */
    private final CompilationCache cache;

    /**
     * Creates a pipeline wired with the default production team implementations
     * and a {@link TypeRegistry} bound to {@link X86AssemblyGenerator}.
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
        this.astOptimizer = new SemanticAstOptimizer();
        this.assemblyGenerator = Objects.requireNonNull(assemblyGenerator, "assemblyGenerator must not be null");
        this.tacAssemblyGenerator = new TacAssemblyGenerator();
        this.astToTacGenerator = new AstToTacGenerator();
        this.tacValidator = new TacValidator();
        this.tacOptimizer = new TacOptimizer();
        this.dependencyGraphBuilder = new DependencyGraphBuilder();
        this.cfgBuilder = new ControlFlowGraphBuilder();
        this.callGraphBuilder = new CallGraphBuilder();
        this.astFormatter = new AstFormatter();
        this.lexicalPhase = new LexicalAnalysisPhase(this.lexer);
        this.syntaxPhase = new SyntaxAnalysisPhase(this.parser, this.astFormatter);
        this.semanticPhase = new SemanticAnalysisPhase(this.semanticAdapter, this.semanticAnalyzer);
        this.codeGenerationPhase = new CodeGenerationPhase(this.assemblyGenerator);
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
            return compileMeasured(request);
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
        CompilationMetrics original = lookup.result().accelerationMetrics().orElse(CompilationMetrics.none());
        return lookup.hit()
                ? lookup.result().withAccelerationMetrics(original.asCacheHit(callNanos))
                : lookup.result().withAccelerationMetrics(original.forCacheMiss(callNanos - computeNanos[0], callNanos));
    }

    /**
     * Runs a tiny integer + floating-point program through every stage (never touching the cache) for JIT warmup.
     */
    public void warmUp() {
        compileMeasured(CompilationRequest.of("warmup",
                "int a = 7; long b = 3L; double d = 1.5; float f = 2.5f; "
                        + "int c = (a + (int) d) * 3 - 1; double r = d * f + b;"));
        compileMeasured(CompilationRequest.of("warmup-invalid", "int x = ;"));
    }

    private CompilationResult compileMeasured(CompilationRequest request) {
        long start = System.nanoTime();
        StageClock clock = new StageClock();
        CompilationResult result = compileStages(request, clock);
        long total = System.nanoTime() - start;
        return result.withAccelerationMetrics(new CompilationMetrics(
                clock.lex, clock.parse, clock.astFormat, clock.semantic,
                clock.tacGen, clock.cfgGen, clock.depGraph, clock.callGraph,
                clock.tacOpt, clock.semanticOpt, clock.codegen, total,
                CacheStatus.NOT_USED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED,
                CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED, CompilationMetrics.NOT_MEASURED));
    }

    private static final class StageClock {
        long lex = CompilationMetrics.NOT_MEASURED;
        long parse = CompilationMetrics.NOT_MEASURED;
        long astFormat = CompilationMetrics.NOT_MEASURED;
        long semantic = CompilationMetrics.NOT_MEASURED;
        long tacGen = CompilationMetrics.NOT_MEASURED;
        long cfgGen = CompilationMetrics.NOT_MEASURED;
        long depGraph = CompilationMetrics.NOT_MEASURED;
        long callGraph = CompilationMetrics.NOT_MEASURED;
        long tacOpt = CompilationMetrics.NOT_MEASURED;
        long semanticOpt = CompilationMetrics.NOT_MEASURED;
        long codegen = CompilationMetrics.NOT_MEASURED;
    }

    private CompilationResult compileStages(CompilationRequest request, StageClock clock) {
        CompilationContext context = new CompilationContext(request);
        DiagnosticCollector diagnostics = context.diagnostics();
        List<Token> tokens = List.of();
        CompilationUnit ast = null;
        String formattedAst = null;
        SemanticNode semanticNode = null;
        SemanticAnalysisResult semanticResult = null;
        TacProgram tacProgram = null;
        TacProgram optimizedTacProgram = null;
        DependencyGraph dependencyGraph = null;
        ControlFlowGraph controlFlowGraph = null;
        CallGraph callGraph = null;

        Long astGenNanos = null;
        Long semanticNanos = null;
        Long tacGenNanos = null;
        Long depGraphNanos = null;
        Long cfgGenNanos = null;
        Long optNanos = null;
        Long asmGenNanos = null;

        // Stage 1: Lexical analysis phase
        long lexStart = System.nanoTime();
        PhaseResult<List<Token>> lexicalResult = lexicalPhase.execute(null, context);
        long lexEnd = System.nanoTime();
        clock.lex = lexEnd - lexStart;
        if (!lexicalResult.success()) {
            return failure(
                    request,
                    CompilationStage.LEXICAL_ANALYSIS,
                    tokens,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                            cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                            dependencyGraph, controlFlowGraph),
                    diagnostics);
        }
        tokens = lexicalResult.output().orElse(List.of());

        // Stage 2: Syntax analysis + separate AST formatting timing
        long parseStart = System.nanoTime();
        long stageStart = parseStart;
        try {
            ast = parser.parse(new ListTokenStream(tokens), diagnostics);
            long parseEnd = System.nanoTime();
            astGenNanos = (lexEnd - lexStart) + (parseEnd - parseStart);
            clock.parse = parseEnd - stageStart;
            formattedAst = astFormatter.format(ast);
            clock.astFormat = System.nanoTime() - parseEnd;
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
                    null,
                    null,
                    null,
                    null,
                    null,
                    buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                            cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                            dependencyGraph, controlFlowGraph),
                    diagnostics);
        } finally {
            if (clock.parse == CompilationMetrics.NOT_MEASURED) {
                clock.parse = System.nanoTime() - stageStart;
            }
        }

        // Stage 3: Semantic analysis phase
        long semStart = System.nanoTime();
        PhaseResult<SemanticPhaseOutput> semPhaseResult = semanticPhase.execute(new SyntaxPhaseOutput(ast, formattedAst), context);
        semanticNanos = System.nanoTime() - semStart;
        clock.semantic = semanticNanos;
        if (semPhaseResult.output().isPresent()) {
            semanticNode = semPhaseResult.output().get().semanticNode();
            semanticResult = semPhaseResult.output().get().semanticResult();
        }
        if (!semPhaseResult.success() || semanticResult == null || !semanticResult.success() || diagnostics.hasErrors()) {
            return failure(
                    request,
                    CompilationStage.SEMANTIC_ANALYSIS,
                    tokens,
                    ast,
                    formattedAst,
                    semanticNode,
                    semanticResult,
                    null,
                    null,
                    null,
                    null,
                    null,
                    buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                            cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                            dependencyGraph, controlFlowGraph),
                    diagnostics);
        }

        // Stage 4-6: Typed TAC, analysis graphs, and post-TAC optimization for supported numeric programs
        boolean tacSupported = AstToTacGenerator.supports(semanticNode);
        if (!tacSupported && request.useTacBackend()) {
            diagnostics.report(new Diagnostic(
                    DiagnosticCode.GEN_UNSUPPORTED_OPERATION,
                    DiagnosticSeverity.ERROR,
                    CompilerPhase.IR_GENERATION,
                    "Typed TAC backend does not yet support boolean expressions or structured control-flow statements; use the default backend.",
                    null));
            return failure(
                    request,
                    CompilationStage.IR_GENERATION,
                    tokens,
                    ast,
                    formattedAst,
                    semanticNode,
                    semanticResult,
                    null,
                    null,
                    null,
                    null,
                    null,
                    buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                            cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                            dependencyGraph, controlFlowGraph),
                    diagnostics);
        }

        if (tacSupported) {
            long tacStart = System.nanoTime();
            tacProgram = astToTacGenerator.generate(semanticNode, semanticResult, request.sourceName());
            tacGenNanos = System.nanoTime() - tacStart;
            clock.tacGen = tacGenNanos;

            TacValidator.ValidationResult irValidation = tacValidator.validate(tacProgram, diagnostics);
            if (!irValidation.valid() || diagnostics.hasErrors()) {
                return failure(
                        request,
                        CompilationStage.IR_GENERATION,
                        tokens,
                        ast,
                        formattedAst,
                        semanticNode,
                        semanticResult,
                        tacProgram,
                        null,
                        null,
                        null,
                        null,
                        buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                                cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                                dependencyGraph, controlFlowGraph),
                        diagnostics);
            }

            // Stage 5: Analysis graphs (CFG, Dependency Graph, Call Graph)
            long cfgStart = System.nanoTime();
            controlFlowGraph = cfgBuilder.build(tacProgram);
            cfgGenNanos = System.nanoTime() - cfgStart;
            clock.cfgGen = cfgGenNanos;

            long depStart = System.nanoTime();
            dependencyGraph = dependencyGraphBuilder.build(tacProgram, controlFlowGraph);
            depGraphNanos = System.nanoTime() - depStart;
            clock.depGraph = depGraphNanos;

            long callStart = System.nanoTime();
            callGraph = callGraphBuilder.buildForProgram(tacProgram);
            clock.callGraph = System.nanoTime() - callStart;

            // Stage 6: Optional post-TAC optimization (-O1)
            if (request.optimizationLevel().isEnabled()) {
                long optStart = System.nanoTime();
                optimizedTacProgram = tacOptimizer.optimize(tacProgram);
                long tacOptDuration = System.nanoTime() - optStart;
                optNanos = tacOptDuration;
                clock.tacOpt = tacOptDuration;

                TacValidator.ValidationResult optValidation =
                        tacValidator.validate(optimizedTacProgram, diagnostics);
                if (!optValidation.valid() || diagnostics.hasErrors()) {
                    return failure(
                            request,
                            CompilationStage.IR_GENERATION,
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
                            buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                                    cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                                    dependencyGraph, controlFlowGraph),
                            diagnostics);
                }
            }
        }

        if (!request.generateAssembly()) {
            CompilerMetrics metrics = buildMetrics(
                    astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                    cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                    dependencyGraph, controlFlowGraph);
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
                    Optional.ofNullable(tacProgram),
                    Optional.ofNullable(optimizedTacProgram),
                    Optional.ofNullable(dependencyGraph),
                    Optional.ofNullable(controlFlowGraph),
                    Optional.ofNullable(callGraph),
                    Optional.of(metrics),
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
                    tacProgram,
                    optimizedTacProgram,
                    dependencyGraph,
                    controlFlowGraph,
                    callGraph,
                    buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                            cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                            dependencyGraph, controlFlowGraph),
                    diagnostics);
        }

        // Stage 7: x86-64 assembly generation (CodeGenerationPhase at -O0; TAC backend or AST optimizer at -O1)
        stageStart = System.nanoTime();
        try {
            String assembly;
            if (request.useTacBackend()) {
                TacProgram activeTac = optimizedTacProgram != null ? optimizedTacProgram : tacProgram;
                assembly = tacAssemblyGenerator.generate(
                        activeTac,
                        X86AssemblyGenerator.OutputMode.DEFAULT,
                        request.optimizationLevel());
                long cgEnd = System.nanoTime();
                asmGenNanos = cgEnd - stageStart;
                clock.codegen = asmGenNanos;
            } else if (request.optimizationLevel().isEnabled()) {
                long semOptStart = System.nanoTime();
                SemanticAstOptimizer.OptimizedProgram optimized =
                        astOptimizer.optimize(semanticNode, semanticResult.typedAst());
                SemanticAnalysisResult optimizedAnalysis = new SemanticAnalysisResult(
                        optimized.typedAst(),
                        semanticResult.visibleSymbols(),
                        semanticResult.diagnostics());
                long semOptDuration = System.nanoTime() - semOptStart;
                clock.semanticOpt = semOptDuration;
                optNanos = (optNanos == null ? 0L : optNanos) + semOptDuration;

                stageStart = System.nanoTime();
                rkcc.compiler.semantic.OptimizationLevel semOptLevel =
                        rkcc.compiler.semantic.OptimizationLevel.STANDARD;
                assembly = assemblyGenerator.generate(
                        optimized.program(),
                        optimizedAnalysis,
                        X86AssemblyGenerator.OutputMode.DEFAULT,
                        semOptLevel);
                long cgEnd = System.nanoTime();
                asmGenNanos = cgEnd - stageStart;
                clock.codegen = asmGenNanos;
            } else {
                PhaseResult<String> cgResult = codeGenerationPhase.execute(
                        new SemanticPhaseOutput(semanticNode, semanticResult), context);
                long cgEnd = System.nanoTime();
                asmGenNanos = cgEnd - stageStart;
                clock.codegen = asmGenNanos;
                if (!cgResult.success() || cgResult.output().isEmpty()) {
                    return failure(
                            request,
                            CompilationStage.CODE_GENERATION,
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
                            buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                                    cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                                    dependencyGraph, controlFlowGraph),
                            diagnostics);
                }
                assembly = cgResult.output().get();
            }
            CompilerMetrics metrics = buildMetrics(
                    astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                    cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                    dependencyGraph, controlFlowGraph);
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
                    Optional.ofNullable(tacProgram),
                    Optional.ofNullable(optimizedTacProgram),
                    Optional.ofNullable(dependencyGraph),
                    Optional.ofNullable(controlFlowGraph),
                    Optional.ofNullable(callGraph),
                    Optional.of(metrics),
                    Optional.of(assembly),
                    diagnostics.getDiagnostics());
        } catch (CompilerException ex) {
            asmGenNanos = System.nanoTime() - stageStart;
            ensureDiagnosticRecorded(diagnostics, ex.getDiagnostic());
            return failure(
                    request,
                    CompilationStage.CODE_GENERATION,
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
                    buildMetrics(astGenNanos, semanticNanos, tacGenNanos, depGraphNanos,
                            cfgGenNanos, optNanos, asmGenNanos, tacProgram, optimizedTacProgram,
                            dependencyGraph, controlFlowGraph),
                    diagnostics);
        } finally {
            if (clock.codegen == CompilationMetrics.NOT_MEASURED) {
                clock.codegen = System.nanoTime() - stageStart;
            }
        }
    }

    /** Returns the {@link TypeRegistry} configured for this pipeline. */
    public TypeRegistry getTypeRegistry() {
        return typeRegistry;
    }

    /** Returns the {@link X86AssemblyGenerator} configured for this pipeline. */
    public X86AssemblyGenerator getAssemblyGenerator() {
        return assemblyGenerator;
    }

    public LexicalAnalysisPhase getLexicalPhase() {
        return lexicalPhase;
    }

    public SyntaxAnalysisPhase getSyntaxPhase() {
        return syntaxPhase;
    }

    public SemanticAnalysisPhase getSemanticPhase() {
        return semanticPhase;
    }

    public CodeGenerationPhase getCodeGenerationPhase() {
        return codeGenerationPhase;
    }

    private static X86AssemblyGenerator createDefaultAssemblyGenerator() {
        return new X86AssemblyGenerator();
    }

    private static TypeRegistry createDefaultTypeRegistry(X86AssemblyGenerator generator) {
        TypeRegistry registry = new TypeRegistry();
        registry.register(new IntegralTypeParser(generator));
        registry.register(new FloatingPointTypeParser(generator));
        registry.register(new BooleanTypeParser(generator));
        return registry;
    }

    private static void ensureDiagnosticRecorded(DiagnosticCollector collector, Diagnostic diagnostic) {
        if (!collector.getDiagnostics().contains(diagnostic)) {
            collector.report(diagnostic);
        }
    }

    private static CompilerMetrics buildMetrics(
            Long astGenNanos,
            Long semanticNanos,
            Long tacGenNanos,
            Long depGraphNanos,
            Long cfgGenNanos,
            Long optNanos,
            Long asmGenNanos,
            TacProgram tacProgram,
            TacProgram optimizedTacProgram,
            DependencyGraph dependencyGraph,
            ControlFlowGraph controlFlowGraph) {
        return new CompilerMetrics(
                astGenNanos,
                semanticNanos,
                tacGenNanos,
                depGraphNanos,
                cfgGenNanos,
                null,
                optNanos,
                asmGenNanos,
                tacProgram == null ? null : tacProgram.instructions().size(),
                optimizedTacProgram == null ? null : optimizedTacProgram.instructions().size(),
                tacProgram == null ? null : tacProgram.temporaryCount(),
                dependencyGraph == null ? null : dependencyGraph.nodes().size(),
                dependencyGraph == null ? null : dependencyGraph.edges().size(),
                controlFlowGraph == null ? null : controlFlowGraph.blocks().size(),
                controlFlowGraph == null ? null : controlFlowGraph.edges().size(),
                tacProgram == null ? null : tacProgram.basicBlocks().size(),
                null,
                null);
    }

    private static CompilationResult failure(
            CompilationRequest request,
            CompilationStage failedStage,
            List<Token> tokens,
            CompilationUnit ast,
            String formattedAst,
            SemanticNode semanticNode,
            SemanticAnalysisResult semanticResult,
            TacProgram tacProgram,
            TacProgram optimizedTacProgram,
            DependencyGraph dependencyGraph,
            ControlFlowGraph controlFlowGraph,
            CallGraph callGraph,
            CompilerMetrics metrics,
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
                Optional.ofNullable(tacProgram),
                Optional.ofNullable(optimizedTacProgram),
                Optional.ofNullable(dependencyGraph),
                Optional.ofNullable(controlFlowGraph),
                Optional.ofNullable(callGraph),
                Optional.ofNullable(metrics),
                Optional.empty(),
                diagnostics.getDiagnostics());
    }
}
