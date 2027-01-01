package rkcc.benchmark;

/**
 * Granular verification level achieved during differential &amp; native execution validation.
 * JVM-only checks never claim native correctness.
 */
public enum VerificationStatus {
    REFERENCE_ONLY_VALIDATED,
    ASSEMBLY_GENERATED,
    OBJECT_GENERATED,
    EXECUTABLE_GENERATED,
    NATIVE_EXECUTED,
    NATIVE_REFERENCE_MATCHED,
    COMPILE_REJECTED,
    UNSUPPORTED,
    BLOCKED
}
