package rkcc.compiler.ast;

import java.util.Optional;
import rkcc.compiler.diagnostics.SourceLocation;
import rkcc.compiler.lexer.TokenType;

/**
 * Compound assignment expression ({@code +=}, {@code -=}, {@code *=}, {@code /=}, {@code %=},
 * {@code &=}, {@code |=}, {@code ^=}, {@code <<=}, {@code >>=}, {@code >>>=}) targeting an
 * existing variable.
 *
 * @param variableName assignment target
 * @param operator compound assignment operator token type
 * @param value right-hand side expression
 * @param sourceLocation location of the target identifier
 */
public record CompoundAssignmentNode(
        String variableName,
        TokenType operator,
        Expression value,
        SourceLocation sourceLocation) implements Expression {

    public CompoundAssignmentNode {
        if (variableName == null || variableName.isBlank()) {
            throw new IllegalArgumentException("variableName must not be null or blank");
        }
        if (operator == null || operator.category() != TokenType.Category.ASSIGNMENT_OPERATOR
                || operator == TokenType.ASSIGN) {
            throw new IllegalArgumentException("operator must be a compound assignment TokenType");
        }
        if (value == null) {
            throw new IllegalArgumentException("value must not be null");
        }
        if (sourceLocation == null) {
            throw new IllegalArgumentException("sourceLocation must not be null");
        }
    }

    @Override
    public String nodeKind() {
        return "CompoundAssignment";
    }

    @Override
    public Optional<SourceLocation> location() {
        return Optional.of(sourceLocation);
    }
}
