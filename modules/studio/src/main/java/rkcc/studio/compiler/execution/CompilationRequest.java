package rkcc.studio.compiler.execution;

import rkcc.studio.compiler.acceleration.AccelerationConfiguration;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.optimization.OptimizationConfiguration;
import rkcc.studio.editor.DocumentModel;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable request describing a single compiler invocation bound to an explicit build ID,
 * optional active document identity/revision, and optional in-memory source snapshot.
 */
public record CompilationRequest(
    String buildId,
    String providerId,
    Path sourceFile,
    Path workspaceRoot,
    Path buildDirectory,
    TargetPlatform targetPlatform,
    CompilerConfiguration configuration,
    AccelerationConfiguration accelerationOverride,
    OptimizationConfiguration optimizationOverride,
    boolean requestNativeBuild,
    boolean benchmarkMode,
    UUID documentId,
    long documentRevision,
    String sourceSnapshot,
    String sourceSnapshotHash
) {

    public CompilationRequest(
        String buildId,
        String providerId,
        Path sourceFile,
        Path workspaceRoot,
        Path buildDirectory,
        TargetPlatform targetPlatform,
        CompilerConfiguration configuration,
        AccelerationConfiguration accelerationOverride,
        OptimizationConfiguration optimizationOverride,
        boolean requestNativeBuild,
        boolean benchmarkMode
    ) {
        this(
            buildId,
            providerId,
            sourceFile,
            workspaceRoot,
            buildDirectory,
            targetPlatform,
            configuration,
            accelerationOverride,
            optimizationOverride,
            requestNativeBuild,
            benchmarkMode,
            null,
            0L,
            null,
            ""
        );
    }

    public CompilationRequest {
        buildId = (buildId == null || buildId.isBlank()) ? UUID.randomUUID().toString() : buildId;
        providerId = Objects.requireNonNull(providerId, "providerId must not be null").trim();
        sourceFile = Objects.requireNonNull(sourceFile, "sourceFile must not be null").toAbsolutePath().normalize();
        workspaceRoot = workspaceRoot != null ? workspaceRoot.toAbsolutePath().normalize() : null;
        buildDirectory = Objects.requireNonNull(buildDirectory, "buildDirectory must not be null")
            .toAbsolutePath().normalize();
        targetPlatform = targetPlatform == null ? TargetPlatform.LINUX_X86_64 : targetPlatform;
        configuration = configuration == null ? CompilerConfiguration.defaults() : configuration;
        accelerationOverride = accelerationOverride != null
            ? accelerationOverride : configuration.acceleration();
        optimizationOverride = optimizationOverride != null
            ? optimizationOverride : configuration.optimization();
        documentRevision = Math.max(0L, documentRevision);
        if (sourceSnapshot != null && (sourceSnapshotHash == null || sourceSnapshotHash.isBlank())) {
            sourceSnapshotHash = DocumentModel.sha256Hex(sourceSnapshot);
        } else {
            sourceSnapshotHash = sourceSnapshotHash == null ? "" : sourceSnapshotHash.trim();
        }
    }

    public CompilationRequest withDocumentSnapshot(UUID docId, long docRevision, String snapshot) {
        return new CompilationRequest(
            buildId,
            providerId,
            sourceFile,
            workspaceRoot,
            buildDirectory,
            targetPlatform,
            configuration,
            accelerationOverride,
            optimizationOverride,
            requestNativeBuild,
            benchmarkMode,
            docId,
            docRevision,
            snapshot,
            snapshot != null ? DocumentModel.sha256Hex(snapshot) : sourceSnapshotHash
        );
    }

    public static CompilationRequest create(
        String providerId,
        Path sourceFile,
        Path workspaceRoot,
        CompilerConfiguration config,
        boolean requestNativeBuild
    ) {
        CompilerConfiguration safeCfg = config != null ? config : CompilerConfiguration.defaults();
        Path buildDir = safeCfg.resolveSafeBuildDirectory(workspaceRoot, sourceFile);
        return new CompilationRequest(
            UUID.randomUUID().toString(),
            providerId,
            sourceFile,
            workspaceRoot,
            buildDir,
            safeCfg.targetPlatform(),
            safeCfg,
            safeCfg.acceleration(),
            safeCfg.optimization(),
            requestNativeBuild,
            false
        );
    }

    public List<String> safeExtraArgs() {
        return configuration.extraCompilerArgs();
    }
}
