package rkcc.benchmark;

import compiler.nativecode.NativeCompiler;
import compiler.nativecode.NativeType;
import compiler.nativecode.tree.Assignment;
import compiler.nativecode.tree.BinaryExpression;
import compiler.nativecode.tree.IntegerValue;
import compiler.nativecode.tree.NativeExpression;
import compiler.nativecode.tree.NativeProgram;
import compiler.nativecode.tree.NativeStatement;
import compiler.nativecode.tree.PrintStatement;
import compiler.nativecode.tree.VariableDeclaration;
import compiler.nativecode.tree.VariableReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Independent benchmark adapter for the standalone {@code modules/nativecode} expression-tree
 * backend ({@code nativecode-standalone-tree}). Only covers mapped {@code INT}/{@code LONG}
 * programmatic trees under Config A ({@code -O0}) and never represents Java source parsing.
 */
public final class StandaloneNativeTreeCompilerAdapter implements CompilerAdapter {

    public static final String BACKEND_ID = "nativecode-standalone-tree";

    private static final Set<String> SUPPORTED_CASE_IDS = Set.of(
            "TC-01", "TC-02", "TC-03", "TC-04", "TC-05", "TC-06", "TC-07",
            "TC-08", "TC-10", "TC-12", "TC-15", "TC-16", "TC-23", "TC-24",
            "TC-26", "TC-27", "TC-28");

    @Override
    public String backendId() {
        return BACKEND_ID;
    }

    @Override
    public boolean supportsOptimizationConfig(BenchmarkConfigId config) {
        return config == BenchmarkConfigId.A;
    }

    public boolean supportsTestCase(String testId) {
        return SUPPORTED_CASE_IDS.contains(testId);
    }

    @Override
    public CompileExecutionResult compileTimed(GeneratedProgram generated, BenchmarkConfigId config) {
        if (!supportsOptimizationConfig(config)) {
            return new CompileExecutionResult(
                    false, null, null, null, List.of(),
                    new TimingMetrics(null, null, null, null, null, null, null, null, null, null, null, null),
                    new StructuralMetrics(generated.statementCount(), null, null, null, null, null, null, null, null, null, null, null),
                    "Config " + config + " unsupported on standalone nativecode (no -O1 or acceleration).");
        }
        if (!supportsTestCase(generated.testId())) {
            return new CompileExecutionResult(
                    false, null, null, null, List.of(),
                    new TimingMetrics(null, null, null, null, null, null, null, null, null, null, null, null),
                    new StructuralMetrics(generated.statementCount(), null, null, null, null, null, null, null, null, null, null, null),
                    "Unsupported case in standalone nativecode tree adapter: " + generated.testId());
        }

        // Construct NativeProgram AST OUTSIDE codegen timing (no Java parser exists in nativecode).
        NativeProgram tree = buildTreeFor(generated.testId());
        NativeCompiler compiler = new NativeCompiler();

        long startNs = System.nanoTime();
        String asm = compiler.generateAssembly(tree);
        long codegenNs = System.nanoTime() - startNs;

        long asmBytes = asm.getBytes(StandardCharsets.UTF_8).length;
        int asmInsns = InProcessJavaCompilerAdapter.countNasmInstructions(asm);

        return new CompileExecutionResult(
                true,
                null,
                asm,
                null,
                List.of(),
                new TimingMetrics(null, null, null, null, null, null, codegenNs, codegenNs, null, null, null, null),
                new StructuralMetrics(generated.statementCount(), null, null, null, null, null, null, null, asmBytes, asmInsns, null, null),
                "Standalone nativecode tree codegen only (no Java source front-end).");
    }

    public static NativeProgram buildTreeFor(String testId) {
        return switch (testId) {
            case "TC-01" -> prog("result", bin("-",
                    bin("+", i(12), bin("*", i(3), i(4))),
                    bin("/", i(8), i(2))));
            case "TC-02" -> prog("result", bin("+",
                    bin("*", bin("+", i(12), i(8)), bin("-", i(7), i(3))),
                    bin("/", i(16), i(4))));
            case "TC-03" -> {
                VariableReference a = refI("a"), b = refI("b");
                NativeExpression sum = bin("+", a, b);
                yield new NativeProgram(List.of(
                        new VariableDeclaration("a", NativeType.INT, i(10)),
                        new VariableDeclaration("b", NativeType.INT, i(20)),
                        new VariableDeclaration("result", NativeType.INT, bin("+", bin("*", sum, sum), sum)),
                        new PrintStatement("result", refI("result"))));
            }
            case "TC-04" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.INT, i(4)),
                    new VariableDeclaration("b", NativeType.INT, bin("*", refI("a"), i(5))),
                    new VariableDeclaration("result", NativeType.INT, bin("+", refI("b"), i(2))),
                    new PrintStatement("result", refI("result"))));
            case "TC-05" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.INT, i(13)),
                    new VariableDeclaration("result", NativeType.INT, bin("*", refI("a"), i(8))),
                    new PrintStatement("result", refI("result"))));
            case "TC-06" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.INT, i(7)),
                    new Assignment("a", i(9)),
                    new VariableDeclaration("result", NativeType.INT, bin("*", refI("a"), i(3))),
                    new PrintStatement("result", refI("result"))));
            case "TC-07" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.INT, i(-17)),
                    new VariableDeclaration("b", NativeType.INT, i(5)),
                    new VariableDeclaration("result", NativeType.INT, bin("+",
                            bin("*", bin("/", refI("a"), refI("b")), i(10)),
                            bin("%", refI("a"), refI("b")))),
                    new PrintStatement("result", refI("result"))));
            case "TC-08" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.INT, i(Integer.MAX_VALUE)),
                    new VariableDeclaration("result", NativeType.INT, bin("+", refI("a"), i(1))),
                    new PrintStatement("result", refI("result"))));
            case "TC-10" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.LONG, l(3000000000L)),
                    new VariableDeclaration("result", NativeType.LONG, bin("*", refL("a"), l(3L), NativeType.LONG)),
                    new PrintStatement("result", refL("result"))));
            case "TC-12" -> new NativeProgram(List.of(
                    new VariableDeclaration("a", NativeType.INT, i(10)),
                    new VariableDeclaration("b", NativeType.INT, i(0)),
                    new VariableDeclaration("result", NativeType.INT, bin("/", refI("a"), refI("b"))),
                    new PrintStatement("result", refI("result"))));
            case "TC-15" -> repeatInc(100);
            case "TC-16" -> repeatInc(1000);
            case "TC-23" -> {
                VariableReference a = refI("a"), b = refI("b"), c = refI("c"), d = refI("d");
                yield new NativeProgram(List.of(
                        new VariableDeclaration("a", NativeType.INT, i(17)),
                        new VariableDeclaration("b", NativeType.INT, i(9)),
                        new VariableDeclaration("c", NativeType.INT, i(4)),
                        new VariableDeclaration("d", NativeType.INT, i(3)),
                        new VariableDeclaration("result", NativeType.INT, bin("*",
                                bin("-", bin("+", bin("*", bin("+", a, b), bin("-", a, b)), bin("*", b, c)), bin("%", a, c)),
                                d)),
                        new PrintStatement("result", refI("result"))));
            }
            case "TC-24" -> {
                VariableReference a = refI("a"), b = refI("b");
                yield new NativeProgram(List.of(
                        new VariableDeclaration("a", NativeType.INT, i(11)),
                        new VariableDeclaration("b", NativeType.INT, i(7)),
                        new VariableDeclaration("result", NativeType.INT,
                                bin("+", bin("+", bin("*", a, b), bin("*", a, b)), bin("*", bin("+", a, b), bin("+", a, b)))),
                        new PrintStatement("result", refI("result"))));
            }
            case "TC-26" -> {
                VariableReference x = refI("x");
                NativeExpression t1 = bin("*", bin("*", bin("*", i(2), x), x), x);
                NativeExpression t2 = bin("*", bin("*", i(5), x), x);
                NativeExpression t3 = bin("*", i(4), x);
                yield new NativeProgram(List.of(
                        new VariableDeclaration("x", NativeType.INT, i(3)),
                        new VariableDeclaration("result", NativeType.INT, bin("-", bin("+", bin("-", t1, t2), t3), i(7))),
                        new PrintStatement("result", refI("result"))));
            }
            case "TC-27" -> moduloStep(100);
            case "TC-28" -> moduloStep(1000);
            default -> throw new IllegalArgumentException("Unsupported standalone tree test case: " + testId);
        };
    }

    private static NativeProgram repeatInc(int n) {
        List<NativeStatement> stmts = new ArrayList<>(n + 2);
        stmts.add(new VariableDeclaration("result", NativeType.INT, i(0)));
        for (int idx = 0; idx < n; idx++) {
            stmts.add(new Assignment("result", bin("+", refI("result"), i(1))));
        }
        stmts.add(new PrintStatement("result", refI("result")));
        return new NativeProgram(stmts);
    }

    private static NativeProgram moduloStep(int n) {
        List<NativeStatement> stmts = new ArrayList<>(n + 2);
        stmts.add(new VariableDeclaration("value", NativeType.INT, i(1)));
        for (int idx = 0; idx < n; idx++) {
            stmts.add(new Assignment("value", bin("%", bin("+", bin("*", refI("value"), i(3)), i(7)), i(1000003))));
        }
        stmts.add(new PrintStatement("value", refI("value")));
        return new NativeProgram(stmts);
    }

    private static NativeProgram prog(String var, NativeExpression expr) {
        return new NativeProgram(List.of(
                new VariableDeclaration(var, expr.getType(), expr),
                new PrintStatement(var, new VariableReference(var, expr.getType()))));
    }

    private static IntegerValue i(int v) {
        return new IntegerValue(v, NativeType.INT);
    }

    private static IntegerValue l(long v) {
        return new IntegerValue(v, NativeType.LONG);
    }

    private static VariableReference refI(String n) {
        return new VariableReference(n, NativeType.INT);
    }

    private static VariableReference refL(String n) {
        return new VariableReference(n, NativeType.LONG);
    }

    private static BinaryExpression bin(String op, NativeExpression a, NativeExpression b) {
        return new BinaryExpression(op, a, b, NativeType.INT);
    }

    private static BinaryExpression bin(String op, NativeExpression a, NativeExpression b, NativeType type) {
        return new BinaryExpression(op, a, b, type);
    }
}
