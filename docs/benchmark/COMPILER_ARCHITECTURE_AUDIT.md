# RKCC Compiler Architecture and Capability Audit (Phase 01)

**Verified Upstream Base Commit:** `b603e068ecd7f07d24deda29a7c023d814ee6feb` (`upstream/main`)  
**Benchmarking Branch:** `krishna/compiler-benchmarking`  
**Host Audited:** Windows 11 `10.0` (`amd64`), JDK `21.0.10`, Apache Maven `3.9.11`, AMD Ryzen 7 7840HS (16 logical processors)

---

## 1. Conceptual vs. Actual Pipeline Execution Flow

**Intended Conceptual Flow:**
```text
Java Source -> Lexer -> Parser -> AST -> Semantic Analysis -> TAC / IR -> Applicable Graphs & Optimization -> Assembly -> Assembler -> Linker -> Native Executable
```

**Actual `modules/javacompiler` Flow on `upstream/main` (`b603e06`):**
```text
Java Source
  -> Lexer (rkcc.compiler.lexer.Lexer)
  -> ListTokenStream
  -> Parser (rkcc.compiler.parser.Parser + TypeRegistry)
  -> CompilationUnit (AST, rkcc.compiler.ast.*)
  -> AstSemanticAdapter (AST -> SemanticNode)
  -> SemanticAnalyzer (TypedAst + SymbolTable)
  -> [If -O1: SemanticAstOptimizer on SemanticNode/TypedAst]
  -> X86AssemblyGenerator (direct SemanticNode lowering -> x86-64 NASM)
  -> [If -O1: PeepholeOptimizer on NASM lines]
  -> NASM Assembly Text (.asm)
  -> [Linux/WSL only: nasm + GNU ld / gcc -no-pie -lm -> ELF64 Executable]
```

### Key Deviations Verified in Source Code
1. **Parser and AST construction are a single recursive-descent stage (`Parser.parse`)**, producing `CompilationUnit`, followed separately by `AstFormatter` and `AstSemanticAdapter` (`AstNode` -> `SemanticNode`).
2. **Three-Address Code (TAC) is `Missing` in `modules/javacompiler`:** `X86AssemblyGenerator` consumes `SemanticNode` + `TypedAst` directly via `InstructionGenerator`. An independent C++17 module (`modules/alias_analysis`) implements typed non-SSA IR (`IRGenerator`) and `TACFormatter`, but it targets a separate C/C++ scalar-pointer subset and is not connected to Java compilation.
3. **Optimization placement (`-O1`):** `SemanticAstOptimizer` runs directly on `SemanticNode` + `TypedAst` *before* assembly generation, and `PeepholeOptimizer` runs on NASM lines *after* `InstructionGenerator` (`-O1` / `--optimize` in `CompilerCli`). Neither currently operates on linear TAC.
4. **Code graphs are `Missing`:** Dependency graphs, control-flow graphs (CFGs), and call graphs do not exist in any RKCC module on `upstream/main`.
5. **Acceleration and caching are `Missing`:** No compiler-stage caching, incremental compilation, parallel workers, or acceleration flags exist in `modules/javacompiler` or pending `upstream/*` branches (`upstream/janesh`, `upstream/jatin/*`, `upstream/riya/*`). Notice also that `modules/studio`'s `RkccJavaCompilerProvider` currently treats optimization as unsupported until a capability probe handshake is exposed.
6. **Linux x86-64 native execution is blocked on this Windows 11 host:** `nasm` is not installed and `wsl -l -v` reports no installed Linux distributions. Verification of ELF64 native execution requires Linux CI (`ubuntu-latest` with `nasm`, `binutils`, `gcc`) or a configured WSL Linux distribution.

---

## 2. Team & Module Capability Matrix

| Capability / Stage | Status | Primary Source Files / Packages | Public Interfaces & Flags | Existing Baseline Tests | Limitations & Benchmark Readiness |
|---|---|---|---|---|---|
| **Lexical Analysis** | **Implemented** | `rkcc.compiler.lexer`: `Lexer`, `Token`, `TokenType`, `ListTokenStream` | `Lexer.tokenize(String, DiagnosticCollector)` | `29` tests pass (`LexerTest`, etc.) | Fail-fast on first error. Independently measurable via `System.nanoTime()`. |
| **Parser & AST** | **Implemented (Subset)** | `rkcc.compiler.parser`, `ast`, `core`: `Parser`, `TypeRegistry`, `IntegralTypeParser`, `FloatingPointTypeParser`, `CompilationUnit` | `Parser.parse(TokenStream, DiagnosticCollector)` | `20` parser tests pass | Supports declarations/assignments/expressions on 7 numeric primitives; lacks `if`/`for`/`while`, arrays, classes, methods. `Parser` + AST build is measured together as one stage. |
| **Semantic & Type System** | **Implemented (Subset)** | `rkcc.compiler.semantic`, `types`: `SemanticAnalyzer`, `AstSemanticAdapter`, `SymbolTable`, `TypeChecker`, `TypedAst`, `IntegerType`, `FloatingPointType`, `NumericTypePromotion`, `RangeValidator` | `AstSemanticAdapter.adapt(...)`, `SemanticAnalyzer.analyze(...)` | `51` semantic + type tests pass | Covers `byte`, `short`, `char`, `int`, `long`, `float`, `double`; `boolean` and `String` live in separate unmerged modules (`modules/boolean`, `modules/string`). |
| **Intermediate Representation / TAC** | **Missing** *(in `javacompiler`)* | None in `modules/javacompiler`; C++ prototype in `modules/alias_analysis/src/{ir,tac}` | None in Java compiler | None in Java compiler (`14` CTest suites defined in `alias_analysis/CMakeLists.txt`, `cmake` absent here) | **Phase 01 records TAC time/counts as `null`/blank.** Target for Phase 02 implementation. |
| **Dependency / CFG / Call Graphs** | **Missing** | None | None | None | Deferred to Phase 03; recorded as `null`/blank in Phase 01. |
| **Optimization Passes (`-O0` / `-O1`)** | **Implemented** | `OptimizationLevel`, `SemanticAstOptimizer`, `InstructionGenerator` (immediates/const-div), `PeepholeOptimizer` | `CompilationRequest(..., OptimizationLevel)`; CLI `-O0`, `-O1`, `--optimize` | `SemanticAstOptimizerTest` (`5`), `PeepholeOptimizerTest` (`4`), `OptimizationPipelineTest` (`4`, 1 native skip) | Runs on `SemanticNode` (`SemanticAstOptimizer`) + NASM lines (`PeepholeOptimizer`). Independently toggleable for Config A (`-O0`) vs Config C (`-O1`). |
| **x86-64 NASM Assembly Backend** | **Implemented** | `rkcc.compiler.codegen`: `X86AssemblyGenerator`, `InstructionGenerator`, `FloatingPointInstructionGenerator`, `MemoryAllocator` | `X86AssemblyGenerator.generate(...)`; target `"x86_64-nasm-proposed"` | `19` codegen tests pass + `12` skipped (native exec) | Separate `modules/nativecode` (`NativeCompiler`) has AST nodes for `if`/`while`/methods (`41` main files compile), not yet wired to `javacompiler`. |
| **Native Assembly, Link & Run** | **Partial (Blocked on Windows)** | `NativeToolchainDetector`, `NativeExecutionService`, `CompilerCli --run` | `CompilerCli --run`; `NativeExecutionService.execute(...)` | Skipped (`12` in `javacompiler`, `72` in `boolean`) on Windows without WSL/NASM | Linux CI executes natively; local Windows host marks `Assemble ms`, `Link ms`, `Native run ms`, `Binary bytes` as `null`/blank. |
| **Acceleration & Caching** | **Missing** | None (`modules/studio` defines capability contracts awaiting compiler acceleration) | None in compiler | None | **Configs B (`Accel ON, O0`) & D (`Accel ON, O1`) are unavailable** and never simulated. *(Contributor scope: Ankit — pending upstream.)* |
| **Diagnostics & CLI JSON** | **Implemented** | `DiagnosticCollector`, `DiagnosticFormatter`, `CompilerStageJsonExporter`, `CompilerCli` | `CompilerCli --tokens --ast --semantic --json --output` | `21` CLI + diagnostic tests pass | Clean JSON snapshot; ready to add `--tac` in Phase 02. |

---

## 3. Baseline Verification Summary (`b603e06`)

- **`modules/javacompiler` (`mvn -o clean verify`):** `BUILD SUCCESS` — `197` tests run, `0` failures, `0` errors, `12` skipped (Windows lacks `nasm`/WSL).
- **`modules/nativecode` (`mvn -o clean compile`):** `BUILD SUCCESS` — `41` main classes compiled (`maven-jar-plugin:3.4.2` uncached offline; custom `NativeTestRunner` rather than JUnit).
- **`modules/boolean` (`run-tests.ps1`):** `133 passed, 0 failed, 72 skipped`.
- **`modules/string` (`run-tests.ps1`):** `67 passed, 0 failed`.
