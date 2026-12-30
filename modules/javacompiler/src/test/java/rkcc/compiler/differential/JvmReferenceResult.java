package rkcc.compiler.differential;

import java.util.Objects;

/**
 * Captured outcome from compiling and executing a reference test program
 * via {@code javac} and the host JVM.
 */
public record JvmReferenceResult(
        DifferentialStatus status,
        int javacExitCode,
        String javacStderr,
        int exitCode,
        String stdout,
        String stderr,
        boolean timedOut,
        String exceptionType) {

    public JvmReferenceResult {
        Objects.requireNonNull(status, "status must not be null");
        javacStderr = javacStderr == null ? "" : javacStderr;
        stdout = stdout == null ? "" : stdout;
        stderr = stderr == null ? "" : stderr;
        exceptionType = exceptionType == null ? "" : exceptionType;
    }
}
