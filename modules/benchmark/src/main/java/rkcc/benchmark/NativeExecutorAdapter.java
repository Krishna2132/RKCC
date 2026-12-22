package rkcc.benchmark;

import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionException;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.codegen.ToolchainAvailability;

/**
 * Executes compiled NASM assembly natively when Linux x86-64 / WSL NASM+ld+gcc tools are
 * installed, and cleanly reports toolchain unavailability on Windows without fake timings.
 */
public final class NativeExecutorAdapter {

    public record NativeRunOutcome(
            boolean available,
            boolean executed,
            boolean zeroExit,
            Long totalNativeExecNanos,
            String stdout,
            String message) {
    }

    public NativeRunOutcome executeIfAvailable(String programName, String assemblyText) {
        ToolchainAvailability availability = new NativeToolchainDetector().detect();
        if (!availability.available()) {
            return new NativeRunOutcome(false, false, false, null, "", availability.summary());
        }
        try {
            NativeExecutionService service = new NativeExecutionService();
            long startNs = System.nanoTime();
            AssemblyExecutionResult result = service.execute(new AssemblyExecutionRequest(programName, assemblyText));
            long elapsedNs = System.nanoTime() - startNs;
            return new NativeRunOutcome(
                    true,
                    true,
                    result.succeededZeroExit(),
                    elapsedNs,
                    result.stdout(),
                    result.succeededZeroExit() ? "Native exit 0" : "Native exit " + result.exitCode());
        } catch (NativeExecutionException ex) {
            return new NativeRunOutcome(true, false, false, null, "", ex.getMessage());
        }
    }
}
