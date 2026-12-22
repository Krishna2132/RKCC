package rkcc.benchmark;

import java.util.Random;

/**
 * Materializes deterministic inline and synthetic-scale Java programs from {@link TestCaseDefinition}
 * strictly outside compiler measurement windows.
 */
public final class SourceProgramGenerator {

    public GeneratedProgram generate(TestCaseDefinition testCase) {
        long startNs = System.nanoTime();
        String sourceCode;
        int statementCount;

        if (!testCase.isGenerator()) {
            sourceCode = testCase.sourceSnippet();
            statementCount = testCase.statementScale();
        } else {
            String genId = testCase.generatorId();
            int scale = testCase.statementScale();
            switch (genId) {
                case "REPEAT_INC" -> {
                    sourceCode = generateRepeatInc(scale);
                    statementCount = scale + 1;
                }
                case "MODULO_STEP" -> {
                    sourceCode = generateModuloStep(scale);
                    statementCount = scale + 1;
                }
                case "NESTED_ADD" -> {
                    sourceCode = generateNestedAdd(scale);
                    statementCount = 2;
                }
                case "RANDOM_ARITHMETIC" -> {
                    sourceCode = generateRandomArithmetic(scale);
                    statementCount = scale;
                }
                default -> throw new IllegalArgumentException("Unknown generatorId: " + genId);
            }
        }
        long elapsedNs = System.nanoTime() - startNs;
        return new GeneratedProgram(
                testCase.id(),
                testCase.id() + ".java",
                sourceCode,
                statementCount,
                elapsedNs);
    }

    private static String generateRepeatInc(int count) {
        StringBuilder sb = new StringBuilder(32 + count * 22);
        sb.append("int result = 0;\n");
        for (int i = 0; i < count; i++) {
            sb.append("result = result + 1;\n");
        }
        return sb.toString();
    }

    private static String generateModuloStep(int count) {
        StringBuilder sb = new StringBuilder(32 + count * 38);
        sb.append("int value = 1;\n");
        for (int i = 0; i < count; i++) {
            sb.append("value = (value * 3 + 7) % 1000003;\n");
        }
        return sb.toString();
    }

    private static String generateNestedAdd(int depth) {
        StringBuilder sb = new StringBuilder(32 + depth * 6);
        sb.append("int x = 1;\nint result = ");
        for (int i = 0; i < depth; i++) {
            sb.append('(');
        }
        sb.append('x');
        for (int i = 0; i < depth; i++) {
            sb.append(" + 1)");
        }
        sb.append(";\n");
        return sb.toString();
    }

    private static String generateRandomArithmetic(int count) {
        Random rng = new Random(42L);
        String[] ops = {"+", "-", "*", "/", "%"};
        StringBuilder sb = new StringBuilder(count * 32);
        for (int i = 0; i < count; i++) {
            int lhs = rng.nextInt(-500, 501);
            String op = ops[rng.nextInt(ops.length)];
            int rhs = rng.nextInt(1, 97);
            if (rng.nextBoolean()) {
                rhs = -rhs;
            }
            sb.append("int r").append(i).append(" = ")
                    .append(lhs).append(' ').append(op).append(' ').append(rhs)
                    .append(";\n");
        }
        return sb.toString();
    }
}
