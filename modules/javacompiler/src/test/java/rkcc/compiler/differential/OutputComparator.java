package rkcc.compiler.differential;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Compares JVM reference output and trap behavior against an executed RKCC
 * {@link BackendExecutionRecord} without arbitrary floating-point tolerances.
 */
public final class OutputComparator {

    public BackendExecutionRecord compare(
            DifferentialTestCase testCase,
            JvmReferenceResult jvm,
            BackendExecutionRecord rkcc) {
        Objects.requireNonNull(testCase, "testCase must not be null");
        Objects.requireNonNull(jvm, "jvm must not be null");
        Objects.requireNonNull(rkcc, "rkcc must not be null");

        if (rkcc.status() != DifferentialStatus.NOT_RUN) {
            return rkcc;
        }
        if (jvm.status() != DifferentialStatus.PASS) {
            return rkcc.withComparison(
                    DifferentialStatus.NOT_RUN,
                    "Skipped comparison because JVM reference status is " + jvm.status());
        }

        if (testCase.expectRuntimeTrap()) {
            return compareTrappingBehavior(jvm, rkcc);
        }

        int exit = rkcc.nativeExitCode() == null ? -1 : rkcc.nativeExitCode();
        if (exit != 0) {
            DifferentialStatus status = rkcc.stderr().contains("/ by zero")
                    ? DifferentialStatus.SEMANTIC_MISMATCH
                    : DifferentialStatus.EXECUTION_FAILURE;
            return rkcc.withComparison(
                    status,
                    "Expected exit code 0 (matching JVM), got " + exit + "; stderr=" + rkcc.stderr().trim());
        }

        return compareNormalOutputs(testCase, jvm, rkcc);
    }

    private BackendExecutionRecord compareTrappingBehavior(
            JvmReferenceResult jvm,
            BackendExecutionRecord rkcc) {
        int nativeExit = rkcc.nativeExitCode() == null ? -1 : rkcc.nativeExitCode();
        if (nativeExit == 0) {
            return rkcc.withComparison(
                    DifferentialStatus.SEMANTIC_MISMATCH,
                    "Expected runtime trap (JVM exit=" + jvm.exitCode()
                            + ", exception=" + jvm.exceptionType() + "), but native executable exited 0 with stdout:\n"
                            + rkcc.stdout());
        }

        boolean jvmDivZero = jvm.stderr().contains("/ by zero")
                || jvm.exceptionType().contains("ArithmeticException");
        boolean nativeDivZero = rkcc.stderr().contains("/ by zero")
                || rkcc.stderr().contains("ArithmeticException");
        if (!jvmDivZero) {
            return rkcc.withComparison(
                    DifferentialStatus.EXECUTION_FAILURE,
                    "JVM failed without ArithmeticException (/ by zero); jvmStderr=" + jvm.stderr().trim());
        }
        if (!nativeDivZero || nativeExit != 1) {
            DifferentialStatus status = nativeExit >= 128
                    ? DifferentialStatus.EXECUTION_FAILURE
                    : DifferentialStatus.SEMANTIC_MISMATCH;
            return rkcc.withComparison(
                    status,
                    "Native exit/stderr did not match RKCC ArithmeticException trap (expected exit=1 with '/ by zero', got exit="
                            + nativeExit + ", stderr=" + rkcc.stderr().trim() + ")");
        }
        return rkcc.withComparison(
                DifferentialStatus.PASS,
                "Matched runtime ArithmeticException trap behavior (jvmExit=" + jvm.exitCode()
                        + ", nativeExit=" + nativeExit + ")");
    }

    private BackendExecutionRecord compareNormalOutputs(
            DifferentialTestCase testCase,
            JvmReferenceResult jvm,
            BackendExecutionRecord rkcc) {
        if (!rkcc.stderr().isBlank()) {
            return rkcc.withComparison(
                    DifferentialStatus.EXECUTION_FAILURE,
                    "Unexpected native stderr output on exit 0: " + rkcc.stderr().trim());
        }
        if (testCase.outputs().isEmpty()) {
            String jvmNorm = jvm.stdout().replace("\r\n", "\n");
            String natNorm = rkcc.stdout().replace("\r\n", "\n");
            if (jvmNorm.equals(natNorm)) {
                return rkcc.withComparison(DifferentialStatus.PASS, "Exact stdout match");
            }
            return rkcc.withComparison(
                    DifferentialStatus.SEMANTIC_MISMATCH,
                    "Stdout mismatch.\nExpected (JVM):\n" + jvmNorm + "\nActual (Native):\n" + natNorm);
        }

        Map<String, String> jvmMap = parseKeyValues(jvm.stdout());
        Map<String, String> natMap = parseKeyValues(rkcc.stdout());
        List<String> diffs = new ArrayList<>();

        for (DifferentialTestCase.OutputVar outVar : testCase.outputs()) {
            String name = outVar.name();
            String jvmVal = jvmMap.get(name);
            String natVal = natMap.get(name);
            if (jvmVal == null) {
                diffs.add(name + ": missing in JVM stdout");
                continue;
            }
            if (natVal == null) {
                diffs.add(name + ": missing in native stdout (expected " + jvmVal + ")");
                continue;
            }
            String diff = compareVariableValue(outVar, jvmVal, natVal, testCase.rawBitsFloatingComparison());
            if (diff != null) {
                diffs.add(diff);
            }
        }

        if (!diffs.isEmpty()) {
            return rkcc.withComparison(
                    DifferentialStatus.SEMANTIC_MISMATCH,
                    "Value mismatch: " + String.join("; ", diffs));
        }

        return rkcc.withComparison(
                DifferentialStatus.PASS,
                "All " + testCase.outputs().size() + " output variables matched JVM reference");
    }

    private static String compareVariableValue(
            DifferentialTestCase.OutputVar outVar,
            String jvmVal,
            String natVal,
            boolean rawBitsMode) {
        String name = outVar.name();
        DifferentialTestCase.VariableKind kind = outVar.kind();

        if (rawBitsMode && kind == DifferentialTestCase.VariableKind.FLOAT) {
            String normJvm = canonicalizeFloatHex(jvmVal);
            String normNat = canonicalizeFloatHex(natVal);
            return normJvm.equals(normNat)
                    ? null
                    : name + " (float bits): expected " + normJvm + ", got " + normNat;
        }
        if (rawBitsMode && kind == DifferentialTestCase.VariableKind.DOUBLE) {
            String normJvm = canonicalizeDoubleHex(jvmVal);
            String normNat = canonicalizeDoubleHex(natVal);
            return normJvm.equals(normNat)
                    ? null
                    : name + " (double bits): expected " + normJvm + ", got " + normNat;
        }

        if (!kind.isFloatingPoint()) {
            return jvmVal.equals(natVal)
                    ? null
                    : name + " (" + kind + "): expected " + jvmVal + ", got " + natVal;
        }

        if (isSpecialFloatText(jvmVal) || isSpecialFloatText(natVal)) {
            return jvmVal.equals(natVal)
                    ? null
                    : name + " (" + kind + "): expected " + jvmVal + ", got " + natVal;
        }

        try {
            if (kind == DifferentialTestCase.VariableKind.FLOAT) {
                float jf = Float.parseFloat(jvmVal);
                float nf = Float.parseFloat(natVal);
                if (Float.floatToIntBits(jf) == Float.floatToIntBits(nf)) {
                    return null;
                }
            } else {
                double jd = Double.parseDouble(jvmVal);
                double nd = Double.parseDouble(natVal);
                if (Double.doubleToLongBits(jd) == Double.doubleToLongBits(nd)) {
                    return null;
                }
            }
        } catch (NumberFormatException ignored) {
            // Fall through to exact mismatch description.
        }
        return name + " (" + kind + "): expected " + jvmVal + ", got " + natVal;
    }

    static String canonicalizeFloatHex(String rawHex) {
        if (rawHex.startsWith("0x") || rawHex.startsWith("0X")) {
            int bits = Integer.parseUnsignedInt(rawHex.substring(2), 16);
            if ((bits & 0x7fffffff) > 0x7f800000) {
                return "0x7fc00000";
            }
            return String.format("0x%08x", bits);
        }
        return rawHex;
    }

    static String canonicalizeDoubleHex(String rawHex) {
        if (rawHex.startsWith("0x") || rawHex.startsWith("0X")) {
            long bits = Long.parseUnsignedLong(rawHex.substring(2), 16);
            if ((bits & 0x7fffffffffffffffL) > 0x7ff0000000000000L) {
                return "0x7ff8000000000000";
            }
            return String.format("0x%016x", bits);
        }
        return rawHex;
    }

    private static boolean isSpecialFloatText(String value) {
        return "0.0".equals(value)
                || "-0.0".equals(value)
                || "Infinity".equals(value)
                || "-Infinity".equals(value)
                || "NaN".equals(value);
    }

    static Map<String, String> parseKeyValues(String stdout) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String line : stdout.replace("\r\n", "\n").split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq > 0) {
                map.put(line.substring(0, eq), line.substring(eq + 1));
            }
        }
        return map;
    }
}
