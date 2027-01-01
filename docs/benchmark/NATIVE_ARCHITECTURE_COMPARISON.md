# Side-by-Side Architecture Comparison: `modules/javacompiler` vs. `modules/nativecode`

## 1. Module Comparison

| Dimension | `modules/javacompiler` (`rkcc.compiler.*`) | `modules/nativecode` (`compiler.nativecode.*`) |
|---|---|---|
| **Pipeline Input** | Java source text -> `Lexer` -> `Parser` -> `CompilationUnit` -> `AstSemanticAdapter` -> `SemanticAnalyzer` (`TypedAst`) | Custom AST tree (`NativeProgram`/`NativeFunction`/`NativeExpression`) OR pre-written `.asm` file |
| **Supported Types** | `byte`, `short`, `char`, `int`, `long`, `float`, `double` + explicit primitive casts | `INT`, `LONG`, `BOOLEAN` (no `byte`, `short`, `char`, `float`, `double`) |
| **Operators & Control Flow** | Arithmetic, unary `+`/`-`/`~`, bitwise `&`/`\|`/`^`, shifts `<<`/`>>`/`>>>` (no `if`/`while`/methods yet) | Arithmetic `+ - * / %`, comparisons, `&&`/`||`/`!`, `IfStatement`, `WhileStatement`, `Break`, `Continue`, `FunctionCall` (up to 6 args) |
| **Optimization** | `-O1` `SemanticAstOptimizer` + `InstructionGenerator` immediates + `PeepholeOptimizer` | None |
| **NASM Target & Linking** | `global _start` + `ld` (`sys_write`) for integer-only; `global main` + `gcc -no-pie -lm` for float/double | Always `global main` + `extern printf`/`exit` for `NativeProgram` (`gcc -no-pie -lm`); `ld` fallback for external `.asm` exporting `_start` |
| **Process Runner & Timeout** | `NativeExecutionService` (reaps `ProcessHandle.descendants()` + normalized `\n` LF) | `NativeProcessRunner` (`destroyForcibly()` on main PID only, omits child descendants) |
| **Diagnostics Model** | Structured `Diagnostic` / `DiagnosticCode` / `SourceLocation` / JSON exporter | Unstructured `IllegalArgumentException` / `IllegalStateException` strings (`UnsupportedNativeFeatureException` unused in `codegen`) |
| **Automated Test Integration** | `197` JUnit 5 tests in Surefire (`mvn clean verify` runs all + `-Drkcc.native.required=true` gate) | Custom `NativeTestRunner.main` in `src/test/` (outside Maven Surefire; `mvn verify` runs `0` tests) |

---

## 2. Duplicated Capabilities Identified

1. **Toolchain Probing:** `compiler.nativecode.build.NativeToolchain` and `rkcc.compiler.codegen.NativeToolchainDetector` both probe `os.name`, `os.arch`, `wsl --status`, `nasm -v`, `ld --version`, `gcc --version`, and convert Windows drive paths to `/mnt/<drive>/...`.
2. **NASM -> ld/gcc -> Run Lifecycle:** `NativeBuilder.build(...)` and `NativeExecutionService.execute(...)` implement essentially identical ELF64 assemble/link/execute workflows (`nasm -f elf64`, `gcc -no-pie -lm`, `ld`, temp directory cleanup).

---

## 3. Integration Strategy Evaluation (Options A, B, and C)

| Option | Assessment | Decision |
|---|---|---|
| **A. Reuse existing `JavaCompiler` native execution service** | Verified with 197 JUnit tests, JaCoCo, descendants process cleanup, structured diagnostics, and strict `-Drkcc.native.required=true` CI enforcement | **Adopted as primary Java source-to-NASM-to-ELF64 path** |
| **B. Expose `modules/nativecode` `NativeBuilder` as optional assembler/linker provider** | Avoids rewriting `modules/javacompiler` while letting `modules/benchmark` test & measure `NativeBuilder` independently through a clean `NativeExecutionProvider` interface | **Adopted inside `modules/benchmark` alongside Option A** |
| **C. Benchmark both backends independently** | Enables fair, labeled comparison (`javacompiler-x86_64` vs `nativecode-standalone-tree`) across overlapping arithmetic/variable trees without misrepresenting expression-tree codegen as Java source compilation | **Adopted strictly in `modules/benchmark` with explicit backend labels** |

---

## 4. Boundary Preservation

- `modules/javacompiler` keeps its verified pipeline and `NativeExecutionService` untouched, with zero dependency on `modules/nativecode`.
- `modules/nativecode` remains untouched during review; contributor correction proposals are documented cleanly in [NATIVE_ISSUE_REGISTER.md](NATIVE_ISSUE_REGISTER.md).
- `modules/benchmark` consumes both via provider-independent contracts (`NativeExecutionProvider` & `CompilerAdapter`) without creating circular dependencies.
