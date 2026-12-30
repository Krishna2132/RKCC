package rkcc.studio.compiler.provider;

import rkcc.compiler.ast.AssignmentNode;
import rkcc.compiler.ast.AstNode;
import rkcc.compiler.ast.BinaryExpressionNode;
import rkcc.compiler.ast.BlockStatementNode;
import rkcc.compiler.ast.BooleanLiteralNode;
import rkcc.compiler.ast.BreakStatementNode;
import rkcc.compiler.ast.CastExpressionNode;
import rkcc.compiler.ast.CharacterLiteralNode;
import rkcc.compiler.ast.CompilationUnit;
import rkcc.compiler.ast.ContinueStatementNode;
import rkcc.compiler.ast.ExpressionStatementNode;
import rkcc.compiler.ast.FloatingPointLiteralNode;
import rkcc.compiler.ast.ForStatementNode;
import rkcc.compiler.ast.IfStatementNode;
import rkcc.compiler.ast.IntegerLiteralNode;
import rkcc.compiler.ast.UnaryExpressionNode;
import rkcc.compiler.ast.UpdateExpressionNode;
import rkcc.compiler.ast.VariableDeclarationNode;
import rkcc.compiler.ast.VariableReferenceNode;
import rkcc.compiler.ast.WhileStatementNode;
import rkcc.compiler.cache.CacheKey;
import rkcc.compiler.cache.CacheStats;
import rkcc.compiler.cache.CompilationCache;
import rkcc.compiler.cache.NativeBuildCache;
import rkcc.compiler.codegen.X86AssemblyGenerator;
import rkcc.compiler.diagnostics.CompilerPhase;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticSeverity;
import rkcc.compiler.graph.CallGraph;
import rkcc.compiler.graph.ControlFlowGraph;
import rkcc.compiler.graph.DependencyGraph;
import rkcc.compiler.integration.CompilerMetrics;
import rkcc.compiler.integration.CompilerPipeline;
import rkcc.compiler.ir.TacFormatter;
import rkcc.compiler.ir.TacProgram;
import rkcc.compiler.lexer.Token;
import rkcc.compiler.metrics.CacheStatus;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.TypedAst;
import rkcc.studio.compiler.acceleration.AccelerationConfiguration;
import rkcc.studio.compiler.acceleration.AccelerationReport;
import rkcc.studio.compiler.acceleration.CacheStatistics;
import rkcc.studio.compiler.artifacts.ExportedAstNode;
import rkcc.studio.compiler.artifacts.ExportedIrArtifact;
import rkcc.studio.compiler.artifacts.ExportedToken;
import rkcc.studio.compiler.benchmark.CompilerStageMetricsSnapshot;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.OptimizationLevel;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.diagnostics.CompilerDiagnostic;
import rkcc.studio.compiler.execution.CompilationRequest;
import rkcc.studio.compiler.optimization.OptimizationConfiguration;
import rkcc.studio.compiler.optimization.OptimizationReport;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reusable in-process bridge connecting RKCC Studio directly to {@link CompilerPipeline},
 * {@link CompilationCache}, typed TAC/graph exports, structured nanosecond {@link rkcc.compiler.metrics.CompilationMetrics},
 * and Linux-only opt-in {@link NativeBuildCache} without per-compile JVM startup overhead.
 */
public final class InProcessRkccCompilerBridge {

    public record InProcessCompileOutput(
        boolean success,
        CompilationStage failedStage,
        String assemblyText,
        List<CompilerDiagnostic> diagnostics,
        List<ExportedToken> tokens,
        ExportedAstNode astRoot,
        List<ExportedIrArtifact> irArtifacts,
        Map<CompilationStage, Double> stageTimingsMs,
        Double compilerReportedTotalMs,
        CompilerStageMetricsSnapshot stageSnapshot,
        AccelerationReport accelerationReport,
        OptimizationReport optimizationReport,
        List<String> executedCommand,
        String stdoutLog
    ) {
    }

    private final CompilationCache compilationCache;
    private final NativeBuildCache nativeBuildCache;
    private final AtomicBoolean warmUpStarted = new AtomicBoolean(false);
    private final AtomicBoolean shutdownRequested = new AtomicBoolean(false);
    private final TacFormatter tacFormatter = new TacFormatter();

    public InProcessRkccCompilerBridge() {
        this(new CompilationCache(), NativeBuildCache.inDefaultLocation());
    }

    public InProcessRkccCompilerBridge(CompilationCache compilationCache, NativeBuildCache nativeBuildCache) {
        this.compilationCache = Objects.requireNonNull(compilationCache, "compilationCache must not be null");
        this.nativeBuildCache = Objects.requireNonNull(nativeBuildCache, "nativeBuildCache must not be null");
    }

    public static boolean shouldUseExternalCli(CompilerConfiguration config) {
        if (config == null) {
            return false;
        }
        return !config.rkccExecutablePath().isBlank()
            || !config.rkccCompilerLocation().isBlank()
            || !config.rkccCapabilitiesFlag().isBlank();
    }

    public void warmUpAsync() {
        if (shutdownRequested.get() || !warmUpStarted.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            if (!shutdownRequested.get()) {
                try {
                    new CompilerPipeline().warmUp();
                } catch (RuntimeException ignored) {
                    // Best-effort JIT warmup only
                }
            }
        }, "rkcc-compiler-warmup");
        t.setDaemon(true);
        t.start();
    }

    public CacheStats cacheStats() {
        return compilationCache.stats();
    }

    public int cacheSize() {
        return compilationCache.size();
    }

    public void clearCache(boolean clearNativeBuildCacheOnLinux) {
        compilationCache.clear();
        if (clearNativeBuildCacheOnLinux) {
            nativeBuildCache.clear();
        }
    }

    public void shutdown() {
        shutdownRequested.set(true);
    }

    public InProcessCompileOutput compile(CompilationRequest request) throws IOException {
        Objects.requireNonNull(request, "request must not be null");
        String sourceText = request.sourceSnapshot() != null
            ? request.sourceSnapshot()
            : Files.readString(request.sourceFile(), StandardCharsets.UTF_8);
        String sourceName = request.sourceFile().getFileName() != null
            ? request.sourceFile().getFileName().toString()
            : request.sourceFile().toString();

        OptimizationConfiguration optCfg = request.optimizationOverride();
        boolean optActive = optCfg != null && optCfg.enabled() && optCfg.level() != OptimizationLevel.NONE;
        rkcc.compiler.ir.OptimizationLevel compilerOptLevel = optActive
            ? rkcc.compiler.ir.OptimizationLevel.STANDARD
            : rkcc.compiler.ir.OptimizationLevel.NONE;
        boolean useTac = optCfg != null && optCfg.useTacBackend();

        AccelerationConfiguration accelCfg = request.accelerationOverride();
        boolean cacheAllowed = accelCfg != null
            && accelCfg.enabled()
            && accelCfg.cachingEnabled()
            && !accelCfg.bypassCache();

        CompilerPipeline pipeline = cacheAllowed
            ? new CompilerPipeline(compilationCache)
            : new CompilerPipeline();

        var backendReq = new rkcc.compiler.integration.CompilationRequest(
            sourceName,
            sourceText,
            true,
            X86AssemblyGenerator.TARGET_NAME,
            compilerOptLevel,
            useTac
        );
        var backendRes = pipeline.compile(backendReq);

        CacheStats statsAfter = compilationCache.stats();
        var accMetrics = backendRes.accelerationMetrics().orElse(rkcc.compiler.metrics.CompilationMetrics.none());

        List<CompilerDiagnostic> diagnostics = mapDiagnostics(backendRes.diagnostics(), request.sourceFile());
        List<ExportedToken> tokens = mapTokens(backendRes.tokens());
        ExportedAstNode astRoot = backendRes.ast().map(unit ->
            mapAstNode(unit, backendRes.semanticResult().map(SemanticAnalysisResult::typedAst).orElse(null))
        ).orElse(null);
        List<ExportedIrArtifact> irArtifacts = buildIrArtifacts(backendRes);

        Map<CompilationStage, Double> stageTimingsMs = accMetrics.isCacheHit()
            ? Map.of()
            : mapStageTimingsMs(accMetrics.stageNanos());

        Double compilerReportedTotalMs = accMetrics.totalNanos() >= 0
            ? rkcc.compiler.metrics.CompilationMetrics.toMillis(accMetrics.totalNanos())
            : null;

        CompilerStageMetricsSnapshot stageSnapshot = toStageSnapshot(accMetrics, backendRes.metrics(), statsAfter);
        AccelerationReport accReport = buildAccelerationReport(cacheAllowed, accMetrics, statsAfter);
        OptimizationReport optReport = buildOptimizationReport(optCfg, optActive, useTac, backendRes.metrics());

        CompilationStage failedStage = backendRes.failedStage()
            .map(InProcessRkccCompilerBridge::mapBackendStage)
            .orElse(backendRes.success() ? CompilationStage.UNKNOWN : CompilationStage.SYNTAX);

        List<String> executedCmd = List.of(
            "in-process",
            CompilerPipeline.class.getSimpleName(),
            "--backend=" + (useTac ? "tac" : "default"),
            optActive ? "-O1" : "-O0",
            "--cache=" + accMetrics.cacheStatus().name().toLowerCase(Locale.ROOT)
        );
        String stdoutLog = accMetrics.toTable();

        return new InProcessCompileOutput(
            backendRes.success(),
            failedStage,
            backendRes.assembly().orElse(null),
            diagnostics,
            tokens,
            astRoot,
            irArtifacts,
            stageTimingsMs,
            compilerReportedTotalMs,
            stageSnapshot,
            accReport,
            optReport,
            executedCmd,
            stdoutLog
        );
    }

    public boolean tryReuseNativeBinary(
        String assemblyText,
        Path nasmExe,
        Path linkerExe,
        Path targetExecutable
    ) {
        if (assemblyText == null || assemblyText.isBlank() || nasmExe == null || linkerExe == null || targetExecutable == null) {
            return false;
        }
        CacheKey key = nativeBuildCacheKey(assemblyText, nasmExe, linkerExe);
        Optional<Path> cached = nativeBuildCache.lookup(key);
        if (cached.isEmpty()) {
            return false;
        }
        try {
            if (targetExecutable.getParent() != null) {
                Files.createDirectories(targetExecutable.getParent());
            }
            Files.copy(cached.get(), targetExecutable, StandardCopyOption.REPLACE_EXISTING);
            return Files.isRegularFile(targetExecutable) && Files.size(targetExecutable) > 0;
        } catch (IOException ex) {
            return false;
        }
    }

    public void storeNativeBinary(
        String assemblyText,
        Path nasmExe,
        Path linkerExe,
        Path builtExecutable
    ) {
        if (assemblyText == null || assemblyText.isBlank() || nasmExe == null || linkerExe == null || builtExecutable == null) {
            return;
        }
        nativeBuildCache.store(nativeBuildCacheKey(assemblyText, nasmExe, linkerExe), builtExecutable);
    }

    private static CacheKey nativeBuildCacheKey(String assemblyText, Path nasmExe, Path linkerExe) {
        return CacheKey.ofParts(
            "studio-native-elf64-v1",
            nasmExe.toString(),
            linkerExe.toString(),
            assemblyText
        );
    }

    public static CompilerStageMetricsSnapshot withNativeTimings(
        CompilerStageMetricsSnapshot existing,
        long nativeAssembleNanos,
        long nativeLinkNanos,
        long nativeRunNanos
    ) {
        if (existing == null) {
            return null;
        }
        Map<String, Long> stages = new LinkedHashMap<>(existing.stageNanos());
        if (nativeAssembleNanos >= 0) {
            stages.put("Native assemble", nativeAssembleNanos);
        }
        if (nativeLinkNanos >= 0) {
            stages.put("Native link", nativeLinkNanos);
        }
        if (nativeRunNanos >= 0) {
            stages.put("Native run", nativeRunNanos);
        }
        return new CompilerStageMetricsSnapshot(
            existing.cacheStatus(),
            stages,
            existing.totalNanos(),
            existing.cacheLookupNanos(),
            existing.originalTotalNanos(),
            existing.frontendNanos(),
            nativeAssembleNanos,
            nativeLinkNanos,
            nativeRunNanos,
            existing.cacheStats(),
            existing.tacInstructionCountBeforeOpt(),
            existing.tacInstructionCountAfterOpt(),
            existing.temporaryVariableCount(),
            existing.dependencyGraphNodeCount(),
            existing.dependencyGraphEdgeCount(),
            existing.cfgNodeCount(),
            existing.cfgEdgeCount(),
            existing.basicBlockCount(),
            existing.callGraphNodeCount(),
            existing.callGraphEdgeCount(),
            existing.formattedTable(),
            existing.formattedJson()
        );
    }

    private static CompilerStageMetricsSnapshot toStageSnapshot(
        rkcc.compiler.metrics.CompilationMetrics m,
        Optional<CompilerMetrics> structuralOpt,
        CacheStats cacheStats
    ) {
        CompilerMetrics s = structuralOpt.orElse(null);
        return new CompilerStageMetricsSnapshot(
            m.cacheStatus(),
            m.isCacheHit() ? Map.of() : m.stageNanos(),
            m.totalNanos(),
            m.cacheLookupNanos(),
            m.originalTotalNanos(),
            m.frontendNanos(),
            m.nativeAssembleNanos(),
            m.nativeLinkNanos(),
            m.nativeRunNanos(),
            cacheStats,
            s != null ? s.tacInstructionCountBeforeOpt() : null,
            s != null ? s.tacInstructionCountAfterOpt() : null,
            s != null ? s.temporaryVariableCount() : null,
            s != null ? s.dependencyGraphNodeCount() : null,
            s != null ? s.dependencyGraphEdgeCount() : null,
            s != null ? s.cfgNodeCount() : null,
            s != null ? s.cfgEdgeCount() : null,
            s != null ? s.basicBlockCount() : null,
            s != null ? s.callGraphNodeCount() : null,
            s != null ? s.callGraphEdgeCount() : null,
            m.toTable(),
            m.toJson()
        );
    }

    private static AccelerationReport buildAccelerationReport(
        boolean cacheAllowed,
        rkcc.compiler.metrics.CompilationMetrics m,
        CacheStats stats
    ) {
        Double lookupOrHitMs = m.isCacheHit() && m.totalNanos() >= 0
            ? rkcc.compiler.metrics.CompilationMetrics.toMillis(m.totalNanos())
            : null;
        Double origMs = m.originalTotalNanos() >= 0
            ? rkcc.compiler.metrics.CompilationMetrics.toMillis(m.originalTotalNanos())
            : (!m.isCacheHit() && m.totalNanos() >= 0
                ? rkcc.compiler.metrics.CompilationMetrics.toMillis(m.totalNanos())
                : null);

        if (!cacheAllowed) {
            return new AccelerationReport(
                true,
                false,
                new CacheStatistics(
                    false,
                    (int) stats.hits(),
                    (int) stats.misses(),
                    stats.lookups() > 0 ? stats.hitRate() * 100.0 : null,
                    stats.size(),
                    null,
                    "Compilation cache bypassed or disabled for this request",
                    List.of(),
                    List.of(),
                    null,
                    origMs
                ),
                List.of(),
                List.of(),
                null,
                null,
                null,
                null,
                null,
                "Cache bypassed (Status: " + m.cacheStatus() + "; live cache entries: " + stats.size() + "/" + stats.maxEntries() + ")."
            );
        }

        boolean hit = m.isCacheHit();
        CacheStatistics cs = new CacheStatistics(
            hit,
            (int) stats.hits(),
            (int) stats.misses(),
            stats.lookups() > 0 ? stats.hitRate() * 100.0 : 0.0,
            stats.size(),
            null,
            "",
            hit ? List.of("Cached CompilationResult (AST + TAC + Graphs + Assembly)") : List.of(),
            hit ? List.of() : List.of("Compiled pipeline stages (cache populated)"),
            lookupOrHitMs,
            origMs
        );
        String summary = hit
            ? String.format(Locale.US, "Cache HIT in %.3f ms (original compile %.3f ms)",
                lookupOrHitMs != null ? lookupOrHitMs : 0.0,
                origMs != null ? origMs : 0.0)
            : String.format(Locale.US, "Cache MISS (compiled in %.3f ms, entries %d/%d)",
                origMs != null ? origMs : 0.0,
                stats.size(), stats.maxEntries());
        return new AccelerationReport(
            true,
            true,
            cs,
            List.of(),
            List.of(),
            null,
            null,
            null,
            null,
            null,
            summary
        );
    }

    private static OptimizationReport buildOptimizationReport(
        OptimizationConfiguration optCfg,
        boolean optActive,
        boolean useTac,
        Optional<CompilerMetrics> structuralOpt
    ) {
        List<String> passes = new ArrayList<>();
        passes.add(useTac ? "tac-backend" : "default-backend");
        if (optActive) {
            passes.add(useTac ? "tac-constant-folding-and-dce" : "semantic-ast-optimization");
        }
        Map<String, String> summaries = new LinkedHashMap<>();
        summaries.put("Backend", useTac ? "Typed TAC Backend" : "Default AST Backend");
        summaries.put("Level", optActive ? "STANDARD (-O1)" : "NONE (-O0)");
        if (structuralOpt.isPresent()) {
            var s = structuralOpt.get();
            if (s.tacInstructionCountBeforeOpt() != null && s.tacInstructionCountAfterOpt() != null) {
                summaries.put("TAC Instructions", s.tacInstructionCountBeforeOpt() + " -> " + s.tacInstructionCountAfterOpt());
            }
        }
        OptimizationLevel level = optCfg != null ? optCfg.level() : OptimizationLevel.NONE;
        if (!optActive) {
            level = OptimizationLevel.NONE;
        }
        return new OptimizationReport(
            true,
            optActive,
            level,
            passes,
            summaries,
            null,
            null,
            "Backend=" + (useTac ? "TAC" : "Default") + ", Optimization=" + level.displayLabel()
        );
    }

    private List<ExportedIrArtifact> buildIrArtifacts(rkcc.compiler.integration.CompilationResult res) {
        List<ExportedIrArtifact> list = new ArrayList<>();
        if (res.tacProgram().isPresent()) {
            TacProgram tac = res.tacProgram().get();
            list.add(new ExportedIrArtifact(
                "tac",
                "Typed TAC (" + tac.instructions().size() + " instructions)",
                tacFormatter.format(tac),
                null
            ));
        }
        if (res.optimizedTacProgram().isPresent()) {
            TacProgram optTac = res.optimizedTacProgram().get();
            list.add(new ExportedIrArtifact(
                "optimized-tac",
                "Optimized TAC (" + optTac.instructions().size() + " instructions)",
                tacFormatter.format(optTac),
                null
            ));
        }
        if (res.controlFlowGraph().isPresent()) {
            ControlFlowGraph cfg = res.controlFlowGraph().get();
            StringBuilder sb = new StringBuilder();
            sb.append("Control Flow Graph: ").append(cfg.sourceName()).append('\n');
            sb.append("  Entry: ").append(cfg.entryBlockId())
                .append("  Exit: ").append(cfg.exitBlockId()).append('\n');
            sb.append("  Blocks: ").append(cfg.blocks().size())
                .append(" (reachable: ").append(cfg.reachableBlockIds().size()).append(")\n");
            sb.append("  Edges: ").append(cfg.edges().size())
                .append("  Back-edges: ").append(cfg.backEdges().size()).append('\n');
            for (var edge : cfg.edges()) {
                sb.append("    ").append(edge).append('\n');
            }
            list.add(new ExportedIrArtifact("cfg", "Control Flow Graph", sb.toString(), null));
        }
        if (res.dependencyGraph().isPresent()) {
            DependencyGraph dep = res.dependencyGraph().get();
            StringBuilder sb = new StringBuilder();
            sb.append("Dependency Graph: ").append(dep.sourceName()).append('\n');
            sb.append("  Nodes: ").append(dep.nodes().size())
                .append("  Edges: ").append(dep.edges().size()).append('\n');
            for (var n : dep.nodes()) {
                sb.append("    [").append(n.blockId()).append("] ").append(n.id()).append(": ").append(n.label()).append('\n');
            }
            list.add(new ExportedIrArtifact("dependency-graph", "Data Dependency Graph", sb.toString(), null));
        }
        if (res.callGraph().isPresent()) {
            CallGraph cg = res.callGraph().get();
            StringBuilder sb = new StringBuilder();
            sb.append("Call Graph: ").append(cg.sourceName()).append('\n');
            sb.append("  Supported: ").append(cg.supported()).append('\n');
            cg.blockedReason().ifPresent(r -> sb.append("  Note: ").append(r).append('\n'));
            list.add(new ExportedIrArtifact("call-graph", "Call Graph", sb.toString(), null));
        }
        return list;
    }

    private static List<CompilerDiagnostic> mapDiagnostics(List<Diagnostic> diagnostics, Path sourceFile) {
        List<CompilerDiagnostic> out = new ArrayList<>();
        for (Diagnostic d : diagnostics) {
            var sev = switch (d.severity()) {
                case ERROR -> rkcc.studio.compiler.diagnostics.DiagnosticSeverity.ERROR;
                case WARNING -> rkcc.studio.compiler.diagnostics.DiagnosticSeverity.WARNING;
                case INFO -> rkcc.studio.compiler.diagnostics.DiagnosticSeverity.INFO;
            };
            int line = d.location().map(l -> l.line()).orElse(0);
            int col = d.location().map(l -> l.column()).orElse(0);
            String details = d.details().orElse("");
            out.add(new CompilerDiagnostic(
                sev,
                d.code().name(),
                sourceFile,
                line,
                col,
                mapPhase(d.phase()),
                d.message(),
                details
            ));
        }
        return out;
    }

    private static List<ExportedToken> mapTokens(List<Token> tokens) {
        List<ExportedToken> out = new ArrayList<>(tokens.size());
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            out.add(new ExportedToken(
                i,
                t.type().name(),
                t.lexeme(),
                t.location().line(),
                t.location().column(),
                t.location().offset()
            ));
        }
        return out;
    }

    private static ExportedAstNode mapAstNode(AstNode node, TypedAst typedAst) {
        if (node == null) {
            return null;
        }
        String kind = node.nodeKind();
        String value = "";
        List<ExportedAstNode> children = new ArrayList<>();
        if (node instanceof CompilationUnit unit) {
            for (var stmt : unit.statements()) {
                children.add(mapAstNode(stmt, typedAst));
            }
        } else if (node instanceof VariableDeclarationNode decl) {
            value = decl.typeName() + " " + decl.name();
            decl.initializer().ifPresent(init -> children.add(mapAstNode(init, typedAst)));
        } else if (node instanceof AssignmentNode assign) {
            value = assign.variableName();
            children.add(mapAstNode(assign.value(), typedAst));
        } else if (node instanceof BreakStatementNode) {
            value = "break";
        } else if (node instanceof ContinueStatementNode) {
            value = "continue";
        } else if (node instanceof ExpressionStatementNode exprStmt) {
            children.add(mapAstNode(exprStmt.expression(), typedAst));
        } else if (node instanceof BlockStatementNode block) {
            for (var stmt : block.statements()) {
                children.add(mapAstNode(stmt, typedAst));
            }
        } else if (node instanceof IfStatementNode ifStmt) {
            children.add(mapAstNode(ifStmt.condition(), typedAst));
            children.add(mapAstNode(ifStmt.thenBranch(), typedAst));
            ifStmt.elseBranch().ifPresent(elseBranch -> children.add(mapAstNode(elseBranch, typedAst)));
        } else if (node instanceof WhileStatementNode whileStmt) {
            children.add(mapAstNode(whileStmt.condition(), typedAst));
            children.add(mapAstNode(whileStmt.body(), typedAst));
        } else if (node instanceof ForStatementNode forStmt) {
            forStmt.initializer().ifPresent(init -> children.add(mapAstNode(init, typedAst)));
            forStmt.condition().ifPresent(cond -> children.add(mapAstNode(cond, typedAst)));
            forStmt.update().ifPresent(upd -> children.add(mapAstNode(upd, typedAst)));
            children.add(mapAstNode(forStmt.body(), typedAst));
        } else if (node instanceof BinaryExpressionNode bin) {
            value = bin.operator().lexeme();
            children.add(mapAstNode(bin.left(), typedAst));
            children.add(mapAstNode(bin.right(), typedAst));
        } else if (node instanceof UnaryExpressionNode un) {
            value = un.operator().lexeme();
            children.add(mapAstNode(un.operand(), typedAst));
        } else if (node instanceof UpdateExpressionNode update) {
            value = update.prefix()
                ? update.operator().lexeme() + update.variableName()
                : update.variableName() + update.operator().lexeme();
        } else if (node instanceof CastExpressionNode cast) {
            value = "(" + cast.targetType() + ")";
            children.add(mapAstNode(cast.operand(), typedAst));
        } else if (node instanceof IntegerLiteralNode intLit) {
            value = intLit.lexeme();
        } else if (node instanceof FloatingPointLiteralNode fpLit) {
            value = fpLit.lexeme();
        } else if (node instanceof CharacterLiteralNode charLit) {
            value = charLit.lexeme();
        } else if (node instanceof BooleanLiteralNode boolLit) {
            value = boolLit.lexeme();
        } else if (node instanceof VariableReferenceNode ref) {
            value = ref.name();
        }

        String resolvedType = typedAst != null
            ? typedAst.typeOf(node).or(node::typeDescriptor).map(t -> t.typeName()).orElse("")
            : node.typeDescriptor().map(t -> t.typeName()).orElse("");

        String constantValue = "";
        if (typedAst != null) {
            Optional<BigInteger> intConst = typedAst.constantOf(node);
            if (intConst.isPresent()) {
                constantValue = intConst.get().toString();
            } else {
                Optional<Double> fpConst = typedAst.floatingConstantOf(node);
                if (fpConst.isPresent()) {
                    constantValue = Double.toString(fpConst.get());
                } else {
                    Optional<Boolean> boolConst = typedAst.booleanConstantOf(node);
                    if (boolConst.isPresent()) {
                        constantValue = Boolean.toString(boolConst.get());
                    }
                }
            }
        }
        int line = node.location().map(l -> l.line()).orElse(0);
        int col = node.location().map(l -> l.column()).orElse(0);
        return new ExportedAstNode(kind, value, resolvedType, constantValue, line, col, children);
    }

    private static Map<CompilationStage, Double> mapStageTimingsMs(Map<String, Long> stageNanos) {
        Map<CompilationStage, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : stageNanos.entrySet()) {
            if (e.getValue() == null || e.getValue() < 0) {
                continue;
            }
            CompilationStage stage = mapMetricStageName(e.getKey());
            out.merge(stage, rkcc.compiler.metrics.CompilationMetrics.toMillis(e.getValue()), Double::sum);
        }
        return out;
    }

    private static CompilationStage mapMetricStageName(String name) {
        return switch (name) {
            case "Lexing" -> CompilationStage.LEXICAL;
            case "Parsing" -> CompilationStage.SYNTAX;
            case "AST formatting" -> CompilationStage.AST;
            case "Semantic analysis" -> CompilationStage.SEMANTIC;
            case "TAC generation", "CFG construction", "Dependency graph", "Call graph",
                 "TAC optimization", "Semantic AST optimization" -> CompilationStage.OPTIMIZATION;
            case "Code generation" -> CompilationStage.CODEGEN;
            case "Native assemble" -> CompilationStage.ASSEMBLER;
            case "Native link" -> CompilationStage.LINKER;
            case "Native run" -> CompilationStage.EXECUTION;
            default -> CompilationStage.UNKNOWN;
        };
    }

    private static CompilationStage mapBackendStage(rkcc.compiler.integration.CompilationStage s) {
        return switch (s) {
            case LEXICAL_ANALYSIS -> CompilationStage.LEXICAL;
            case SYNTAX_ANALYSIS -> CompilationStage.SYNTAX;
            case SEMANTIC_ANALYSIS -> CompilationStage.SEMANTIC;
            case IR_GENERATION, GRAPH_GENERATION -> CompilationStage.OPTIMIZATION;
            case CODE_GENERATION -> CompilationStage.CODEGEN;
        };
    }

    private static CompilationStage mapPhase(CompilerPhase p) {
        return switch (p) {
            case LEXICAL_ANALYSIS -> CompilationStage.LEXICAL;
            case SYNTAX_ANALYSIS -> CompilationStage.SYNTAX;
            case SEMANTIC_ANALYSIS, TYPE_CHECKING -> CompilationStage.SEMANTIC;
            case IR_GENERATION, IR_OPTIMIZATION -> CompilationStage.OPTIMIZATION;
            case CODE_GENERATION -> CompilationStage.CODEGEN;
            case INTERNAL -> CompilationStage.UNKNOWN;
        };
    }
}
