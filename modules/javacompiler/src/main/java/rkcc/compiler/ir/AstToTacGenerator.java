package rkcc.compiler.ir;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import rkcc.compiler.diagnostics.SourceLocation;
import rkcc.compiler.semantic.SemanticAnalysisResult;
import rkcc.compiler.semantic.SemanticNode;
import rkcc.compiler.semantic.TypedAst;
import rkcc.compiler.types.BooleanType;
import rkcc.compiler.types.FloatingPointLiteralParser;
import rkcc.compiler.types.FloatingPointType;
import rkcc.compiler.types.IntegerPromotion;
import rkcc.compiler.types.IntegerType;
import rkcc.compiler.types.NumericType;
import rkcc.compiler.types.NumericTypePromotion;
import rkcc.compiler.types.RangeValidator;
import rkcc.compiler.types.TypeDescriptor;

/**
 * Lowers a semantically validated {@link SemanticNode} tree into an unoptimized, strongly typed
 * {@link TacProgram}.
 *
 * <p>Preserves source evaluation order, JLS numeric promotions, explicit casts, overflow wrap-around,
 * IEEE 754 floating-point semantics, and runtime division-by-zero traps without applying optimization
 * transformations.</p>
 */
public final class AstToTacGenerator {

    private final RangeValidator rangeValidator = new RangeValidator();
    private final FloatingPointLiteralParser floatParser = new FloatingPointLiteralParser();

    public TacProgram generate(SemanticNode program, SemanticAnalysisResult analysis) {
        return generate(program, analysis == null ? null : analysis.typedAst(), "<memory>");
    }

    public TacProgram generate(
            SemanticNode program, SemanticAnalysisResult analysis, String sourceName) {
        return generate(program, analysis == null ? null : analysis.typedAst(), sourceName);
    }

    public static boolean supports(SemanticNode node) {
        if (node == null) {
            return false;
        }
        return switch (node.kind()) {
            case PROGRAM, BLOCK, EXPRESSION_STATEMENT, IF_STATEMENT, WHILE_STATEMENT, FOR_STATEMENT -> {
                for (SemanticNode child : node.children()) {
                    if (!supports(child)) {
                        yield false;
                    }
                }
                yield true;
            }
            case BREAK_STATEMENT, CONTINUE_STATEMENT, EMPTY -> true;
            case VARIABLE_DECLARATION -> {
                if (!BooleanType.BOOLEAN.typeName().equals(node.typeName())
                        && NumericTypePromotion.resolve(node.typeName()).isEmpty()) {
                    yield false;
                }
                for (SemanticNode child : node.children()) {
                    if (!supports(child)) {
                        yield false;
                    }
                }
                yield true;
            }
            case ASSIGNMENT, COMPOUND_ASSIGNMENT -> node.children().size() == 1 && supports(node.child(0));
            case INTEGER_LITERAL, CHARACTER_LITERAL, FLOATING_LITERAL, BOOLEAN_LITERAL,
                 IDENTIFIER, UPDATE_EXPRESSION -> true;
            case UNARY_EXPRESSION -> {
                String op = node.operator();
                yield ("+".equals(op) || "-".equals(op) || "~".equals(op) || "!".equals(op))
                        && node.children().size() == 1
                        && supports(node.child(0));
            }
            case BINARY_EXPRESSION -> {
                String op = node.operator();
                boolean opSupported = "+".equals(op) || "-".equals(op) || "*".equals(op)
                        || "/".equals(op) || "%".equals(op) || "&".equals(op)
                        || "|".equals(op) || "^".equals(op) || "<<".equals(op)
                        || ">>".equals(op) || ">>>".equals(op)
                        || "==".equals(op) || "!=".equals(op) || "<".equals(op)
                        || "<=".equals(op) || ">".equals(op) || ">=".equals(op)
                        || "&&".equals(op) || "||".equals(op);
                yield opSupported
                        && node.children().size() == 2
                        && supports(node.child(0))
                        && supports(node.child(1));
            }
            case CAST_EXPRESSION -> NumericTypePromotion.resolve(node.typeName()).isPresent()
                    && node.children().size() == 1
                    && supports(node.child(0));
            default -> false;
        };
    }

    public TacProgram generate(SemanticNode program, TypedAst typedAst, String sourceName) {
        Objects.requireNonNull(program, "program must not be null");
        Session session = new Session(typedAst);
        lowerProgramOrStatement(program, session);
        return TacProgram.fromInstructions(
                sourceName,
                session.instructions,
                session.tempCounter,
                new ArrayList<>(session.declaredVariables),
                new ArrayList<>(session.rootVariables));
    }

    private void lowerProgramOrStatement(SemanticNode root, Session session) {
        if (root.kind() == SemanticNode.Kind.PROGRAM) {
            for (SemanticNode stmt : root.children()) {
                lowerStatement(stmt, session, true);
            }
            return;
        }
        lowerStatement(root, session, true);
    }

    private void lowerStatement(SemanticNode node, Session session, boolean isRootScope) {
        switch (node.kind()) {
            case EMPTY -> { }
            case PROGRAM -> {
                for (SemanticNode child : node.children()) {
                    lowerStatement(child, session, isRootScope);
                }
            }
            case BLOCK -> {
                session.enterScope();
                try {
                    for (SemanticNode child : node.children()) {
                        lowerStatement(child, session, false);
                    }
                } finally {
                    session.exitScope();
                }
            }
            case IF_STATEMENT -> lowerIfStatement(node, session);
            case WHILE_STATEMENT -> lowerWhileStatement(node, session);
            case FOR_STATEMENT -> lowerForStatement(node, session);
            case BREAK_STATEMENT -> {
                Session.LoopLabels labels = session.loopStack.peek();
                if (labels == null) {
                    throw new IllegalStateException("break statement is only valid inside a loop");
                }
                session.emit(TacInstruction.jump(
                        session.nextIndex(),
                        labels.breakLabel(),
                        TacMetadata.of(locationOf(node), "B0", false)));
            }
            case CONTINUE_STATEMENT -> {
                Session.LoopLabels labels = session.loopStack.peek();
                if (labels == null) {
                    throw new IllegalStateException("continue statement is only valid inside a loop");
                }
                session.emit(TacInstruction.jump(
                        session.nextIndex(),
                        labels.continueLabel(),
                        TacMetadata.of(locationOf(node), "B0", false)));
            }
            case VARIABLE_DECLARATION -> lowerDeclaration(node, session, isRootScope);
            case ASSIGNMENT -> lowerAssignment(node, session);
            case EXPRESSION_STATEMENT -> lowerExpression(node.child(0), session);
            default -> lowerExpression(node, session);
        }
    }

    private void lowerIfStatement(SemanticNode node, Session session) {
        SourceLocation loc = locationOf(node);
        TacOperand cond = lowerExpression(node.child(0), session);
        if (node.children().size() == 2) {
            String endLabel = session.newLabel("if_end");
            session.emit(TacInstruction.branch(
                    session.nextIndex(), false, cond, endLabel, TacMetadata.of(loc, "B0", false)));
            lowerStatement(node.child(1), session, false);
            session.emit(TacInstruction.label(
                    session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));
            return;
        }
        String elseLabel = session.newLabel("if_else");
        String endLabel = session.newLabel("if_end");
        session.emit(TacInstruction.branch(
                session.nextIndex(), false, cond, elseLabel, TacMetadata.of(loc, "B0", false)));
        lowerStatement(node.child(1), session, false);
        session.emit(TacInstruction.jump(
                session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));
        session.emit(TacInstruction.label(
                session.nextIndex(), elseLabel, TacMetadata.synthetic(loc, "B0", false)));
        lowerStatement(node.child(2), session, false);
        session.emit(TacInstruction.label(
                session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));
    }

    private void lowerWhileStatement(SemanticNode node, Session session) {
        SourceLocation loc = locationOf(node);
        String condLabel = session.newLabel("while_cond");
        String endLabel = session.newLabel("while_end");
        session.emit(TacInstruction.label(
                session.nextIndex(), condLabel, TacMetadata.of(loc, "B0", false)));
        TacOperand cond = lowerExpression(node.child(0), session);
        session.emit(TacInstruction.branch(
                session.nextIndex(), false, cond, endLabel, TacMetadata.of(loc, "B0", false)));
        session.loopStack.push(new Session.LoopLabels(condLabel, endLabel));
        try {
            lowerStatement(node.child(1), session, false);
        } finally {
            session.loopStack.pop();
        }
        session.emit(TacInstruction.jump(
                session.nextIndex(), condLabel, TacMetadata.synthetic(loc, "B0", false)));
        session.emit(TacInstruction.label(
                session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));
    }

    private void lowerForStatement(SemanticNode node, Session session) {
        SourceLocation loc = locationOf(node);
        session.enterScope();
        try {
            if (node.child(0).kind() != SemanticNode.Kind.EMPTY) {
                lowerStatement(node.child(0), session, false);
            }
            String condLabel = session.newLabel("for_cond");
            String updateLabel = session.newLabel("for_update");
            String endLabel = session.newLabel("for_end");
            session.emit(TacInstruction.label(
                    session.nextIndex(), condLabel, TacMetadata.of(loc, "B0", false)));
            if (node.child(1).kind() != SemanticNode.Kind.EMPTY) {
                TacOperand cond = lowerExpression(node.child(1), session);
                session.emit(TacInstruction.branch(
                        session.nextIndex(), false, cond, endLabel, TacMetadata.of(loc, "B0", false)));
            }
            session.loopStack.push(new Session.LoopLabels(updateLabel, endLabel));
            try {
                lowerStatement(node.child(3), session, false);
            } finally {
                session.loopStack.pop();
            }
            session.emit(TacInstruction.label(
                    session.nextIndex(), updateLabel, TacMetadata.synthetic(loc, "B0", false)));
            if (node.child(2).kind() != SemanticNode.Kind.EMPTY) {
                lowerStatement(node.child(2), session, false);
            }
            session.emit(TacInstruction.jump(
                    session.nextIndex(), condLabel, TacMetadata.synthetic(loc, "B0", false)));
            session.emit(TacInstruction.label(
                    session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));
        } finally {
            session.exitScope();
        }
    }

    private void lowerDeclaration(SemanticNode node, Session session, boolean isRootScope) {
        TypeDescriptor declaredType = resolveDeclaredType(node);
        TacOperand.VariableOperand varOp = session.declare(node.name(), declaredType, isRootScope);
        if (!node.children().isEmpty()) {
            SemanticNode initNode = node.child(0);
            TacOperand rhs = lowerExpression(initNode, session);
            TacOperand converted = convertIfNeeded(rhs, declaredType, locationOf(initNode), session);
            session.emit(TacInstruction.assign(
                    session.nextIndex(),
                    varOp,
                    converted,
                    declaredType,
                    TacMetadata.of(locationOf(node), "B0", false)));
        }
    }

    private void lowerAssignment(SemanticNode node, Session session) {
        TacOperand.VariableOperand target = session.lookup(node.name());
        SemanticNode rhsNode = node.child(0);
        TacOperand rhs = lowerExpression(rhsNode, session);
        TacOperand converted = convertIfNeeded(rhs, target.valueType(), locationOf(rhsNode), session);
        session.emit(TacInstruction.assign(
                session.nextIndex(),
                target,
                converted,
                target.valueType(),
                TacMetadata.of(locationOf(node), "B0", false)));
    }

    private TacOperand lowerExpression(SemanticNode node, Session session) {
        return switch (node.kind()) {
            case INTEGER_LITERAL -> lowerIntegerLiteral(node, session);
            case CHARACTER_LITERAL -> lowerCharLiteral(node, session);
            case FLOATING_LITERAL -> lowerFloatingLiteral(node, session);
            case BOOLEAN_LITERAL -> lowerBooleanLiteral(node);
            case IDENTIFIER -> session.lookup(node.name());
            case UNARY_EXPRESSION -> lowerUnary(node, session);
            case UPDATE_EXPRESSION -> lowerUpdate(node, session);
            case COMPOUND_ASSIGNMENT -> lowerCompoundAssign(node, session);
            case BINARY_EXPRESSION -> lowerBinary(node, session);
            case CAST_EXPRESSION -> lowerCast(node, session);
            default -> throw new IllegalArgumentException("Unsupported expression kind for TAC: " + node.kind());
        };
    }

    private TacOperand lowerBooleanLiteral(SemanticNode node) {
        return TacOperand.ConstantOperand.ofBoolean("true".equals(node.literal()));
    }

    private TacOperand lowerCompoundAssign(SemanticNode node, Session session) {
        SourceLocation loc = locationOf(node);
        TacOperand.VariableOperand target = session.lookup(node.name());
        TypeDescriptor targetType = target.valueType();
        TacOperand.TempOperand originalLeft = session.newTemp(targetType);
        session.emit(TacInstruction.assign(
                session.nextIndex(), originalLeft, target, targetType, TacMetadata.of(loc, "B0", false)));

        TacOperand rhs = lowerExpression(node.child(0), session);
        String binaryOp = node.operator().substring(0, node.operator().length() - 1);

        TacOperand result = lowerBinaryOperands(binaryOp, originalLeft, rhs, loc, session);
        TacOperand converted = convertIfNeeded(result, targetType, loc, session);
        session.emit(TacInstruction.assign(
                session.nextIndex(), target, converted, targetType, TacMetadata.of(loc, "B0", false)));
        return target;
    }

    private TacOperand lowerUpdate(SemanticNode node, Session session) {
        TacOperand.VariableOperand target = session.lookup(node.name());
        IntegerType varType = target.numericType() instanceof IntegerType intType
                ? intType
                : null;
        if (varType == null) {
            throw new IllegalArgumentException("Increment/decrement requires integral variable: " + node.name());
        }
        SourceLocation loc = locationOf(node);
        boolean prefix = !"false".equals(node.literal());
        TacOpcode stepOp = "++".equals(node.operator()) ? TacOpcode.ADD : TacOpcode.SUB;

        TacOperand.TempOperand oldTemp = session.newTemp(varType);
        session.emit(TacInstruction.assign(
                session.nextIndex(), oldTemp, target, varType, TacMetadata.of(loc, "B0", false)));

        TacOperand.TempOperand newTemp;
        if (varType == IntegerType.INT || varType == IntegerType.LONG) {
            TacOperand one = TacOperand.ConstantOperand.ofIntegral(varType, BigInteger.ONE);
            newTemp = session.newTemp(varType);
            session.emit(TacInstruction.binary(
                    session.nextIndex(), stepOp, newTemp, oldTemp, one, varType, TacMetadata.of(loc, "B0", false)));
        } else {
            TacOperand promotedOld = convertIfNeeded(oldTemp, IntegerType.INT, loc, session);
            TacOperand one = TacOperand.ConstantOperand.ofIntegral(IntegerType.INT, BigInteger.ONE);
            TacOperand.TempOperand wideNew = session.newTemp(IntegerType.INT);
            session.emit(TacInstruction.binary(
                    session.nextIndex(), stepOp, wideNew, promotedOld, one, IntegerType.INT,
                    TacMetadata.of(loc, "B0", false)));
            newTemp = (TacOperand.TempOperand) convertIfNeeded(wideNew, varType, loc, session);
        }

        session.emit(TacInstruction.assign(
                session.nextIndex(), target, newTemp, varType, TacMetadata.of(loc, "B0", false)));
        return prefix ? newTemp : oldTemp;
    }

    private TacOperand lowerIntegerLiteral(SemanticNode node, Session session) {
        IntegerType type = (IntegerType) resolveType(node, session);
        BigInteger value = session.constantOf(node)
                .orElseGet(() -> rangeValidator.parseJavaIntegerLiteral(node.literal()).value());
        return TacOperand.ConstantOperand.ofIntegral(type, value);
    }

    private TacOperand lowerCharLiteral(SemanticNode node, Session session) {
        int code = session.constantOf(node)
                .map(BigInteger::intValue)
                .orElseGet(() -> rangeValidator.parseJavaCharacterLiteral(node.literal()));
        return TacOperand.ConstantOperand.ofIntegral(IntegerType.CHAR, BigInteger.valueOf(code));
    }

    private TacOperand lowerFloatingLiteral(SemanticNode node, Session session) {
        Optional<Double> precomputed = session.floatingConstantOf(node);
        if (precomputed.isPresent()) {
            FloatingPointType type = (FloatingPointType) resolveType(node, session);
            return TacOperand.ConstantOperand.ofFloating(type, precomputed.get());
        }
        FloatingPointLiteralParser.ParsedFloatingLiteral parsed = floatParser.parse(node.literal());
        double val = parsed.type() == FloatingPointType.FLOAT ? parsed.floatValue() : parsed.doubleValue();
        return TacOperand.ConstantOperand.ofFloating(parsed.type(), val);
    }

    private TacOperand lowerUnary(SemanticNode node, Session session) {
        String op = node.operator();
        // JLS decimal MIN_VALUE special case under unary minus
        if ("-".equals(op) && node.child(0).kind() == SemanticNode.Kind.INTEGER_LITERAL) {
            String raw = node.child(0).literal();
            if (rangeValidator.isMinIntDecimalLiteral(raw)) {
                return TacOperand.ConstantOperand.ofIntegral(IntegerType.INT, BigInteger.valueOf(Integer.MIN_VALUE));
            }
            if (rangeValidator.isMinLongDecimalLiteral(raw)) {
                return TacOperand.ConstantOperand.ofIntegral(IntegerType.LONG, BigInteger.valueOf(Long.MIN_VALUE));
            }
        }

        if ("!".equals(op)) {
            TacOperand operand = lowerExpression(node.child(0), session);
            TacOperand.TempOperand dst = session.newTemp(BooleanType.BOOLEAN);
            session.emit(TacInstruction.unary(
                    session.nextIndex(),
                    TacOpcode.LOGICAL_NOT,
                    dst,
                    operand,
                    BooleanType.BOOLEAN,
                    TacMetadata.of(locationOf(node), "B0", false)));
            return dst;
        }

        TacOperand operand = lowerExpression(node.child(0), session);
        NumericType opType = (NumericType) operand.type().orElseThrow();
        NumericType resultType = NumericTypePromotion.unary(opType);
        TacOperand promoted = convertIfNeeded(operand, resultType, locationOf(node.child(0)), session);

        TacOpcode opcode = switch (op) {
            case "+" -> TacOpcode.UNARY_PLUS;
            case "-" -> TacOpcode.NEG;
            case "~" -> TacOpcode.BIT_NOT;
            default -> throw new IllegalArgumentException("Unsupported unary operator: " + op);
        };

        TacOperand.TempOperand dst = session.newTemp(resultType);
        session.emit(TacInstruction.unary(
                session.nextIndex(),
                opcode,
                dst,
                promoted,
                resultType,
                TacMetadata.of(locationOf(node), "B0", false)));
        return dst;
    }

    private TacOperand lowerBinary(SemanticNode node, Session session) {
        String op = node.operator();
        SourceLocation loc = locationOf(node);

        if ("&&".equals(op) || "||".equals(op)) {
            boolean isAnd = "&&".equals(op);
            String shortLabel = session.newLabel(isAnd ? "sc_false" : "sc_true");
            String endLabel = session.newLabel(isAnd ? "sc_and_end" : "sc_or_end");
            TacOperand.TempOperand result = session.newTemp(BooleanType.BOOLEAN);

            TacOperand left = lowerExpression(node.child(0), session);
            session.emit(TacInstruction.branch(
                    session.nextIndex(), !isAnd, left, shortLabel, TacMetadata.of(loc, "B0", false)));

            TacOperand right = lowerExpression(node.child(1), session);
            session.emit(TacInstruction.assign(
                    session.nextIndex(), result, right, BooleanType.BOOLEAN, TacMetadata.of(loc, "B0", false)));
            session.emit(TacInstruction.jump(
                    session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));

            session.emit(TacInstruction.label(
                    session.nextIndex(), shortLabel, TacMetadata.synthetic(loc, "B0", false)));
            session.emit(TacInstruction.assign(
                    session.nextIndex(),
                    result,
                    TacOperand.ConstantOperand.ofBoolean(!isAnd),
                    BooleanType.BOOLEAN,
                    TacMetadata.synthetic(loc, "B0", false)));
            session.emit(TacInstruction.label(
                    session.nextIndex(), endLabel, TacMetadata.synthetic(loc, "B0", false)));
            return result;
        }

        TacOperand rawLeft = lowerExpression(node.child(0), session);
        TacOperand rawRight = lowerExpression(node.child(1), session);

        if (isComparisonOperator(op)) {
            TypeDescriptor leftType = rawLeft.type().orElseThrow();
            TypeDescriptor rightType = rawRight.type().orElseThrow();
            TacOpcode cmpOp = switch (op) {
                case "==" -> TacOpcode.EQ;
                case "!=" -> TacOpcode.NE;
                case "<" -> TacOpcode.LT;
                case "<=" -> TacOpcode.LE;
                case ">" -> TacOpcode.GT;
                case ">=" -> TacOpcode.GE;
                default -> throw new IllegalStateException("Unexpected comparison: " + op);
            };
            TacOperand leftCmp;
            TacOperand rightCmp;
            if (leftType == BooleanType.BOOLEAN && rightType == BooleanType.BOOLEAN) {
                leftCmp = rawLeft;
                rightCmp = rawRight;
            } else {
                NumericType promotedCmp = NumericTypePromotion.binary(
                        (NumericType) leftType, (NumericType) rightType);
                leftCmp = convertIfNeeded(rawLeft, promotedCmp, locationOf(node.child(0)), session);
                rightCmp = convertIfNeeded(rawRight, promotedCmp, locationOf(node.child(1)), session);
            }
            TacOperand.TempOperand dst = session.newTemp(BooleanType.BOOLEAN);
            session.emit(TacInstruction.binary(
                    session.nextIndex(), cmpOp, dst, leftCmp, rightCmp,
                    BooleanType.BOOLEAN, TacMetadata.of(loc, "B0", false)));
            return dst;
        }

        return lowerBinaryOperands(op, rawLeft, rawRight, loc, session);
    }

    private TacOperand lowerBinaryOperands(
            String op, TacOperand rawLeft, TacOperand rawRight, SourceLocation loc, Session session) {
        TypeDescriptor rawLeftType = rawLeft.type().orElseThrow();
        TypeDescriptor rawRightType = rawRight.type().orElseThrow();
        if (rawLeftType == BooleanType.BOOLEAN && rawRightType == BooleanType.BOOLEAN) {
            TacOpcode boolOp = switch (op) {
                case "&" -> TacOpcode.BIT_AND;
                case "|" -> TacOpcode.BIT_OR;
                case "^" -> TacOpcode.BIT_XOR;
                default -> throw new IllegalStateException("Unsupported boolean binary op: " + op);
            };
            TacOperand.TempOperand dst = session.newTemp(BooleanType.BOOLEAN);
            session.emit(TacInstruction.binary(
                    session.nextIndex(), boolOp, dst, rawLeft, rawRight,
                    BooleanType.BOOLEAN, TacMetadata.of(loc, "B0", false)));
            return dst;
        }
        NumericType leftType = (NumericType) rawLeftType;
        NumericType rightType = (NumericType) rawRightType;

        if ("<<".equals(op) || ">>".equals(op) || ">>>".equals(op)) {
            IntegerType shiftResult = IntegerPromotion.shift((IntegerType) leftType);
            TacOperand promotedLeft = convertIfNeeded(rawLeft, shiftResult, loc, session);
            IntegerType rightIntType = (IntegerType) rightType;
            NumericType shiftDistType = rightIntType == IntegerType.LONG
                    ? IntegerType.LONG
                    : IntegerType.INT;
            TacOperand promotedRight = convertIfNeeded(rawRight, shiftDistType, loc, session);

            TacOpcode opcode = switch (op) {
                case "<<" -> TacOpcode.SHL;
                case ">>" -> TacOpcode.SHR;
                case ">>>" -> TacOpcode.USHR;
                default -> throw new IllegalStateException("Unexpected shift: " + op);
            };
            TacOperand.TempOperand dst = session.newTemp(shiftResult);
            session.emit(TacInstruction.binary(
                    session.nextIndex(),
                    opcode,
                    dst,
                    promotedLeft,
                    promotedRight,
                    shiftResult,
                    TacMetadata.of(loc, "B0", false)));
            return dst;
        }

        NumericType promotedType = NumericTypePromotion.binary(leftType, rightType);
        TacOperand left = convertIfNeeded(rawLeft, promotedType, loc, session);
        TacOperand right = convertIfNeeded(rawRight, promotedType, loc, session);

        TacOpcode opcode = switch (op) {
            case "+" -> TacOpcode.ADD;
            case "-" -> TacOpcode.SUB;
            case "*" -> TacOpcode.MUL;
            case "/" -> TacOpcode.DIV;
            case "%" -> TacOpcode.MOD;
            case "&" -> TacOpcode.BIT_AND;
            case "|" -> TacOpcode.BIT_OR;
            case "^" -> TacOpcode.BIT_XOR;
            default -> throw new IllegalArgumentException("Unsupported binary operator: " + op);
        };

        boolean mayTrap = promotedType.isIntegral()
                && (opcode == TacOpcode.DIV || opcode == TacOpcode.MOD)
                && !isNonZeroIntegralConstant(right);

        TacOperand.TempOperand dst = session.newTemp(promotedType);
        session.emit(TacInstruction.binary(
                session.nextIndex(),
                opcode,
                dst,
                left,
                right,
                promotedType,
                TacMetadata.of(loc, "B0", mayTrap)));
        return dst;
    }

    private TacOperand lowerCast(SemanticNode node, Session session) {
        NumericType targetType = (NumericType) resolveDeclaredType(node);
        TacOperand inner = lowerExpression(node.child(0), session);
        TacOperand.TempOperand dst = session.newTemp(targetType);
        session.emit(TacInstruction.unary(
                session.nextIndex(),
                TacOpcode.CAST,
                dst,
                inner,
                targetType,
                TacMetadata.of(locationOf(node), "B0", false)));
        return dst;
    }

    private TacOperand convertIfNeeded(
            TacOperand operand, TypeDescriptor targetType, SourceLocation loc, Session session) {
        TypeDescriptor current = operand.type().orElseThrow();
        if (current.equals(targetType)) {
            return operand;
        }
        TacOperand.TempOperand dst = session.newTemp(targetType);
        session.emit(TacInstruction.unary(
                session.nextIndex(),
                TacOpcode.CAST,
                dst,
                operand,
                targetType,
                TacMetadata.synthetic(loc, "B0", false)));
        return dst;
    }

    private TypeDescriptor resolveType(SemanticNode node, Session session) {
        if (session.typedAst != null && node.sourceNode() != null) {
            Optional<TypeDescriptor> annotated = session.typedAst.typeOf(node.sourceNode());
            if (annotated.isPresent()
                    && (annotated.get() instanceof NumericType || annotated.get() == BooleanType.BOOLEAN)) {
                return annotated.get();
            }
        }
        return switch (node.kind()) {
            case INTEGER_LITERAL -> rangeValidator.parseJavaIntegerLiteral(node.literal()).type();
            case CHARACTER_LITERAL -> IntegerType.CHAR;
            case FLOATING_LITERAL -> floatParser.parse(node.literal()).type();
            case BOOLEAN_LITERAL -> BooleanType.BOOLEAN;
            case IDENTIFIER, UPDATE_EXPRESSION, COMPOUND_ASSIGNMENT -> session.lookup(node.name()).valueType();
            case UNARY_EXPRESSION -> "!".equals(node.operator())
                    ? BooleanType.BOOLEAN
                    : NumericTypePromotion.unary((NumericType) resolveType(node.child(0), session));
            case BINARY_EXPRESSION -> {
                String op = node.operator();
                if ("&&".equals(op) || "||".equals(op) || isComparisonOperator(op)) {
                    yield BooleanType.BOOLEAN;
                }
                if ("<<".equals(op) || ">>".equals(op) || ">>>".equals(op)) {
                    yield IntegerPromotion.shift((IntegerType) resolveType(node.child(0), session));
                }
                yield NumericTypePromotion.binary(
                        (NumericType) resolveType(node.child(0), session),
                        (NumericType) resolveType(node.child(1), session));
            }
            case CAST_EXPRESSION, VARIABLE_DECLARATION -> resolveDeclaredType(node);
            default -> throw new IllegalArgumentException("Cannot resolve type for node: " + node.kind());
        };
    }

    private static TypeDescriptor resolveDeclaredType(SemanticNode node) {
        if (BooleanType.BOOLEAN.typeName().equals(node.typeName())) {
            return BooleanType.BOOLEAN;
        }
        return NumericTypePromotion.resolve(node.typeName())
                .orElseThrow(() -> new IllegalArgumentException("Unsupported type: " + node.typeName()));
    }

    private static boolean isComparisonOperator(String op) {
        return "==".equals(op) || "!=".equals(op) || "<".equals(op)
                || "<=".equals(op) || ">".equals(op) || ">=".equals(op);
    }

    private static boolean isNonZeroIntegralConstant(TacOperand operand) {
        return operand instanceof TacOperand.ConstantOperand c
                && c.valueType() instanceof NumericType num
                && num.isIntegral()
                && c.intValue().signum() != 0;
    }

    private static SourceLocation locationOf(SemanticNode node) {
        return node.sourceNode() == null ? null : node.sourceNode().location().orElse(null);
    }

    private static final class Session {
        record LoopLabels(String continueLabel, String breakLabel) { }

        final TypedAst typedAst;
        final List<TacInstruction> instructions = new ArrayList<>();
        final List<Map<String, TacOperand.VariableOperand>> scopes = new ArrayList<>();
        final Set<String> declaredVariables = new LinkedHashSet<>();
        final Set<String> rootVariables = new LinkedHashSet<>();
        final Deque<LoopLabels> loopStack = new ArrayDeque<>();
        int tempCounter = 0;
        int scopeCounter = 0;
        int labelCounter = 0;

        Session(TypedAst typedAst) {
            this.typedAst = typedAst;
            scopes.add(new HashMap<>());
        }

        void enterScope() {
            scopes.add(new HashMap<>());
            scopeCounter++;
        }

        void exitScope() {
            scopes.remove(scopes.size() - 1);
        }

        TacOperand.VariableOperand declare(String name, TypeDescriptor type, boolean isRoot) {
            String scopedId = isRoot ? name : name + "#" + scopeCounter;
            TacOperand.VariableOperand op = new TacOperand.VariableOperand(name, scopedId, type, isRoot);
            scopes.get(scopes.size() - 1).put(name, op);
            declaredVariables.add(scopedId);
            if (isRoot) {
                rootVariables.add(scopedId);
            }
            return op;
        }

        TacOperand.VariableOperand lookup(String name) {
            for (int i = scopes.size() - 1; i >= 0; i--) {
                TacOperand.VariableOperand found = scopes.get(i).get(name);
                if (found != null) {
                    return found;
                }
            }
            throw new IllegalStateException("Undefined variable during TAC lowering: " + name);
        }

        TacOperand.TempOperand newTemp(TypeDescriptor type) {
            int id = tempCounter++;
            return new TacOperand.TempOperand("t" + id, id, type);
        }

        String newLabel(String hint) {
            return hint + "_" + (labelCounter++);
        }

        int nextIndex() {
            return instructions.size();
        }

        void emit(TacInstruction instruction) {
            instructions.add(instruction);
        }

        Optional<BigInteger> constantOf(SemanticNode node) {
            if (typedAst == null || node.sourceNode() == null) {
                return Optional.empty();
            }
            return typedAst.constantOf(node.sourceNode());
        }

        Optional<Double> floatingConstantOf(SemanticNode node) {
            if (typedAst == null || node.sourceNode() == null) {
                return Optional.empty();
            }
            return typedAst.floatingConstantOf(node.sourceNode());
        }
    }
}
