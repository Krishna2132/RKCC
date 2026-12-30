package rkcc.compiler.differential;

/**
 * Explicit outcome classification for differential verification runs.
 * Unexecuted or toolchain-blocked checks are never reported as {@link #PASS}.
 */
public enum DifferentialStatus {
    PASS,
    SEMANTIC_MISMATCH,
    COMPILATION_FAILURE,
    NATIVE_TOOLCHAIN_FAILURE,
    EXECUTION_FAILURE,
    TIMEOUT,
    UNSUPPORTED_FEATURE,
    INVALID_REFERENCE_PROGRAM,
    ENVIRONMENT_UNAVAILABLE,
    NOT_RUN
}
