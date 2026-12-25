package rkcc.compiler.differential;

import java.util.Objects;

/**
 * Independent compilation, toolchain, native execution, and differential comparison
 * telemetry for one {@link CompilerConfiguration}.
 */
public record BackendExecutionRecord(
        CompilerConfiguration configuration,
        DifferentialStatus status,
        boolean rkccCompiled,
        String diagnosticsSummary,
        String assembly,
        boolean assembled,
        boolean linked,
        boolean executed,
        Integer nativeExitCode,
        String stdout,
        String stderr,
        boolean timedOut,
        String detail) {

    public BackendExecutionRecord {
        Objects.requireNonNull(configuration, "configuration must not be null");
        Objects.requireNonNull(status, "status must not be null");
        diagnosticsSummary = diagnosticsSummary == null ? "" : diagnosticsSummary;
        assembly = assembly == null ? "" : assembly;
        stdout = stdout == null ? "" : stdout;
        stderr = stderr == null ? "" : stderr;
        detail = detail == null ? "" : detail;
    }

    public BackendExecutionRecord withComparison(DifferentialStatus newStatus, String newDetail) {
        return new BackendExecutionRecord(
                configuration,
                newStatus,
                rkccCompiled,
                diagnosticsSummary,
                assembly,
                assembled,
                linked,
                executed,
                nativeExitCode,
                stdout,
                stderr,
                timedOut,
                newDetail);
    }
}
