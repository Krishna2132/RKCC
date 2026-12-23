# RKCC Java Compiler — Typed Three-Address Code (TAC) Architecture (Phase 02)

## 1. Architectural Purpose

Prior to Phase 02, `modules/javacompiler` lowered `SemanticNode` (`TypedAst`) directly to x86-64 NASM assembly inside `X86AssemblyGenerator`, with optional `-O1` AST/NASM passes (`SemanticAstOptimizer` and `PeepholeOptimizer`). There was no explicit Three-Address Code intermediate representation in Java.

Phase 02 introduces package `rkcc.compiler.ir` inside `modules/javacompiler` to provide a genuine, structured, immutable, strongly-typed TAC IR generated from post-semantic validated programs (`SemanticNode` + `SemanticAnalysisResult`).

## 2. Pipeline Position & Backend Honesty

```text
Java Source
  -> Lexer (rkcc.compiler.lexer)
  -> ListTokenStream
  -> Parser + TypeRegistry (rkcc.compiler.parser)
  -> CompilationUnit AST (rkcc.compiler.ast)
  -> AstSemanticAdapter -> SemanticNode
  -> SemanticAnalyzer (TypedAst + SymbolTable)
  -> IrGenerator + IrValidator (rkcc.compiler.ir)   <-- NEW (Phase 02: unoptimized TAC baseline)
  -> Legacy Backend Path:
       [-O1 optional: SemanticAstOptimizer]
       -> X86AssemblyGenerator -> [-O1 optional: PeepholeOptimizer] -> NASM (.asm)
```

- **Important Distinction:** Phase 02 implements **genuine TAC generation, validation, inspection (`--tac`), JSON export, and `System.nanoTime()` benchmarking**. The existing x86-64 NASM backend (`X86AssemblyGenerator`) remains the active code generator operating on the semantic AST until a future phase implements and verifies direct TAC-to-x86 lowering.
- **Optimization Compatibility:** `IrGenerator` always lowers the unoptimized post-semantic `SemanticNode` + `TypedAst` so the unoptimized TAC baseline (`tacBeforeCount`) is preserved cleanly before any future TAC optimization passes (`IrOptimizationPass`) or `-O1` semantic/peephole passes.

## 3. Typed IR Model (`rkcc.compiler.ir`)

| Component | Role |
|---|---|
| `IrOpcode` | Supported IR opcodes: `ASSIGN`, `BINARY`, `UNARY`, `CAST`, `LABEL`, `JUMP`, `BRANCH_IF`, `CALL`, `RETURN`, `TRAP` |
| `IrBinaryOp` / `IrUnaryOp` | Arithmetic (`+`, `-`, `*`, `/`, `%`), bitwise (`&`, `\|`, `^`), shifts (`<<`, `>>`, `>>>`), relational comparisons (`==`, `!=`, `<`, `<=`, `>`, `>=` for future branch-ready IR), unary (`+`, `-`, `~`, `!`) |
| `IrOperand` | Sealed hierarchy: `SymbolOperand`, `TempOperand` (`t0`, `t1`, ...), `IntConstantOperand`, `FloatConstantOperand`, `LabelOperand` |
| `IrInstruction` | Indexed structured 3-address instruction with destination, typed operand list, `resultType`, `scopeDepth`, `SourceLocation`, and def/use + CFG inspection helpers |
| `IrProgram` | Immutable instruction sequence, per-compilation `tempCount`, `sourceStatementCount`, `symbolTypes`, `declaredLabels` |
| `TempAllocator` | Per-lowering counter producing `t0`, `t1`, ... with zero shared mutable state |
| `IrGenerator` | Left-to-right lowering preserving Java precedence, numeric promotion, assignment conversions, two's complement overflow, `-2147483648` / `-9223372036854775808L` unary negation, shift masking, and IEEE 754 floats/casts |
| `IrValidator` | Validates index sequencing, defined-before-use temporaries, declared symbol references, operand arity/types, destination writability, shift/bitwise integral rules, labels, and trap metadata |
| `TacFormatter` | Human-readable 3-address formatting (`t0 = a + b`, `t1 = (double) t0`) plus typed verbose mode |
| `IrOptimizationPass` | Clean interface preparing future constant folding, constant propagation, CSE, DCE, strength reduction, and copy propagation without claiming unimplemented TAC passes |
