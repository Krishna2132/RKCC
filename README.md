# RKCC
This is a project, for a Compiler Collection Framework and a Code Editor specifically for Java, C/Cpp and Python Projects. It gives you a build environment for creating and customizing codes and repositories.

## Repository Modules

| Module | Location | Purpose | Status |
| --- | --- | --- | --- |
| **JavaCompiler** | [`modules/javacompiler/`](modules/javacompiler/README.md) | Modular Java-to-x86-64 NASM compiler pipeline (`byte`, `short`, `char`, `int`, `long`) | Integrated & verified (`162` tests; Windows & Linux NASM CI) |
| **RKCC Studio** | [`modules/studio/`](modules/studio/README.md) | Desktop IDE workspace application | Existing module preserved untouched |
| **Boolean Prototype** | [`modules/boolean/`](modules/boolean/docs/BOOLEAN_MODULE.md) | Standalone boolean type module prototype | Existing module preserved untouched |
| **Legacy Swing Editor** | `src/java/editor/` | Early desktop editor entry point | Existing code preserved untouched |

---

## `modules/javacompiler` — Integrated Java-to-x86-64 Compiler

- **Source Provenance:** Integrated with full preserved Git history via `git subtree add --prefix=modules/javacompiler` from [`Krishna2132/JavaCompiler`](https://github.com/Krishna2132/JavaCompiler) (Integration PR `#4`, verified `main` commit `60f4d11`).
- **Compiler Architecture:** `Java Source -> Lexer -> ListTokenStream -> Parser (TypeRegistry / IntegralTypeParser) -> AstSemanticAdapter -> SemanticAnalyzer (TypedAst) -> X86AssemblyGenerator -> Linux x86-64 NASM ELF64`.
- **Supported Language Subset:** `byte`, `short`, `char` (unsigned 16-bit), `int`, `long`; declarations, assignments, unary `+`/`-`/`~`, binary `+`, `-`, `*`, `/`, `%`, `&`, `|`, `^`, `<<`, `>>`, `>>>`, `MIN_VALUE / -1` overflow guards, and runtime `__div_zero` traps.
- **Team Contributions:**
  - **Krishna:** Compiler core contracts (`AbstractTypeParser`, `TypeRegistry`), lexer, token stream, diagnostics, `CompilerPipeline`, `CompilerStageJsonExporter`, `CompilerCli`, native toolchain/execution framework, and differential test harness.
  - **Jatin:** Parser and concrete AST nodes (`rkcc.compiler.parser`, `rkcc.compiler.ast`).
  - **Janesh:** Integer type system (`IntegerType`, promotions, range validation) and `SemanticAnalyzer` / `SymbolTable` (`rkcc.compiler.types`, `rkcc.compiler.semantic`).
  - **Riya:** Linux x86-64 NASM assembly generator (`rkcc.compiler.codegen`).
  - **Pending Integrations:** Ayush's `String` type module and unifying `modules/boolean/` (Ankit) into `TypeRegistry` remain future PRs.

### Build, Test & CLI Instructions

```bash
# Build and run all unit, differential, and randomized JVM tests (Windows or Linux)
mvn -B -f modules/javacompiler/pom.xml clean verify

# Run strict native ELF64 assembly + GNU ld + native execution verification (Linux / WSL w/ nasm + binutils)
mvn -B -f modules/javacompiler/pom.xml clean verify -Drkcc.native.required=true

# Inspect compiler pipeline stages & generate x86-64 NASM assembly
java -cp modules/javacompiler/target/classes rkcc.compiler.integration.CompilerCli --input modules/javacompiler/examples/01_basic_arithmetic.java --tokens --ast --semantic --verbose

# Export structured JSON stage outputs (ready for future RKCC Studio / Neovim tooling integration)
java -cp modules/javacompiler/target/classes rkcc.compiler.integration.CompilerCli --input modules/javacompiler/examples/02_integral_types.java --json
```

### Current Limitations & Future Roadmap

- Native Linux ELF64 assembly/linking/execution requires `nasm` and GNU `ld` (`binutils`); on Windows hosts without WSL/NASM, the 8 native execution tests skip cleanly via `NativeTestPreconditions`.
- Unsupported features: `String`, `boolean` pipeline integration, `float`, `double`, arrays, control flow, methods, classes, parser-level casts, MLIR/LLVM backends, and direct Neovim/RKCC Studio UI wiring (planned future milestones).
