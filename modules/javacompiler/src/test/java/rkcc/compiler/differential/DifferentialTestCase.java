package rkcc.compiler.differential;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Specification of a single Java differential test program targeting RKCC's supported subset.
 */
public record DifferentialTestCase(
        String id,
        String source,
        List<OutputVar> outputs,
        boolean expectRuntimeTrap,
        boolean rawBitsFloatingComparison,
        Duration timeout) {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

    public enum VariableKind {
        BYTE,
        SHORT,
        CHAR,
        INT,
        LONG,
        FLOAT,
        DOUBLE,
        BOOLEAN;

        public boolean isFloatingPoint() {
            return this == FLOAT || this == DOUBLE;
        }
    }

    public record OutputVar(String name, VariableKind kind) {
        public OutputVar {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("output variable name must not be blank");
            }
            Objects.requireNonNull(kind, "variable kind must not be null");
        }

        public static OutputVar ofByte(String name) {
            return new OutputVar(name, VariableKind.BYTE);
        }

        public static OutputVar ofShort(String name) {
            return new OutputVar(name, VariableKind.SHORT);
        }

        public static OutputVar ofChar(String name) {
            return new OutputVar(name, VariableKind.CHAR);
        }

        public static OutputVar ofInt(String name) {
            return new OutputVar(name, VariableKind.INT);
        }

        public static OutputVar ofLong(String name) {
            return new OutputVar(name, VariableKind.LONG);
        }

        public static OutputVar ofFloat(String name) {
            return new OutputVar(name, VariableKind.FLOAT);
        }

        public static OutputVar ofDouble(String name) {
            return new OutputVar(name, VariableKind.DOUBLE);
        }

        public static OutputVar ofBoolean(String name) {
            return new OutputVar(name, VariableKind.BOOLEAN);
        }
    }

    public DifferentialTestCase {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("test case id must not be blank");
        }
        Objects.requireNonNull(source, "source must not be null");
        outputs = List.copyOf(Objects.requireNonNull(outputs, "outputs must not be null"));
        timeout = timeout == null ? DEFAULT_TIMEOUT : timeout;
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
    }

    public static DifferentialTestCase standard(String id, String source, List<OutputVar> outputs) {
        return new DifferentialTestCase(id, source, outputs, false, false, DEFAULT_TIMEOUT);
    }

    public static DifferentialTestCase rawBits(String id, String source, List<OutputVar> outputs) {
        return new DifferentialTestCase(id, source, outputs, false, true, DEFAULT_TIMEOUT);
    }

    public static DifferentialTestCase trapping(String id, String source, List<OutputVar> outputs) {
        return new DifferentialTestCase(id, source, outputs, true, false, DEFAULT_TIMEOUT);
    }

    public boolean usesFloatingPoint() {
        return rawBitsFloatingComparison
                || outputs.stream().anyMatch(o -> o.kind().isFloatingPoint());
    }
}
