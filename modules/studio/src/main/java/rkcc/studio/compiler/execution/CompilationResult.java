package rkcc.studio.compiler.execution;

import rkcc.studio.compiler.acceleration.AccelerationReport;
import rkcc.studio.compiler.artifacts.CompilerArtifact;
import rkcc.studio.compiler.artifacts.ExportedAstNode;
import rkcc.studio.compiler.artifacts.ExportedIrArtifact;
import rkcc.studio.compiler.artifacts.ExportedToken;
import rkcc.studio.compiler.benchmark.CompilationMetrics;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.diagnostics.CompilerDiagnostic;
import rkcc.studio.compiler.optimization.OptimizationReport;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable outcome of a compilation run bound to the {@code buildId}, optional document revision,
 * and request sequence that produced every diagnostic, artifact, metric, and stage snapshot.
 */
public record CompilationResult(
    String buildId,
    String providerId,
    String providerDisplayName,
    String compilerVersion,
    TargetPlatform targetPlatform,
    Path sourceFile,
    Path buildDirectory,
    boolean success,
    boolean cancelled,
    int exitCode,
    CompilationStage failedStage,
    Instant startedAt,
    Instant completedAt,
    List<String> executedCommand,
    String standardOutput,
    String standardError,
    List<CompilerDiagnostic> diagnostics,
    List<CompilerArtifact> artifacts,
    String assemblyText,
    Path primaryAssemblyFile,
    List<ExportedToken> tokens,
    ExportedAstNode astRoot,
    List<ExportedIrArtifact> irArtifacts,
    CompilationMetrics metrics,
    AccelerationReport accelerationReport,
    OptimizationReport optimizationReport,
    String summaryMessage,
    UUID documentId,
    long documentRevision,
    String sourceSnapshotHash,
    long requestSequence,
    boolean stale
) {

    public CompilationResult(
        String buildId,
        String providerId,
        String providerDisplayName,
        String compilerVersion,
        TargetPlatform targetPlatform,
        Path sourceFile,
        Path buildDirectory,
        boolean success,
        boolean cancelled,
        int exitCode,
        CompilationStage failedStage,
        Instant startedAt,
        Instant completedAt,
        List<String> executedCommand,
        String standardOutput,
        String standardError,
        List<CompilerDiagnostic> diagnostics,
        List<CompilerArtifact> artifacts,
        String assemblyText,
        Path primaryAssemblyFile,
        List<ExportedToken> tokens,
        ExportedAstNode astRoot,
        List<ExportedIrArtifact> irArtifacts,
        CompilationMetrics metrics,
        AccelerationReport accelerationReport,
        OptimizationReport optimizationReport,
        String summaryMessage
    ) {
        this(
            buildId, providerId, providerDisplayName, compilerVersion, targetPlatform, sourceFile,
            buildDirectory, success, cancelled, exitCode, failedStage, startedAt, completedAt,
            executedCommand, standardOutput, standardError, diagnostics, artifacts, assemblyText,
            primaryAssemblyFile, tokens, astRoot, irArtifacts, metrics, accelerationReport,
            optimizationReport, summaryMessage, null, 0L, "", 0L, false
        );
    }

    public CompilationResult {
        executedCommand = executedCommand == null ? List.of() : List.copyOf(executedCommand);
        standardOutput = standardOutput == null ? "" : standardOutput;
        standardError = standardError == null ? "" : standardError;
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
        artifacts = artifacts == null ? List.of() : List.copyOf(artifacts);
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
        irArtifacts = irArtifacts == null ? List.of() : List.copyOf(irArtifacts);
        summaryMessage = summaryMessage == null ? "" : summaryMessage;
        documentRevision = Math.max(0L, documentRevision);
        sourceSnapshotHash = sourceSnapshotHash == null ? "" : sourceSnapshotHash;
        requestSequence = Math.max(0L, requestSequence);
    }

    public CompilationResult withBinding(UUID docId, long docRevision, String snapshotHash, long reqSequence) {
        return new CompilationResult(
            buildId, providerId, providerDisplayName, compilerVersion, targetPlatform, sourceFile,
            buildDirectory, success, cancelled, exitCode, failedStage, startedAt, completedAt,
            executedCommand, standardOutput, standardError, diagnostics, artifacts, assemblyText,
            primaryAssemblyFile, tokens, astRoot, irArtifacts, metrics, accelerationReport,
            optimizationReport, summaryMessage, docId, docRevision, snapshotHash, reqSequence, stale
        );
    }

    public CompilationResult markStale() {
        if (stale) {
            return this;
        }
        List<CompilerArtifact> staleArtifacts = artifacts.stream().map(CompilerArtifact::markStale).toList();
        return new CompilationResult(
            buildId, providerId, providerDisplayName, compilerVersion, targetPlatform, sourceFile,
            buildDirectory, success, cancelled, exitCode, failedStage, startedAt, completedAt,
            executedCommand, standardOutput, standardError, diagnostics, staleArtifacts, assemblyText,
            primaryAssemblyFile, tokens, astRoot, irArtifacts, metrics, accelerationReport,
            optimizationReport, summaryMessage, documentId, documentRevision, sourceSnapshotHash,
            requestSequence, true
        );
    }

    public boolean matchesDocumentContext(UUID activeDocId, long activeDocRevision, Path activeSourceFile) {
        if (stale) {
            return false;
        }
        if (documentId != null && activeDocId != null && !Objects.equals(documentId, activeDocId)) {
            return false;
        }
        if (documentRevision > 0 && activeDocRevision > 0 && documentRevision != activeDocRevision) {
            return false;
        }
        if (sourceFile != null && activeSourceFile != null
            && !Objects.equals(sourceFile.toAbsolutePath().normalize(), activeSourceFile.toAbsolutePath().normalize())) {
            return false;
        }
        return true;
    }

    public Optional<CompilerArtifact> findRunnableArtifact() {
        if (!success || cancelled || stale) {
            return Optional.empty();
        }
        return artifacts.stream().filter(a -> !a.stale() && a.runnable()).findFirst();
    }

    public Optional<CompilerArtifact> findAssemblyArtifact() {
        return artifacts.stream().filter(a -> a.type() == rkcc.studio.compiler.artifacts.ArtifactType.ASSEMBLY).findFirst();
    }
}
