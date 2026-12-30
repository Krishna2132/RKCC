package rkcc.studio.compiler.provider;

import rkcc.compiler.metrics.CacheStatus;
import rkcc.studio.compiler.acceleration.AccelerationReport;
import rkcc.studio.compiler.artifacts.ArtifactType;
import rkcc.studio.compiler.artifacts.CompilerArtifact;
import rkcc.studio.compiler.artifacts.ExportedAstNode;
import rkcc.studio.compiler.artifacts.ExportedIrArtifact;
import rkcc.studio.compiler.artifacts.ExportedToken;
import rkcc.studio.compiler.benchmark.CompilationMetrics;
import rkcc.studio.compiler.benchmark.CompilerStageMetricsSnapshot;
import rkcc.studio.compiler.capabilities.AccelerationCapabilities;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.CompilerCapabilities;
import rkcc.studio.compiler.capabilities.CompilerCapabilityContractParser;
import rkcc.studio.compiler.capabilities.OptimizationCapabilities;
import rkcc.studio.compiler.capabilities.OptimizationLevel;
import rkcc.studio.compiler.capabilities.OptimizationPass;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.benchmark.ExecutionMetrics;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.diagnostics.CompilerContractResultParser;
import rkcc.studio.compiler.diagnostics.CompilerDiagnostic;
import rkcc.studio.compiler.diagnostics.DiagnosticSeverity;
import rkcc.studio.compiler.execution.CompilationRequest;
import rkcc.studio.compiler.execution.CompilationResult;
import rkcc.studio.compiler.execution.CompilerProcessManager;
import rkcc.studio.compiler.execution.ExecutionRequest;
import rkcc.studio.compiler.execution.ExecutionResult;
import rkcc.studio.compiler.optimization.OptimizationReport;
import rkcc.studio.compiler.toolchain.ToolchainReport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Primary provider integrating the modular RKCC Java Compiler (`rkcc.compiler.integration.CompilerCli`)
 * or developer-configured local RKCC compiler build, supporting JSON stage snapshots (`--json`),
 * x86-64 NASM assembly output (`--output`), capability-gated acceleration/optimization flags, and
 * honest unavailability reporting when not configured locally.
 */
public final class RkccJavaCompilerProvider implements CompilerProvider {

    public static final String ID = "rkcc-java";
    private static final Pattern NASM_ERROR_PATTERN = Pattern.compile("^([^:\\r\\n]+):(\\d+):\\s*(error|warning):\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern START_SYMBOL_PATTERN = Pattern.compile("(?im)(^\\s*global\\s+_start\\b|^\\s*_start\\s*:)");
    private static final Pattern MAIN_SYMBOL_PATTERN = Pattern.compile("(?im)(^\\s*global\\s+main\\b|^\\s*main\\s*:)");

    private final String hostOsName;
    private final InProcessRkccCompilerBridge inProcessBridge;

    public RkccJavaCompilerProvider() {
        this(System.getProperty("os.name", ""), new InProcessRkccCompilerBridge());
    }

    RkccJavaCompilerProvider(String hostOsName) {
        this(hostOsName, new InProcessRkccCompilerBridge());
    }

    RkccJavaCompilerProvider(String hostOsName, InProcessRkccCompilerBridge inProcessBridge) {
        this.hostOsName = hostOsName == null ? "" : hostOsName;
        this.inProcessBridge = java.util.Objects.requireNonNull(inProcessBridge);
    }

    public InProcessRkccCompilerBridge inProcessBridge() {
        return inProcessBridge;
    }

    public void warmUpInProcess() {
        inProcessBridge.warmUpAsync();
    }

    public void shutdown() {
        inProcessBridge.shutdown();
    }

    private boolean isLinuxHost() {
        return hostOsName.toLowerCase(Locale.ROOT).contains("linux");
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "RKCC Java Compiler";
    }

    @Override
    public String description() {
        return "Modular RKCC Java-to-x86-64 NASM compiler (`modules/javacompiler` or local build)";
    }

    @Override
    public CompilerCapabilities detectCapabilities(
        Path workspaceRoot,
        CompilerConfiguration config,
        ToolchainReport toolchain
    ) {
        var rkccTool = toolchain.find("rkcc-java");
        if (rkccTool.isEmpty() || !rkccTool.get().available()) {
            String reason = rkccTool.map(t -> t.statusMessage() + " " + t.setupGuidance())
                .orElse("RKCC Java Compiler is not configured or detected locally.");
            return CompilerCapabilities.unavailable(ID, displayName(), reason.trim());
        }

        boolean wslReady = toolchain.isAvailable("wsl");
        boolean hasLinker = toolchain.isAvailable("ld") || toolchain.isAvailable("gcc");
        boolean linuxNativeTools = isLinuxHost() && toolchain.isAvailable("nasm") && hasLinker;
        boolean canExecNative = linuxNativeTools || wslReady;

        if (InProcessRkccCompilerBridge.shouldUseExternalCli(config)) {
            if (!config.rkccCapabilitiesFlag().isBlank()) {
                try {
                    List<String> probeCmd = new ArrayList<>(baseInvocationCommand(config, toolchain));
                    probeCmd.add(config.rkccCapabilitiesFlag());
                    CompilerProcessManager probeRunner = new CompilerProcessManager();
                    var out = probeRunner.runBlocking(probeCmd, workspaceRoot, "", 5);
                    if (out.completed() && out.exitCode() == 0 && !out.standardOutput().isBlank()) {
                        CompilerCapabilities parsedCaps = CompilerCapabilityContractParser.parse(ID, out.standardOutput());
                        if (linuxNativeTools && parsedCaps.assemblyGeneration() && !parsedCaps.programExecution()) {
                            return new CompilerCapabilities(
                                parsedCaps.schemaVersion(),
                                parsedCaps.compilerId(),
                                parsedCaps.compilerName(),
                                parsedCaps.compilerVersion(),
                                parsedCaps.available(),
                                parsedCaps.unavailableReason(),
                                parsedCaps.sourceCompilation(),
                                parsedCaps.tokenExport(),
                                parsedCaps.astExport(),
                                parsedCaps.semanticExport(),
                                parsedCaps.irExport(),
                                parsedCaps.assemblyGeneration(),
                                true,
                                true,
                                true,
                                parsedCaps.structuredDiagnostics(),
                                parsedCaps.stageProfiling(),
                                parsedCaps.supportedTargets(),
                                parsedCaps.supportedLanguageFeatures(),
                                parsedCaps.acceleration(),
                                parsedCaps.optimization(),
                                parsedCaps.warnings()
                            );
                        }
                        return parsedCaps;
                    }
                } catch (IOException | RuntimeException ignored) {
                    // Fall back honestly to verified baseline CompilerCli capabilities below
                }
            }

            return new CompilerCapabilities(
                CompilerCapabilities.CURRENT_SCHEMA_VERSION,
                ID,
                displayName(),
                rkccTool.get().version(),
                true,
                "",
                true,
                true,
                true,
                true,
                false,
                true,
                canExecNative,
                canExecNative,
                canExecNative,
                true,
                false,
                Set.of(TargetPlatform.LINUX_X86_64),
                List.of("byte", "short", "char", "int", "long", "float", "double", "casts", "arithmetic", "bitwise"),
                AccelerationCapabilities.unsupported(
                    "External RKCC CLI mode active; in-process cache controls apply only to bundled in-process CompilerPipeline."
                ),
                OptimizationCapabilities.unsupported(
                    "External RKCC CLI mode active without --capabilities schema advertisement."
                ),
                canExecNative
                    ? List.of()
                    : List.of("Linux x86-64 ELF64 execution requires WSL or Linux with NASM + ld/gcc; assembly generation stays active.")
            );
        }

        // Bundled in-process CompilerPipeline + CompilationCache + TAC/O1 mode
        return new CompilerCapabilities(
            CompilerCapabilities.CURRENT_SCHEMA_VERSION,
            ID,
            displayName(),
            rkccTool.get().version(),
            true,
            "",
            true,   // sourceCompilation
            true,   // tokenExport
            true,   // astExport
            true,   // semanticExport
            true,   // irExport (TAC, Optimized TAC, CFG, Dependency Graph, Call Graph)
            true,   // assemblyGeneration
            canExecNative,
            canExecNative,
            canExecNative,
            true,   // structuredDiagnostics
            true,   // stageProfiling (nanosecond stage timings & CompilationMetrics)
            Set.of(TargetPlatform.LINUX_X86_64),
            List.of("byte", "short", "char", "int", "long", "float", "double", "casts", "arithmetic", "bitwise"),
            new AccelerationCapabilities(
                true,
                true,
                false,
                false,
                true,
                "", "", "", "", "", "",
                List.of(),
                ""
            ),
            new OptimizationCapabilities(
                true,
                List.of(OptimizationLevel.NONE, OptimizationLevel.STANDARD),
                Map.of(OptimizationLevel.NONE, "-O0", OptimizationLevel.STANDARD, "-O1"),
                List.of(
                    new OptimizationPass(
                        "tac-backend",
                        "Typed TAC Backend",
                        "Lower via typed TAC, CFG, and Dependency Graph",
                        "",
                        false
                    )
                ),
                true,
                true,
                "",
                "",
                ""
            ),
            canExecNative
                ? List.of()
                : List.of("Linux x86-64 ELF64 execution requires WSL or Linux with NASM + ld/gcc; assembly generation stays active.")
        );
    }

    @Override
    public CompilationResult compile(
        CompilationRequest request,
        ToolchainReport toolchain,
        CompilerCapabilities capabilities,
        CompilerProcessManager processManager
    ) {
        Instant started = Instant.now();
        if (!capabilities.available()) {
            return failedResult(
                request, started, List.of(), "", capabilities.unavailableReason(),
                CompilationStage.TOOLCHAIN, List.of(new CompilerDiagnostic(
                    DiagnosticSeverity.ERROR, "RKCC-CFG", request.sourceFile(), 0, 0,
                    CompilationStage.TOOLCHAIN, capabilities.unavailableReason(), capabilities.unavailableReason()
                ))
            );
        }

        try {
            Files.createDirectories(request.buildDirectory());
        } catch (IOException ex) {
            String msg = "Failed to prepare build directory: " + ex.getMessage();
            return failedResult(
                request, started, List.of(), "", msg,
                CompilationStage.TOOLCHAIN, List.of(new CompilerDiagnostic(
                    DiagnosticSeverity.ERROR, "RKCC-IO", request.sourceFile(), 0, 0,
                    CompilationStage.TOOLCHAIN, msg, msg
                ))
            );
        }

        String baseName = stripExtension(request.sourceFile().getFileName().toString());
        Path asmOutput = request.buildDirectory().resolve(baseName + ".asm").toAbsolutePath().normalize();
        Path objectOutput = request.buildDirectory().resolve(baseName + ".o").toAbsolutePath().normalize();
        Path nativeExecutable = request.buildDirectory().resolve(baseName).toAbsolutePath().normalize();

        deleteStaleNativeOutputs(objectOutput, nativeExecutable);

        boolean externalCli = InProcessRkccCompilerBridge.shouldUseExternalCli(request.configuration());
        if (!externalCli) {
            return compileInProcess(request, toolchain, capabilities, processManager, started, asmOutput, objectOutput, nativeExecutable);
        }

        List<String> command = new ArrayList<>(baseInvocationCommand(request.configuration(), toolchain));
        command.add("--input");
        command.add(request.sourceFile().toString());
        command.add("--output");
        command.add(asmOutput.toString());
        command.add("--json");

        // Append capability-gated acceleration flags only when advertised by backend
        appendCapabilityGatedAccelerationFlags(command, request, capabilities);
        // Append capability-gated optimization flags only when advertised by backend
        appendCapabilityGatedOptimizationFlags(command, request, capabilities);
        // Append safe user extra args
        command.addAll(request.safeExtraArgs());

        long totalStartNs = System.nanoTime();
        try {
            var procOut = processManager.runBlocking(
                command,
                request.workspaceRoot() != null ? request.workspaceRoot() : request.buildDirectory(),
                "",
                60
            );

            if (procOut.cancelled()) {
                deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                return new CompilationResult(
                    request.buildId(), ID, displayName(), capabilities.compilerVersion(),
                    request.targetPlatform(), request.sourceFile(), request.buildDirectory(),
                    false, true, procOut.exitCode(), CompilationStage.UNKNOWN,
                    procOut.startedAt(), procOut.completedAt(), command,
                    procOut.standardOutput(), procOut.standardError(),
                    List.of(), List.of(), null, null, List.of(), null, List.of(),
                    CompilationMetrics.editorOnly(procOut.elapsedMs(), 0),
                    AccelerationReport.unavailable("Compilation cancelled."),
                    OptimizationReport.unavailable("Compilation cancelled."),
                    "RKCC Java Compiler execution cancelled."
                );
            }

            CompilerContractResultParser.ParsedBackendPayload parsed = null;
            List<CompilerDiagnostic> diagnostics = new ArrayList<>();
            if (!procOut.standardOutput().isBlank() && procOut.standardOutput().trim().startsWith("{")) {
                try {
                    parsed = CompilerContractResultParser.parseJsonSnapshot(
                        procOut.standardOutput(), request.sourceFile());
                    diagnostics.addAll(parsed.diagnostics());
                } catch (IOException parseEx) {
                    diagnostics.add(new CompilerDiagnostic(
                        DiagnosticSeverity.WARNING, "RKCC-JSON", request.sourceFile(), 0, 0,
                        CompilationStage.UNKNOWN, "Malformed compiler JSON snapshot: " + parseEx.getMessage(),
                        procOut.standardOutput()
                    ));
                }
            }

            boolean succeeded = procOut.exitCode() == 0 && (parsed == null || parsed.success());
            String assemblyText = null;
            Path verifiedAsm = Files.isRegularFile(asmOutput, LinkOption.NOFOLLOW_LINKS) ? asmOutput : null;
            if (verifiedAsm != null) {
                assemblyText = Files.readString(verifiedAsm, StandardCharsets.UTF_8);
            } else if (parsed != null && parsed.assemblyText() != null) {
                assemblyText = parsed.assemblyText();
                Files.writeString(asmOutput, assemblyText, StandardCharsets.UTF_8);
                verifiedAsm = asmOutput;
            }

            List<CompilerArtifact> artifacts = new ArrayList<>();
            long totalBytes = 0;
            if (verifiedAsm != null && Files.isRegularFile(verifiedAsm)) {
                long size = Files.size(verifiedAsm);
                totalBytes += size;
                artifacts.add(new CompilerArtifact(
                    verifiedAsm,
                    ArtifactType.ASSEMBLY,
                    size,
                    Files.getLastModifiedTime(verifiedAsm).toInstant(),
                    request.buildId(),
                    false,
                    false,
                    "RKCC x86-64 NASM assembly"
                ));
            }
            if (!succeeded && diagnostics.isEmpty() && !procOut.standardError().isBlank()) {
                diagnostics.add(new CompilerDiagnostic(
                    DiagnosticSeverity.ERROR, "RKCC-ERR", request.sourceFile(), 0, 0,
                    parsed != null ? parsed.failedStage() : CompilationStage.UNKNOWN,
                    procOut.standardError().trim(), procOut.standardError().trim()
                ));
            }

            Map<CompilationStage, Double> stageTimings = new LinkedHashMap<>();
            if (parsed != null && parsed.stageTimingsMs() != null) {
                stageTimings.putAll(parsed.stageTimingsMs());
            }

            CompilationStage failedStage = parsed != null
                ? parsed.failedStage()
                : (succeeded ? CompilationStage.UNKNOWN : CompilationStage.SYNTAX);
            int finalExitCode = procOut.exitCode();
            Instant finalCompletedAt = procOut.completedAt();
            List<String> finalCommand = new ArrayList<>(command);
            StringBuilder stdoutLog = new StringBuilder(procOut.standardOutput());
            StringBuilder stderrLog = new StringBuilder(procOut.standardError());
            String nativeMissingSummaryNote = "";

            if (!succeeded) {
                deleteStaleNativeOutputs(objectOutput, nativeExecutable);
            } else if (request.requestNativeBuild()
                && request.targetPlatform() == TargetPlatform.LINUX_X86_64
                && verifiedAsm != null
                && isLinuxHost()) {

                Optional<Path> nasmExe = resolveToolExecutable(toolchain, "nasm");
                Optional<Path> ldExe = resolveToolExecutable(toolchain, "ld");
                Optional<Path> gccExe = resolveToolExecutable(toolchain, "gcc");

                if (nasmExe.isEmpty()) {
                    nativeMissingSummaryNote = " (native ELF64 skipped: nasm not found)";
                    diagnostics.add(new CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "RKCC-TOOLCHAIN",
                        verifiedAsm,
                        0,
                        0,
                        CompilationStage.TOOLCHAIN,
                        "NASM assembler ('nasm') is not available; generated assembly only. Install nasm to build ELF64 executables.",
                        "Missing tool: nasm"
                    ));
                } else if (ldExe.isEmpty() && gccExe.isEmpty()) {
                    nativeMissingSummaryNote = " (native ELF64 skipped: linker ld/gcc not found)";
                    diagnostics.add(new CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "RKCC-TOOLCHAIN",
                        verifiedAsm,
                        0,
                        0,
                        CompilationStage.TOOLCHAIN,
                        "No ELF64 linker ('ld' or 'gcc') is available; generated assembly only. Install binutils or gcc to link ELF64 executables.",
                        "Missing tool: ld / gcc"
                    ));
                } else {
                    List<String> asmCmd = List.of(
                        nasmExe.get().toString(),
                        "-f",
                        "elf64",
                        verifiedAsm.toString(),
                        "-o",
                        objectOutput.toString()
                    );
                    var asmOut = processManager.runBlocking(asmCmd, request.buildDirectory(), "", 30);
                    stageTimings.put(CompilationStage.ASSEMBLER, asmOut.elapsedMs());
                    appendOutput(stdoutLog, "[NASM]", asmOut.standardOutput());
                    appendOutput(stderrLog, "[NASM]", asmOut.standardError());
                    finalCompletedAt = asmOut.completedAt();

                    if (asmOut.cancelled()) {
                        deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                        return cancelledResult(
                            request, capabilities, procOut.startedAt(), asmOut.completedAt(),
                            asmCmd, stdoutLog.toString(), stderrLog.toString(),
                            (System.nanoTime() - totalStartNs) / 1_000_000.0,
                            assemblyText, verifiedAsm, parsed, "NASM assembly cancelled."
                        );
                    }

                    boolean objReady = asmOut.completed()
                        && asmOut.exitCode() == 0
                        && Files.isRegularFile(objectOutput, LinkOption.NOFOLLOW_LINKS)
                        && Files.size(objectOutput) > 0;
                    if (!objReady) {
                        deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                        succeeded = false;
                        failedStage = CompilationStage.ASSEMBLER;
                        finalExitCode = asmOut.exitCode() != 0 ? asmOut.exitCode() : -1;
                        finalCommand = asmCmd;
                        addNasmFailureDiagnostics(diagnostics, asmOut.standardError(), verifiedAsm, asmOut.exitCode());
                    } else {
                        long objSize = Files.size(objectOutput);
                        totalBytes += objSize;
                        artifacts.add(new CompilerArtifact(
                            objectOutput,
                            ArtifactType.OBJECT,
                            objSize,
                            Files.getLastModifiedTime(objectOutput).toInstant(),
                            request.buildId(),
                            false,
                            false,
                            "ELF64 relocatable object (nasm -f elf64)"
                        ));

                        List<String> linkCmd = buildLinuxLinkCommand(
                            assemblyText,
                            objectOutput,
                            nativeExecutable,
                            ldExe.orElse(null),
                            gccExe.orElse(null)
                        );
                        var linkOut = processManager.runBlocking(linkCmd, request.buildDirectory(), "", 30);
                        stageTimings.put(CompilationStage.LINKER, linkOut.elapsedMs());
                        appendOutput(stdoutLog, "[LINKER]", linkOut.standardOutput());
                        appendOutput(stderrLog, "[LINKER]", linkOut.standardError());
                        finalCompletedAt = linkOut.completedAt();

                        if (linkOut.cancelled()) {
                            deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                            return cancelledResult(
                                request, capabilities, procOut.startedAt(), linkOut.completedAt(),
                                linkCmd, stdoutLog.toString(), stderrLog.toString(),
                                (System.nanoTime() - totalStartNs) / 1_000_000.0,
                                assemblyText, verifiedAsm, parsed, "Native linking cancelled."
                            );
                        }

                        boolean elfReady = linkOut.completed()
                            && linkOut.exitCode() == 0
                            && Files.isRegularFile(nativeExecutable, LinkOption.NOFOLLOW_LINKS)
                            && Files.size(nativeExecutable) > 0;
                        if (!elfReady) {
                            deleteIfRegular(nativeExecutable);
                            succeeded = false;
                            failedStage = CompilationStage.LINKER;
                            finalExitCode = linkOut.exitCode() != 0 ? linkOut.exitCode() : -1;
                            finalCommand = linkCmd;
                            String linkErr = !linkOut.standardError().isBlank()
                                ? linkOut.standardError().trim()
                                : (!linkOut.standardOutput().isBlank()
                                    ? linkOut.standardOutput().trim()
                                    : "Native linker failed (exit " + linkOut.exitCode() + ").");
                            diagnostics.add(new CompilerDiagnostic(
                                DiagnosticSeverity.ERROR,
                                "RKCC-LD",
                                objectOutput,
                                0,
                                0,
                                CompilationStage.LINKER,
                                linkErr,
                                linkErr
                            ));
                        } else {
                            ensureExecutablePermission(nativeExecutable);
                            long binSize = Files.size(nativeExecutable);
                            totalBytes += binSize;
                            artifacts.add(new CompilerArtifact(
                                nativeExecutable,
                                ArtifactType.NATIVE_EXECUTABLE,
                                binSize,
                                Files.getLastModifiedTime(nativeExecutable).toInstant(),
                                request.buildId(),
                                true,
                                false,
                                "Linux x86-64 ELF64 executable"
                            ));
                        }
                    }
                }
            }

            double totalElapsedMs = (System.nanoTime() - totalStartNs) / 1_000_000.0;
            CompilationMetrics metrics = new CompilationMetrics(
                totalElapsedMs,
                parsed != null ? parsed.compilerReportedTotalMs() : null,
                stageTimings,
                totalBytes
            );

            String summaryMessage = buildSummaryMessage(succeeded, failedStage, finalExitCode, totalElapsedMs, nativeMissingSummaryNote, artifacts);

            return new CompilationResult(
                request.buildId(),
                ID,
                displayName(),
                capabilities.compilerVersion(),
                request.targetPlatform(),
                request.sourceFile(),
                request.buildDirectory(),
                succeeded,
                false,
                finalExitCode,
                failedStage,
                procOut.startedAt(),
                finalCompletedAt,
                finalCommand,
                stdoutLog.toString(),
                stderrLog.toString(),
                diagnostics,
                artifacts,
                assemblyText,
                verifiedAsm,
                parsed != null ? parsed.tokens() : List.of(),
                parsed != null ? parsed.astRoot() : null,
                parsed != null ? parsed.irArtifacts() : List.of(),
                metrics,
                parsed != null && parsed.accelerationReport() != null
                    ? parsed.accelerationReport()
                    : AccelerationReport.unavailable(capabilities.acceleration().unavailableReason()),
                parsed != null && parsed.optimizationReport() != null
                    ? parsed.optimizationReport()
                    : OptimizationReport.unavailable(capabilities.optimization().unavailableReason()),
                summaryMessage
            );
        } catch (IOException ex) {
            deleteStaleNativeOutputs(objectOutput, nativeExecutable);
            return failedResult(
                request, started, command, "", ex.getMessage(), CompilationStage.TOOLCHAIN,
                List.of(new CompilerDiagnostic(
                    DiagnosticSeverity.ERROR, "RKCC-EXEC", request.sourceFile(), 0, 0,
                    CompilationStage.TOOLCHAIN, "Failed to run RKCC compiler: " + ex.getMessage(), ex.getMessage()
                ))
            );
        }
    }

    private CompilationResult compileInProcess(
        CompilationRequest request,
        ToolchainReport toolchain,
        CompilerCapabilities capabilities,
        CompilerProcessManager processManager,
        Instant started,
        Path asmOutput,
        Path objectOutput,
        Path nativeExecutable
    ) {
        long totalStartNs = System.nanoTime();
        try {
            var out = inProcessBridge.compile(request);
            boolean succeeded = out.success();
            CompilationStage failedStage = out.failedStage();
            int finalExitCode = succeeded ? 0 : 1;
            List<String> finalCommand = new ArrayList<>(out.executedCommand());
            List<CompilerDiagnostic> diagnostics = new ArrayList<>(out.diagnostics());
            StringBuilder stdoutLog = new StringBuilder(out.stdoutLog());
            StringBuilder stderrLog = new StringBuilder();
            String assemblyText = out.assemblyText();
            Path verifiedAsm = null;
            List<CompilerArtifact> artifacts = new ArrayList<>();
            long totalBytes = 0;

            if (assemblyText != null && succeeded) {
                Files.writeString(asmOutput, assemblyText, StandardCharsets.UTF_8);
                verifiedAsm = asmOutput;
                long asmSize = Files.size(asmOutput);
                totalBytes += asmSize;
                artifacts.add(new CompilerArtifact(
                    asmOutput,
                    ArtifactType.ASSEMBLY,
                    asmSize,
                    Files.getLastModifiedTime(asmOutput).toInstant(),
                    request.buildId(),
                    false,
                    false,
                    "RKCC x86-64 NASM assembly"
                ));
            }

            Map<CompilationStage, Double> stageTimings = new LinkedHashMap<>(out.stageTimingsMs());
            CompilerStageMetricsSnapshot stageSnapshot = out.stageSnapshot();
            Instant finalCompletedAt = Instant.now();
            String nativeMissingSummaryNote = "";

            if (!succeeded) {
                deleteStaleNativeOutputs(objectOutput, nativeExecutable);
            } else if (request.requestNativeBuild()
                && request.targetPlatform() == TargetPlatform.LINUX_X86_64
                && verifiedAsm != null
                && isLinuxHost()) {

                Optional<Path> nasmExe = resolveToolExecutable(toolchain, "nasm");
                Optional<Path> ldExe = resolveToolExecutable(toolchain, "ld");
                Optional<Path> gccExe = resolveToolExecutable(toolchain, "gcc");

                if (nasmExe.isEmpty()) {
                    nativeMissingSummaryNote = " (native ELF64 skipped: nasm not found)";
                    diagnostics.add(new CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "RKCC-TOOLCHAIN",
                        verifiedAsm,
                        0,
                        0,
                        CompilationStage.TOOLCHAIN,
                        "NASM assembler ('nasm') is not available; generated assembly only. Install nasm to build ELF64 executables.",
                        "Missing tool: nasm"
                    ));
                } else if (ldExe.isEmpty() && gccExe.isEmpty()) {
                    nativeMissingSummaryNote = " (native ELF64 skipped: linker ld/gcc not found)";
                    diagnostics.add(new CompilerDiagnostic(
                        DiagnosticSeverity.WARNING,
                        "RKCC-TOOLCHAIN",
                        verifiedAsm,
                        0,
                        0,
                        CompilationStage.TOOLCHAIN,
                        "No ELF64 linker ('ld' or 'gcc') is available; generated assembly only. Install binutils or gcc to link ELF64 executables.",
                        "Missing tool: ld / gcc"
                    ));
                } else {
                    List<String> linkCmdProbe = buildLinuxLinkCommand(
                        assemblyText, objectOutput, nativeExecutable, ldExe.orElse(null), gccExe.orElse(null));
                    Path linkerExe = Path.of(linkCmdProbe.get(0));
                    boolean nativeCacheEnabled = request.accelerationOverride() != null
                        && request.accelerationOverride().nativeBuildCacheEnabled()
                        && !request.accelerationOverride().bypassCache();

                    if (nativeCacheEnabled && inProcessBridge.tryReuseNativeBinary(
                        assemblyText, nasmExe.get(), linkerExe, nativeExecutable)) {
                        ensureExecutablePermission(nativeExecutable);
                        long binSize = Files.size(nativeExecutable);
                        totalBytes += binSize;
                        artifacts.add(new CompilerArtifact(
                            nativeExecutable,
                            ArtifactType.NATIVE_EXECUTABLE,
                            binSize,
                            Files.getLastModifiedTime(nativeExecutable).toInstant(),
                            request.buildId(),
                            true,
                            false,
                            "Linux x86-64 ELF64 executable (NativeBuildCache hit)"
                        ));
                        nativeMissingSummaryNote = " (native cache hit)";
                        appendOutput(stdoutLog, "[NATIVE CACHE]", "Reused cached ELF64 binary for identical assembly.");
                    } else {
                        List<String> asmCmd = List.of(
                            nasmExe.get().toString(),
                            "-f",
                            "elf64",
                            verifiedAsm.toString(),
                            "-o",
                            objectOutput.toString()
                        );
                        var asmOut = processManager.runBlocking(asmCmd, request.buildDirectory(), "", 30);
                        stageTimings.put(CompilationStage.ASSEMBLER, asmOut.elapsedMs());
                        appendOutput(stdoutLog, "[NASM]", asmOut.standardOutput());
                        appendOutput(stderrLog, "[NASM]", asmOut.standardError());
                        finalCompletedAt = asmOut.completedAt();
                        long assembleNanos = Math.round(asmOut.elapsedMs() * 1_000_000.0);

                        if (asmOut.cancelled()) {
                            deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                            return cancelledResult(
                                request, capabilities, started, asmOut.completedAt(),
                                asmCmd, stdoutLog.toString(), stderrLog.toString(),
                                (System.nanoTime() - totalStartNs) / 1_000_000.0,
                                assemblyText, verifiedAsm, out.tokens(), out.astRoot(), out.irArtifacts(),
                                "NASM assembly cancelled."
                            );
                        }

                        boolean objReady = asmOut.completed()
                            && asmOut.exitCode() == 0
                            && Files.isRegularFile(objectOutput, LinkOption.NOFOLLOW_LINKS)
                            && Files.size(objectOutput) > 0;
                        if (!objReady) {
                            deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                            succeeded = false;
                            failedStage = CompilationStage.ASSEMBLER;
                            finalExitCode = asmOut.exitCode() != 0 ? asmOut.exitCode() : -1;
                            finalCommand = asmCmd;
                            addNasmFailureDiagnostics(diagnostics, asmOut.standardError(), verifiedAsm, asmOut.exitCode());
                        } else {
                            long objSize = Files.size(objectOutput);
                            totalBytes += objSize;
                            artifacts.add(new CompilerArtifact(
                                objectOutput,
                                ArtifactType.OBJECT,
                                objSize,
                                Files.getLastModifiedTime(objectOutput).toInstant(),
                                request.buildId(),
                                false,
                                false,
                                "ELF64 relocatable object (nasm -f elf64)"
                            ));

                            var linkOut = processManager.runBlocking(linkCmdProbe, request.buildDirectory(), "", 30);
                            stageTimings.put(CompilationStage.LINKER, linkOut.elapsedMs());
                            appendOutput(stdoutLog, "[LINKER]", linkOut.standardOutput());
                            appendOutput(stderrLog, "[LINKER]", linkOut.standardError());
                            finalCompletedAt = linkOut.completedAt();
                            long linkNanos = Math.round(linkOut.elapsedMs() * 1_000_000.0);
                            stageSnapshot = InProcessRkccCompilerBridge.withNativeTimings(
                                stageSnapshot, assembleNanos, linkNanos, -1L);

                            if (linkOut.cancelled()) {
                                deleteStaleNativeOutputs(objectOutput, nativeExecutable);
                                return cancelledResult(
                                    request, capabilities, started, linkOut.completedAt(),
                                    linkCmdProbe, stdoutLog.toString(), stderrLog.toString(),
                                    (System.nanoTime() - totalStartNs) / 1_000_000.0,
                                    assemblyText, verifiedAsm, out.tokens(), out.astRoot(), out.irArtifacts(),
                                    "Native linking cancelled."
                                );
                            }

                            boolean elfReady = linkOut.completed()
                                && linkOut.exitCode() == 0
                                && Files.isRegularFile(nativeExecutable, LinkOption.NOFOLLOW_LINKS)
                                && Files.size(nativeExecutable) > 0;
                            if (!elfReady) {
                                deleteIfRegular(nativeExecutable);
                                succeeded = false;
                                failedStage = CompilationStage.LINKER;
                                finalExitCode = linkOut.exitCode() != 0 ? linkOut.exitCode() : -1;
                                finalCommand = linkCmdProbe;
                                String linkErr = !linkOut.standardError().isBlank()
                                    ? linkOut.standardError().trim()
                                    : (!linkOut.standardOutput().isBlank()
                                        ? linkOut.standardOutput().trim()
                                        : "Native linker failed (exit " + linkOut.exitCode() + ").");
                                diagnostics.add(new CompilerDiagnostic(
                                    DiagnosticSeverity.ERROR,
                                    "RKCC-LD",
                                    objectOutput,
                                    0,
                                    0,
                                    CompilationStage.LINKER,
                                    linkErr,
                                    linkErr
                                ));
                            } else {
                                ensureExecutablePermission(nativeExecutable);
                                long binSize = Files.size(nativeExecutable);
                                totalBytes += binSize;
                                artifacts.add(new CompilerArtifact(
                                    nativeExecutable,
                                    ArtifactType.NATIVE_EXECUTABLE,
                                    binSize,
                                    Files.getLastModifiedTime(nativeExecutable).toInstant(),
                                    request.buildId(),
                                    true,
                                    false,
                                    "Linux x86-64 ELF64 executable"
                                ));
                                if (nativeCacheEnabled) {
                                    inProcessBridge.storeNativeBinary(
                                        assemblyText, nasmExe.get(), linkerExe, nativeExecutable);
                                }
                            }
                        }
                    }
                }
            }

            double totalElapsedMs = (System.nanoTime() - totalStartNs) / 1_000_000.0;
            CompilationMetrics metrics = new CompilationMetrics(
                totalElapsedMs,
                out.compilerReportedTotalMs(),
                stageTimings,
                totalBytes,
                stageSnapshot
            );

            String cacheSuffix = stageSnapshot != null && stageSnapshot.cacheStatus() != CacheStatus.NOT_USED
                ? " [" + stageSnapshot.cacheStatus().name() + "]"
                : "";
            String summaryMessage = buildSummaryMessage(
                succeeded, failedStage, finalExitCode, totalElapsedMs, nativeMissingSummaryNote + cacheSuffix, artifacts);

            return new CompilationResult(
                request.buildId(),
                ID,
                displayName(),
                capabilities.compilerVersion(),
                request.targetPlatform(),
                request.sourceFile(),
                request.buildDirectory(),
                succeeded,
                false,
                finalExitCode,
                failedStage,
                started,
                finalCompletedAt,
                finalCommand,
                stdoutLog.toString(),
                stderrLog.toString(),
                diagnostics,
                artifacts,
                assemblyText,
                verifiedAsm,
                out.tokens(),
                out.astRoot(),
                out.irArtifacts(),
                metrics,
                out.accelerationReport(),
                out.optimizationReport(),
                summaryMessage
            );
        } catch (IOException ex) {
            deleteStaleNativeOutputs(objectOutput, nativeExecutable);
            return failedResult(
                request, started, List.of("in-process", "CompilerPipeline"), "", ex.getMessage(),
                CompilationStage.TOOLCHAIN,
                List.of(new CompilerDiagnostic(
                    DiagnosticSeverity.ERROR, "RKCC-IO", request.sourceFile(), 0, 0,
                    CompilationStage.TOOLCHAIN, "Failed to read/write compiler inputs: " + ex.getMessage(), ex.getMessage()
                ))
            );
        }
    }

    private CompilationResult cancelledResult(
        CompilationRequest request,
        CompilerCapabilities capabilities,
        Instant startedAt,
        Instant completedAt,
        List<String> command,
        String stdout,
        String stderr,
        double elapsedMs,
        String assemblyText,
        Path verifiedAsm,
        List<ExportedToken> tokens,
        ExportedAstNode astRoot,
        List<ExportedIrArtifact> irArtifacts,
        String summary
    ) {
        return new CompilationResult(
            request.buildId(), ID, displayName(), capabilities.compilerVersion(),
            request.targetPlatform(), request.sourceFile(), request.buildDirectory(),
            false, true, -1, CompilationStage.UNKNOWN,
            startedAt, completedAt, command,
            stdout, stderr,
            List.of(), List.of(), assemblyText, verifiedAsm,
            tokens != null ? tokens : List.of(),
            astRoot,
            irArtifacts != null ? irArtifacts : List.of(),
            CompilationMetrics.editorOnly(elapsedMs, 0),
            AccelerationReport.unavailable("Compilation cancelled."),
            OptimizationReport.unavailable("Compilation cancelled."),
            summary
        );
    }

    @Override
    public ExecutionResult execute(
        ExecutionRequest request,
        CompilerConfiguration config,
        ToolchainReport toolchain,
        CompilerProcessManager processManager
    ) {
        Path executable = request.artifact().path();
        if (!request.artifact().runnable() || !Files.isRegularFile(executable, LinkOption.NOFOLLOW_LINKS)) {
            return new ExecutionResult(
                request.buildId(), false, false, -1, Instant.now(), Instant.now(), List.of(),
                "", "Native Linux ELF64 assembly cannot execute directly without assembling and linking on Linux/WSL.",
                new ExecutionMetrics(0, null, -1),
                "Execution unavailable: assemble and link ELF64 under Linux/WSL with nasm + ld/gcc."
            );
        }
        if (isLinuxHost()) {
            ensureExecutablePermission(executable);
            if (!Files.isExecutable(executable)) {
                return new ExecutionResult(
                    request.buildId(), false, false, -1, Instant.now(), Instant.now(), List.of(executable.toString()),
                    "", "Native ELF64 binary is not marked executable: " + executable,
                    new ExecutionMetrics(0, null, -1),
                    "Native execution blocked: file lacks execute permission."
                );
            }
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(executable.toString());
        cmd.addAll(request.programArgs());
        try {
            var out = processManager.runBlocking(cmd, request.workingDirectory(), request.standardInput(), 30);
            String summary;
            if (out.cancelled()) {
                summary = "Execution cancelled.";
            } else if (out.timedOut()) {
                summary = "Native execution timed out.";
            } else {
                summary = "Native execution exited with " + out.exitCode();
            }
            return new ExecutionResult(
                request.buildId(),
                out.completed() && out.exitCode() == 0,
                out.cancelled(),
                out.exitCode(),
                out.startedAt(),
                out.completedAt(),
                cmd,
                out.standardOutput(),
                out.standardError(),
                new ExecutionMetrics(out.elapsedMs(), null, out.exitCode()),
                summary
            );
        } catch (IOException ex) {
            return new ExecutionResult(
                request.buildId(), false, false, -1, Instant.now(), Instant.now(), cmd,
                "", ex.getMessage(), new ExecutionMetrics(0, null, -1),
                "Execution failed: " + ex.getMessage()
            );
        }
    }

    private List<String> baseInvocationCommand(CompilerConfiguration config, ToolchainReport toolchain) {
        if (!config.rkccExecutablePath().isBlank()) {
            return List.of(Path.of(config.rkccExecutablePath()).toAbsolutePath().normalize().toString());
        }
        String javaExe = toolchain.find("java")
            .filter(t -> t.available() && t.executableOrLocation() != null)
            .map(t -> t.executableOrLocation().toString())
            .orElse("java");
        Path loc = toolchain.find("rkcc-java")
            .map(t -> t.executableOrLocation())
            .orElse(Path.of(config.rkccCompilerLocation()));
        if (loc != null && loc.getFileName() != null
            && loc.getFileName().toString().toLowerCase().endsWith(".jar")) {
            return List.of(javaExe, "-jar", loc.toString());
        }
        return List.of(javaExe, "-cp", loc.toString(), config.rkccMainClass());
    }

    private static void appendCapabilityGatedAccelerationFlags(
        List<String> command,
        CompilationRequest request,
        CompilerCapabilities capabilities
    ) {
        var accCaps = capabilities.acceleration();
        var accCfg = request.accelerationOverride();
        if (!accCaps.supported() || !accCfg.enabled()) {
            return;
        }
        if (accCaps.caching() && accCfg.cachingEnabled() && !accCaps.cacheFlag().isEmpty()) {
            command.add(accCaps.cacheFlag());
            if (accCfg.cacheDirectory() != null && !accCaps.cacheDirFlag().isEmpty()) {
                command.add(accCaps.cacheDirFlag());
                command.add(accCfg.cacheDirectory().toString());
            }
        }
        if (accCaps.incrementalCompilation() && accCfg.incrementalEnabled() && !accCaps.incrementalFlag().isEmpty()) {
            command.add(accCaps.incrementalFlag());
        }
        if (accCaps.parallelCompilation() && accCfg.parallelEnabled() && !accCaps.parallelFlag().isEmpty()) {
            command.add(accCaps.parallelFlag());
            if (accCfg.workerCount() > 0 && !accCaps.workersFlag().isEmpty()) {
                command.add(accCaps.workersFlag());
                command.add(Integer.toString(accCfg.workerCount()));
            }
        }
        if (accCaps.stageProfiling() && accCfg.stageProfilingEnabled() && !accCaps.profileFlag().isEmpty()) {
            command.add(accCaps.profileFlag());
        }
    }

    private static void appendCapabilityGatedOptimizationFlags(
        List<String> command,
        CompilationRequest request,
        CompilerCapabilities capabilities
    ) {
        var optCaps = capabilities.optimization();
        var optCfg = request.optimizationOverride();
        if (!optCaps.supported() || !optCfg.enabled()) {
            return;
        }
        OptimizationLevel level = optCfg.level();
        if (optCaps.supportedLevels().contains(level) && optCaps.levelFlags().containsKey(level)) {
            command.add(optCaps.levelFlags().get(level));
        }
        if (optCaps.passSelectionSupported()) {
            for (String passId : optCfg.selectedPassIds()) {
                optCaps.supportedPasses().stream()
                    .filter(p -> p.id().equals(passId))
                    .findFirst()
                    .ifPresent(pass -> {
                        if (!pass.cliFlag().isEmpty()) {
                            command.add(pass.cliFlag());
                        } else if (!optCaps.passFlagPrefix().isEmpty()) {
                            command.add(optCaps.passFlagPrefix() + pass.id());
                        }
                    });
            }
        }
        if (optCaps.optimizationReportSupported() && optCfg.requestReport() && !optCaps.reportFlag().isEmpty()) {
            command.add(optCaps.reportFlag());
        }
    }

    private CompilationResult failedResult(
        CompilationRequest req,
        Instant started,
        List<String> cmd,
        String stdout,
        String stderr,
        CompilationStage stage,
        List<CompilerDiagnostic> diags
    ) {
        return new CompilationResult(
            req.buildId(), ID, displayName(), "", req.targetPlatform(),
            req.sourceFile(), req.buildDirectory(), false, false, -1, stage,
            started, Instant.now(), cmd, stdout, stderr, diags, List.of(),
            null, null, List.of(), null, List.of(),
            CompilationMetrics.editorOnly(0, 0),
            AccelerationReport.unavailable(""),
            OptimizationReport.unavailable(""),
            stderr
        );
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static Optional<Path> resolveToolExecutable(ToolchainReport toolchain, String toolId) {
        return toolchain.find(toolId)
            .filter(t -> t.available() && t.executableOrLocation() != null)
            .map(t -> t.executableOrLocation().toAbsolutePath().normalize());
    }

    static List<String> buildLinuxLinkCommand(
        String assemblyText,
        Path objectOutput,
        Path nativeExecutable,
        Path ldExe,
        Path gccExe
    ) {
        String text = assemblyText == null ? "" : assemblyText;
        boolean declaresStart = START_SYMBOL_PATTERN.matcher(text).find();
        boolean declaresMain = MAIN_SYMBOL_PATTERN.matcher(text).find();
        if (!declaresStart && declaresMain && gccExe != null) {
            return List.of(
                gccExe.toString(),
                "-no-pie",
                "-o",
                nativeExecutable.toString(),
                objectOutput.toString(),
                "-lm"
            );
        }
        if (ldExe != null) {
            return List.of(
                ldExe.toString(),
                "-o",
                nativeExecutable.toString(),
                objectOutput.toString()
            );
        }
        return List.of(
            gccExe.toString(),
            "-nostdlib",
            "-no-pie",
            "-o",
            nativeExecutable.toString(),
            objectOutput.toString()
        );
    }

    private static void deleteStaleNativeOutputs(Path objectOutput, Path nativeExecutable) {
        deleteIfRegular(objectOutput);
        deleteIfRegular(nativeExecutable);
    }

    private static void deleteIfRegular(Path path) {
        if (path == null) {
            return;
        }
        try {
            if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Best-effort cleanup before compilation
        }
    }

    private static void ensureExecutablePermission(Path executable) {
        try {
            Set<PosixFilePermission> perms = EnumSet.copyOf(Files.getPosixFilePermissions(executable));
            if (perms.add(PosixFilePermission.OWNER_EXECUTE)) {
                Files.setPosixFilePermissions(executable, perms);
            }
        } catch (UnsupportedOperationException | IOException ignored) {
            executable.toFile().setExecutable(true, true);
        }
    }

    private static void appendOutput(StringBuilder target, String label, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (target.length() > 0 && target.charAt(target.length() - 1) != '\n') {
            target.append('\n');
        }
        target.append(label).append(' ').append(text.trim()).append('\n');
    }

    private static void addNasmFailureDiagnostics(
        List<CompilerDiagnostic> diagnostics,
        String stderr,
        Path asmFile,
        int exitCode
    ) {
        if (stderr != null && !stderr.isBlank()) {
            int added = 0;
            for (String line : stderr.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                Matcher m = NASM_ERROR_PATTERN.matcher(trimmed);
                if (m.matches()) {
                    int lineNo = 0;
                    try {
                        lineNo = Integer.parseInt(m.group(2));
                    } catch (NumberFormatException ignored) {
                        lineNo = 0;
                    }
                    DiagnosticSeverity sev = "warning".equalsIgnoreCase(m.group(3))
                        ? DiagnosticSeverity.WARNING
                        : DiagnosticSeverity.ERROR;
                    diagnostics.add(new CompilerDiagnostic(
                        sev, "NASM", asmFile, lineNo, 0,
                        CompilationStage.ASSEMBLER, m.group(4).trim(), trimmed
                    ));
                    added++;
                }
            }
            if (added > 0) {
                return;
            }
            diagnostics.add(new CompilerDiagnostic(
                DiagnosticSeverity.ERROR, "NASM", asmFile, 0, 0,
                CompilationStage.ASSEMBLER, stderr.trim(), stderr.trim()
            ));
            return;
        }
        diagnostics.add(new CompilerDiagnostic(
            DiagnosticSeverity.ERROR, "NASM", asmFile, 0, 0,
            CompilationStage.ASSEMBLER, "NASM assembly failed (exit " + exitCode + ").",
            "NASM exit " + exitCode
        ));
    }

    private static String buildSummaryMessage(
        boolean succeeded,
        CompilationStage failedStage,
        int exitCode,
        double elapsedMs,
        String nativeMissingSummaryNote,
        List<CompilerArtifact> artifacts
    ) {
        if (succeeded) {
            boolean hasElf = artifacts.stream().anyMatch(a -> a.type() == ArtifactType.NATIVE_EXECUTABLE && a.runnable());
            if (hasElf) {
                return String.format(Locale.ROOT, "RKCC compiled and linked ELF64 binary cleanly in %.1f ms.", elapsedMs);
            }
            return String.format(Locale.ROOT, "RKCC compiled cleanly in %.1f ms.%s", elapsedMs, nativeMissingSummaryNote);
        }
        return switch (failedStage) {
            case ASSEMBLER -> "NASM assembly failed (exit " + exitCode + ").";
            case LINKER -> "Native ELF64 linking failed (exit " + exitCode + ").";
            default -> "RKCC compilation failed (exit " + exitCode + ").";
        };
    }

    private CompilationResult cancelledResult(
        CompilationRequest request,
        CompilerCapabilities capabilities,
        Instant startedAt,
        Instant completedAt,
        List<String> command,
        String stdout,
        String stderr,
        double elapsedMs,
        String assemblyText,
        Path verifiedAsm,
        CompilerContractResultParser.ParsedBackendPayload parsed,
        String summary
    ) {
        return new CompilationResult(
            request.buildId(), ID, displayName(), capabilities.compilerVersion(),
            request.targetPlatform(), request.sourceFile(), request.buildDirectory(),
            false, true, -1, CompilationStage.UNKNOWN,
            startedAt, completedAt, command,
            stdout, stderr,
            List.of(), List.of(), assemblyText, verifiedAsm,
            parsed != null ? parsed.tokens() : List.of(),
            parsed != null ? parsed.astRoot() : null,
            parsed != null ? parsed.irArtifacts() : List.of(),
            CompilationMetrics.editorOnly(elapsedMs, 0),
            AccelerationReport.unavailable("Compilation cancelled."),
            OptimizationReport.unavailable("Compilation cancelled."),
            summary
        );
    }
}
