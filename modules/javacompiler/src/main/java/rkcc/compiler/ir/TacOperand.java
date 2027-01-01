package rkcc.compiler.ir;

import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;
import rkcc.compiler.types.BooleanType;
import rkcc.compiler.types.FloatingPointType;
import rkcc.compiler.types.IntegerType;
import rkcc.compiler.types.NumericType;
import rkcc.compiler.types.TypeDescriptor;

/**
 * Strongly typed operand inside a {@link TacInstruction}.
 */
public sealed interface TacOperand
        permits TacOperand.ConstantOperand,
                TacOperand.TempOperand,
                TacOperand.VariableOperand,
                TacOperand.LabelOperand {

    Optional<TypeDescriptor> type();

    String format();

    /** Key used for dependency tracking and value numbering; empty for constants/labels. */
    default Optional<String> storageKey() {
        return Optional.empty();
    }

    /** Compile-time typed boolean, integral, or IEEE 754 floating-point constant. */
    record ConstantOperand(
            TypeDescriptor valueType,
            BigInteger intValue,
            Double floatValue,
            Boolean boolValue,
            String displayLexeme) implements TacOperand {

        public ConstantOperand(
                NumericType numericType,
                BigInteger intValue,
                Double floatValue,
                String displayLexeme) {
            this((TypeDescriptor) numericType, intValue, floatValue, null, displayLexeme);
        }

        public ConstantOperand {
            Objects.requireNonNull(valueType, "valueType must not be null");
            if (valueType == BooleanType.BOOLEAN) {
                if (boolValue == null) {
                    throw new IllegalArgumentException("Boolean constant requires boolValue");
                }
            } else if (valueType instanceof NumericType num) {
                if (num.isIntegral() && intValue == null) {
                    throw new IllegalArgumentException("Integral constant requires intValue");
                }
                if (num.isFloatingPoint() && floatValue == null) {
                    throw new IllegalArgumentException("Floating-point constant requires floatValue");
                }
            } else {
                throw new IllegalArgumentException("Unsupported TAC constant type: " + valueType);
            }
            if (displayLexeme == null || displayLexeme.isBlank()) {
                displayLexeme = defaultLexeme(valueType, intValue, floatValue, boolValue);
            }
        }

        public static ConstantOperand ofIntegral(IntegerType type, BigInteger value) {
            return new ConstantOperand(type, value, null, null, defaultLexeme(type, value, null, null));
        }

        public static ConstantOperand ofFloating(FloatingPointType type, double value) {
            return new ConstantOperand(type, null, value, null, defaultLexeme(type, null, value, null));
        }

        public static ConstantOperand ofBoolean(boolean value) {
            return new ConstantOperand(BooleanType.BOOLEAN, null, null, value, Boolean.toString(value));
        }

        public NumericType numericType() {
            if (!(valueType instanceof NumericType numeric)) {
                throw new IllegalStateException("Constant is not numeric: " + valueType);
            }
            return numeric;
        }

        public boolean asBoolean() {
            if (boolValue == null) {
                throw new IllegalStateException("Constant is not boolean: " + valueType);
            }
            return boolValue;
        }

        @Override
        public Optional<TypeDescriptor> type() {
            return Optional.of(valueType);
        }

        @Override
        public String format() {
            return displayLexeme;
        }

        public double asDouble() {
            return floatValue != null ? floatValue : intValue.doubleValue();
        }

        public float asFloat() {
            return floatValue != null ? floatValue.floatValue() : intValue.floatValue();
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ConstantOperand other)) return false;
            if (!valueType.equals(other.valueType)) return false;
            if (valueType == BooleanType.BOOLEAN) {
                return Objects.equals(boolValue, other.boolValue);
            }
            NumericType numericType = (NumericType) valueType;
            if (numericType.isIntegral()) {
                return Objects.equals(intValue, other.intValue);
            }
            // Bit-exact IEEE 754 equality (distinguishes -0.0 vs +0.0 and compares NaN bits cleanly)
            if (numericType == FloatingPointType.FLOAT) {
                return Float.floatToRawIntBits(floatValue.floatValue())
                        == Float.floatToRawIntBits(other.floatValue.floatValue());
            }
            return Double.doubleToRawLongBits(floatValue)
                    == Double.doubleToRawLongBits(other.floatValue);
        }

        @Override
        public int hashCode() {
            if (valueType == BooleanType.BOOLEAN) {
                return Objects.hash(valueType, boolValue);
            }
            NumericType numericType = (NumericType) valueType;
            if (numericType.isIntegral()) {
                return Objects.hash(numericType, intValue);
            }
            long bits = numericType == FloatingPointType.FLOAT
                    ? Float.floatToRawIntBits(floatValue.floatValue())
                    : Double.doubleToRawLongBits(floatValue);
            return Objects.hash(numericType, bits);
        }

        private static String defaultLexeme(TypeDescriptor type, BigInteger i, Double f, Boolean b) {
            if (type == BooleanType.BOOLEAN) {
                return Boolean.toString(Boolean.TRUE.equals(b));
            }
            if (type instanceof FloatingPointType fp) {
                return fp == FloatingPointType.FLOAT ? Float.toString(f.floatValue()) + "f" : Double.toString(f);
            }
            return type == IntegerType.LONG ? i + "L" : i.toString();
        }
    }

    /** Compiler-generated SSA-like temporary ({@code t0}, {@code t1}, ...). */
    record TempOperand(String name, int id, TypeDescriptor valueType) implements TacOperand {
        public TempOperand {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Temp name must not be blank");
            }
            if (id < 0) {
                throw new IllegalArgumentException("Temp id must be >= 0");
            }
            Objects.requireNonNull(valueType, "valueType must not be null");
            if (!(valueType instanceof NumericType) && valueType != BooleanType.BOOLEAN) {
                throw new IllegalArgumentException("Unsupported TAC temp type: " + valueType);
            }
        }

        public NumericType numericType() {
            if (!(valueType instanceof NumericType numeric)) {
                throw new IllegalStateException("Temp is not numeric: " + valueType);
            }
            return numeric;
        }

        @Override
        public Optional<TypeDescriptor> type() {
            return Optional.of(valueType);
        }

        @Override
        public String format() {
            return name;
        }

        @Override
        public Optional<String> storageKey() {
            return Optional.of("temp:" + name);
        }
    }

    /** Named Java variable scoped uniquely via {@code scopedId}. */
    record VariableOperand(
            String name,
            String scopedId,
            TypeDescriptor valueType,
            boolean rootScope) implements TacOperand {

        public VariableOperand {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Variable name must not be blank");
            }
            if (scopedId == null || scopedId.isBlank()) {
                scopedId = name;
            }
            Objects.requireNonNull(valueType, "valueType must not be null");
            if (!(valueType instanceof NumericType) && valueType != BooleanType.BOOLEAN) {
                throw new IllegalArgumentException("Unsupported TAC variable type: " + valueType);
            }
        }

        public NumericType numericType() {
            if (!(valueType instanceof NumericType numeric)) {
                throw new IllegalStateException("Variable is not numeric: " + valueType);
            }
            return numeric;
        }

        @Override
        public Optional<TypeDescriptor> type() {
            return Optional.of(valueType);
        }

        @Override
        public String format() {
            return scopedId;
        }

        @Override
        public Optional<String> storageKey() {
            return Optional.of("var:" + scopedId);
        }
    }

    /** Basic-block or branch target label. */
    record LabelOperand(String label) implements TacOperand {
        public LabelOperand {
            if (label == null || label.isBlank()) {
                throw new IllegalArgumentException("Label must not be blank");
            }
        }

        @Override
        public Optional<TypeDescriptor> type() {
            return Optional.empty();
        }

        @Override
        public String format() {
            return label;
        }
    }
}
