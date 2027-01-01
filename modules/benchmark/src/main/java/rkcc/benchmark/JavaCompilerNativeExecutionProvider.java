package rkcc.benchmark;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionException;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ProcessExecutionResult;
import rkcc.compiler.codegen.ToolchainAvailability;

/**
 * Primary native execution provider wrapping {@link NativeExecutionService} from
 * {@code modules/javacompiler}. Records real per-stage NASM, linker, and binary durations
 * when Linux x86-64 / WSL tools exist, and reports {@link VerificationStatus#BLOCKED} cleanly on Windows.
 */
public final class JavaCompilerNativeExecutionProvider implements NativeExecutionProvider {

    public static final String PROVIDER_ID = "javacompiler-native-exec";

    private final ToolchainAvailability availability;
    private final NativeExecutionService executionService;

    public JavaCompilerNativeExecutionProvider() {
        this(new NativeToolchainDetector().detect());
    }

    public JavaCompilerNativeExecutionProvider(ToolchainAvailability availability) {
        this.availability = Objects.requireNonNull(availability);
        this.executionService = new NativeExecutionService();
    }

    @Override
    public String id() {
        return PROVIDER_ID;
    }

    @Override
    public boolean isToolchainAvailable() {
        return availability.available();
    }

    @Override
    public String toolchainSummary() {
        return availability.summary();
    }

    @Override
    public NativeExecutionReport execute(
            String programName,
            String assemblySource,
            String expectedOutput,
            boolean expectRuntimeFailure) {

        long asmBytes = assemblySource == null ? 0L : assemblySource.getBytes(StandardCharsets.UTF_8).length;
        if (!availability.available()) {
            return new NativeExecutionReport(
                    PROVIDER_ID,
                    VerificationStatus.BLOCKED,
                    false,
                    null, null, null, null,
                    asmBytes, null, null,
                    null, "", "",
                    availability.summary());
        }
        try {
            AssemblyExecutionResult res = executionService.execute(
                    new AssemblyExecutionRequest(programName, assemblySource));
            Long asmNs = res.assembleResult().map(r -> r.duration().toNanos()).orElse(null);
            Long linkNs = res.linkResult().map(r -> r.duration().toNanos()).orElse(null);
            Long runNs = res.runResult().map(r -> r.duration().toNanos()).orElse(null);
            Long buildTotalNs = (asmNs != null && linkNs != null)
                    ? (asmNs + linkNs)
                    : (asmNs != null ? asmNs : res.totalDuration().toNanos());

            VerificationStatus status;
            if (!res.assembled()) {
                status = VerificationStatus.ASSEMBLY_GENERATED;
            } else if (!res.linked()) {
                status = VerificationStatus.OBJECT_GENERATED;
            } else if (!res.executed()) {
                status = VerificationStatus.EXECUTABLE_GENERATED;
            } else if (expectRuntimeFailure) {
                boolean trapped = res.exitCode() != 0;
                status = trapped ? VerificationStatus.NATIVE_REFERENCE_MATCHED : VerificationStatus.NATIVE_EXECUTED;
            } else if (res.exitCode() == 0 && matchesExpected(expectedOutput, res.stdout())) {
                status = VerificationStatus.NATIVE_REFERENCE_MATCHED;
            } else {
                status = VerificationStatus.NATIVE_EXECUTED;
            }

            return new NativeExecutionReport(
                    PROVIDER_ID,
                    status,
                    true,
                    asmNs,
                    linkNs,
                    buildTotalNs,
                    runNs,
                    asmBytes,
                    null,
                    null,
                    res.exitCode(),
                    res.stdout(),
                    res.stderr(),
                    res.runResult().map(ProcessExecutionResult::succeeded).orElse(false)
                            ? "Native ELF64 exit=0"
                            : ("Native ELF64 exit=" + res.exitCode()));
        } catch (NativeExecutionException ex) {
            return new NativeExecutionReport(
                    PROVIDER_ID,
                    VerificationStatus.BLOCKED,
                    true,
                    null, null, null, null,
                    asmBytes, null, null,
                    null, "", ex.getMessage(),
                    ex.getMessage());
        }
    }

    private static boolean matchesExpected(String expectedOutput, String stdout) {
        if (expectedOutput == null || expectedOutput.isBlank()) {
            return true;
        }
        return stdout != null && stdout.contains(expectedOutput.trim());
    }
}
