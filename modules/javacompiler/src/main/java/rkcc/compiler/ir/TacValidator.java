package rkcc.compiler.ir;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import rkcc.compiler.diagnostics.CompilerPhase;
import rkcc.compiler.diagnostics.Diagnostic;
import rkcc.compiler.diagnostics.DiagnosticCode;
import rkcc.compiler.diagnostics.DiagnosticCollector;
import rkcc.compiler.diagnostics.DiagnosticSeverity;
import rkcc.compiler.diagnostics.SourceLocation;
import rkcc.compiler.types.BooleanType;
import rkcc.compiler.types.IntegerType;
import rkcc.compiler.types.NumericType;
import rkcc.compiler.types.TypeDescriptor;

/**
 * Validates structural, scoping, temporary, label, branch-target, and type invariants of a
 * {@link TacProgram}.
 */
public final class TacValidator {

    public record ValidationResult(boolean valid, List<Diagnostic> diagnostics) {
        public ValidationResult {
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics must not be null"));
        }
    }

    public ValidationResult validate(TacProgram program) {
        return validate(program, null);
    }

    public ValidationResult validate(TacProgram program, DiagnosticCollector sink) {
        Objects.requireNonNull(program, "program must not be null");
        List<Diagnostic> errors = new ArrayList<>();
        Set<String> declaredVars = new HashSet<>(program.declaredVariables());
        Set<String> definedTemps = new HashSet<>();
        Map<String, TypeDescriptor> tempTypes = new HashMap<>();
        Set<String> definedLabels = new HashSet<>();

        // Pass 1: label definitions and duplicate label checks
        for (TacInstruction insn : program.instructions()) {
            if (insn.opcode() == TacOpcode.LABEL) {
                if (insn.operands().size() != 1 || !(insn.operands().get(0) instanceof TacOperand.LabelOperand lbl)) {
                    record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                            "Malformed LABEL instruction at index " + insn.index(), loc(insn));
                    continue;
                }
                if (!definedLabels.add(lbl.label())) {
                    record(errors, sink, DiagnosticCode.IR_INVALID_BRANCH_TARGET,
                            "Duplicate label '" + lbl.label() + "' at index " + insn.index(), loc(insn));
                }
            }
        }

        // Pass 2: arity, destination validity, temporary/variable definition, types, branch targets
        for (TacInstruction insn : program.instructions()) {
            TacOpcode op = insn.opcode();
            SourceLocation loc = loc(insn);

            if (op == TacOpcode.NOP || op == TacOpcode.LABEL) {
                if (insn.destination().isPresent()) {
                    record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                            op + " must not have a destination at index " + insn.index(), loc);
                }
                continue;
            }

            if (op == TacOpcode.JUMP) {
                validateBranchTarget(insn, 0, definedLabels, errors, sink);
                continue;
            }
            if (op == TacOpcode.BRANCH_IF_TRUE || op == TacOpcode.BRANCH_IF_FALSE) {
                if (insn.operands().size() != 2) {
                    record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                            op + " expects 2 operands at index " + insn.index(), loc);
                    continue;
                }
                TacOperand condOp = insn.operands().get(0);
                validateOperandDefined(condOp, insn, declaredVars, definedTemps, tempTypes, errors, sink);
                TypeDescriptor condType = condOp.type().orElse(null);
                if (condType != null && condType != BooleanType.BOOLEAN && !(condType instanceof IntegerType)) {
                    record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                            op + " requires boolean or integral condition, found " + condType.typeName(), loc);
                }
                validateBranchTarget(insn, 1, definedLabels, errors, sink);
                continue;
            }

            // Value-producing instruction
            if (insn.destination().isEmpty() || insn.resultType().isEmpty()) {
                record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                        "Instruction " + op + " at index " + insn.index() + " requires destination and resultType", loc);
                continue;
            }

            TacOperand dst = insn.destination().get();
            TypeDescriptor resultType = insn.resultType().get();
            if (!(dst instanceof TacOperand.TempOperand || dst instanceof TacOperand.VariableOperand)) {
                record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                        "Invalid destination operand '" + dst.format() + "' at index " + insn.index(), loc);
                continue;
            }
            TypeDescriptor dstType = dst.type().orElse(null);
            if (!resultType.equals(dstType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Destination type " + dstType + " does not match resultType " + resultType
                                + " at index " + insn.index(), loc);
            }

            int expectedArity = op.isBinary() ? 2 : 1;
            if (insn.operands().size() != expectedArity) {
                record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                        op + " expects " + expectedArity + " operand(s) but got " + insn.operands().size()
                                + " at index " + insn.index(), loc);
                continue;
            }

            for (TacOperand operand : insn.operands()) {
                validateOperandDefined(operand, insn, declaredVars, definedTemps, tempTypes, errors, sink);
            }

            validateOpcodeTypes(insn, resultType, errors, sink);

            if (dst instanceof TacOperand.TempOperand temp) {
                definedTemps.add(temp.name());
                tempTypes.put(temp.name(), resultType);
            } else if (dst instanceof TacOperand.VariableOperand varOp) {
                declaredVars.add(varOp.scopedId());
            }
        }

        return new ValidationResult(errors.isEmpty(), errors);
    }

    private static void validateOperandDefined(
            TacOperand operand,
            TacInstruction insn,
            Set<String> declaredVars,
            Set<String> definedTemps,
            Map<String, TypeDescriptor> tempTypes,
            List<Diagnostic> errors,
            DiagnosticCollector sink) {
        SourceLocation loc = loc(insn);
        if (operand instanceof TacOperand.LabelOperand) {
            record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                    "Unexpected label operand in value instruction at index " + insn.index(), loc);
            return;
        }
        if (operand instanceof TacOperand.TempOperand temp) {
            if (!definedTemps.contains(temp.name())) {
                record(errors, sink, DiagnosticCode.IR_UNDEFINED_TEMP,
                        "Temporary '" + temp.name() + "' used before definition at index " + insn.index(), loc);
            } else {
                TypeDescriptor defType = tempTypes.get(temp.name());
                if (defType != null && !defType.equals(temp.valueType())) {
                    record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                            "Temporary '" + temp.name() + "' type mismatch: expected "
                                    + defType + " but got " + temp.valueType(), loc);
                }
            }
        } else if (operand instanceof TacOperand.VariableOperand varOp) {
            if (!declaredVars.contains(varOp.scopedId())) {
                record(errors, sink, DiagnosticCode.IR_VALIDATION_ERROR,
                        "Variable '" + varOp.scopedId() + "' used before declaration at index " + insn.index(), loc);
            }
        }
    }

    private static void validateOpcodeTypes(
            TacInstruction insn,
            TypeDescriptor resultType,
            List<Diagnostic> errors,
            DiagnosticCollector sink) {
        TacOpcode op = insn.opcode();
        SourceLocation loc = loc(insn);

        boolean isBooleanBitwise = (op == TacOpcode.BIT_AND || op == TacOpcode.BIT_OR || op == TacOpcode.BIT_XOR)
                && resultType == BooleanType.BOOLEAN;
        if (op.isIntegralOnly() && !isBooleanBitwise) {
            if (!(resultType instanceof NumericType numRes) || !numRes.isIntegral()) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Integral-only opcode " + op + " has non-integral resultType " + resultType, loc);
            }
            for (TacOperand operand : insn.operands()) {
                if (operand.type().isEmpty()
                        || !(operand.type().get() instanceof NumericType numOp)
                        || !numOp.isIntegral()) {
                    record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                            "Integral-only opcode " + op + " received non-integral operand " + operand.format(), loc);
                }
            }
        }

        if (op == TacOpcode.LOGICAL_NOT) {
            TypeDescriptor srcType = insn.operands().get(0).type().orElse(null);
            if (resultType != BooleanType.BOOLEAN || srcType != BooleanType.BOOLEAN) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "LOGICAL_NOT requires boolean operand and resultType, got " + srcType + " -> " + resultType, loc);
            }
            return;
        }

        if (op.isRelational()) {
            if (resultType != BooleanType.BOOLEAN) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Relational opcode " + op + " requires boolean resultType, got " + resultType, loc);
            }
            TypeDescriptor leftType = insn.operands().get(0).type().orElse(null);
            TypeDescriptor rightType = insn.operands().get(1).type().orElse(null);
            if (leftType == null || !leftType.equals(rightType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Relational opcode " + op + " requires matching promoted operand types, got "
                                + leftType + " and " + rightType, loc);
            } else if (leftType == BooleanType.BOOLEAN && op != TacOpcode.EQ && op != TacOpcode.NE) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Relational opcode " + op + " cannot be applied to boolean operands", loc);
            } else if (leftType != BooleanType.BOOLEAN && !(leftType instanceof NumericType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Relational opcode " + op + " unsupported operand type " + leftType, loc);
            }
            return;
        }

        if (op == TacOpcode.CAST) {
            TypeDescriptor srcType = insn.operands().get(0).type().orElse(null);
            if (!(resultType instanceof NumericType) || !(srcType instanceof NumericType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "CAST requires numeric source and target types, got " + srcType + " -> " + resultType, loc);
            }
            return;
        }

        if (op == TacOpcode.ASSIGN || op == TacOpcode.NEG || op == TacOpcode.UNARY_PLUS || op == TacOpcode.BIT_NOT) {
            TypeDescriptor srcType = insn.operands().get(0).type().orElse(null);
            if (!resultType.equals(srcType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        op + " operand type " + srcType + " does not match resultType " + resultType, loc);
            }
            if (op != TacOpcode.ASSIGN && !(resultType instanceof NumericType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        op + " requires numeric resultType, got " + resultType, loc);
            }
        } else if (op.isBinary()) {
            if (!isBooleanBitwise && !(resultType instanceof NumericType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Binary arithmetic opcode " + op + " requires numeric resultType, got " + resultType, loc);
            }
            TypeDescriptor leftType = insn.operands().get(0).type().orElse(null);
            TypeDescriptor rightType = insn.operands().get(1).type().orElse(null);
            if (op.isShift()) {
                if (!(leftType instanceof IntegerType) || !(rightType instanceof IntegerType)) {
                    record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                            "Shift opcode " + op + " requires integral operands", loc);
                } else if (!resultType.equals(leftType)) {
                    record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                            "Shift resultType " + resultType + " must match left operand type " + leftType, loc);
                }
            } else if (!resultType.equals(leftType) || !resultType.equals(rightType)) {
                record(errors, sink, DiagnosticCode.IR_TYPE_MISMATCH,
                        "Binary opcode " + op + " requires matching promoted types ("
                                + leftType + ", " + rightType + " -> " + resultType + ")", loc);
            }
        }
    }

    private static void validateBranchTarget(
            TacInstruction insn,
            int operandPos,
            Set<String> definedLabels,
            List<Diagnostic> errors,
            DiagnosticCollector sink) {
        if (insn.operands().size() <= operandPos
                || !(insn.operands().get(operandPos) instanceof TacOperand.LabelOperand lbl)) {
            record(errors, sink, DiagnosticCode.IR_INVALID_BRANCH_TARGET,
                    "Missing branch target label at index " + insn.index(), loc(insn));
            return;
        }
        if (!definedLabels.contains(lbl.label())) {
            record(errors, sink, DiagnosticCode.IR_INVALID_BRANCH_TARGET,
                    "Branch to undefined label '" + lbl.label() + "' at index " + insn.index(), loc(insn));
        }
    }

    private static SourceLocation loc(TacInstruction insn) {
        return insn.metadata().sourceLocation().orElse(null);
    }

    private static void record(
            List<Diagnostic> errors,
            DiagnosticCollector sink,
            DiagnosticCode code,
            String message,
            SourceLocation loc) {
        Diagnostic diagnostic = new Diagnostic(
                code, DiagnosticSeverity.ERROR, CompilerPhase.IR_GENERATION, message, loc);
        errors.add(diagnostic);
        if (sink != null) {
            sink.report(diagnostic);
        }
    }
}
