package rkcc.benchmark;

import compiler.nativecode.NativeBuildResult;
import compiler.nativecode.build.NativeBuilder;
import compiler.nativecode.build.NativeToolchain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Optional native assembler/linker execution provider wrapping {@code modules/nativecode}'s
 * {@link NativeBuilder}. Reports total build wall-clock separately while leaving sub-stage
 * NASM/linker durations {@code null} because {@code NativeBuilder.build} bundles them together.
 */
public final class StandaloneNativeBuilderProvider implements NativeExecutionProvider {

    public static final String PROVIDER_ID = "nativecode-builder";

    private final NativeToolchain toolchain;

    public StandaloneNativeBuilderProvider() {
        this.toolchain = NativeToolchain.detect();
    }

    @Override
    public String id() {
        return PROVIDER_ID;
    }

    @Override
    public boolean isToolchainAvailable() {
        return toolchain.isAvailable();
    }

    @Override
    public String toolchainSummary() {
        return isToolchainAvailable()
                ? "Standalone NativeToolchain available"
                : NativeToolchain.installationHelp(System.getProperty("os.name", "unknown"));
    }

    @Override
    public NativeExecutionReport execute(
            String programName,
            String assemblySource,
            String expectedOutput,
            boolean expectRuntimeFailure) {

        long asmBytes = assemblySource == null ? 0L : assemblySource.getBytes(StandardCharsets.UTF_8).length;
        if (!toolchain.isAvailable()) {
            return new NativeExecutionReport(
                    PROVIDER_ID,
                    VerificationStatus.BLOCKED,
                    false,
                    null, null, null, null,
                    asmBytes, null, null,
                    null, "", "",
                    toolchainSummary());
        }

        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory("rkcc-nb-");
            Path asmFile = tempDir.resolve(programName + ".asm");
            Path exeFile = tempDir.resolve(programName);
            Files.writeString(asmFile, assemblySource.replace("\r\n", "\n"), StandardCharsets.UTF_8);

            NativeBuilder builder = new NativeBuilder();
            long startNs = System.nanoTime();
            NativeBuildResult buildRes = builder.build(asmFile, exeFile, true);
            long totalWallNs = System.nanoTime() - startNs;
            Long exeBytes = Files.isRegularFile(exeFile) ? Files.size(exeFile) : null;

            VerificationStatus status;
            if (!buildRes.isProgramRun()) {
                status = VerificationStatus.EXECUTABLE_GENERATED;
            } else if (expectRuntimeFailure) {
                status = buildRes.getProgramExitCode() != 0
                        ? VerificationStatus.NATIVE_REFERENCE_MATCHED
                        : VerificationStatus.NATIVE_EXECUTED;
            } else if (buildRes.getProgramExitCode() == 0
                    && (expectedOutput == null || buildRes.getProgramOutput().contains(expectedOutput.trim()))) {
                status = VerificationStatus.NATIVE_REFERENCE_MATCHED;
            } else {
                status = VerificationStatus.NATIVE_EXECUTED;
            }

            // Individual NASM vs link vs run nanos stay null because NativeBuilder bundles them in one call.
            return new NativeExecutionReport(
                    PROVIDER_ID,
                    status,
                    true,
                    null,
                    null,
                    totalWallNs,
                    null,
                    asmBytes,
                    null,
                    exeBytes,
                    buildRes.getProgramExitCode(),
                    buildRes.getProgramOutput(),
                    buildRes.getProgramError(),
                    "NativeBuilder wall-clock exit=" + buildRes.getProgramExitCode());
        } catch (IOException | InterruptedException | RuntimeException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new NativeExecutionReport(
                    PROVIDER_ID,
                    VerificationStatus.BLOCKED,
                    true,
                    null, null, null, null,
                    asmBytes, null, null,
                    null, "", ex.getMessage(),
                    "NativeBuilder error: " + ex.getMessage());
        } finally {
            if (tempDir != null) {
                try (Stream<Path> walk = Files.walk(tempDir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
        }
    }
}
