# RKCC Native Backend Contribution Audit (`modules/nativecode/`)

**Audited Worktree:** `C:\Users\krish\Documents\RKCC\RKCC-Native-Review` (`krishna/review-native-toolchain`)
**Verified Upstream Base Commit:** `b603e068ecd7f07d24deda29a7c023d814ee6feb` (`b603e06`, `upstream/main`)
**Contributor:** Ayush (`ayushwalgaonkar@gmail.com`)
**Commit History Range:** `d3dd963` through `b603e06` (16 incremental commits on December 22, 2026)

---

## 1. Component & File Inventory

| Component | Path | Responsibility | Inputs / Outputs | Limitations / Exceptions |
|---|---|---|---|---|
| `pom.xml` | `modules/nativecode/pom.xml` | Maven build (`rkcc.native:native-toolchain`, Java 17) | Java 41 main classes -> JAR | Pinned `maven-jar-plugin:3.4.2`; lacks `<testSourceDirectory>`/JUnit config (`mvn verify` runs 0 tests) |
| `NativeCompiler` | `compiler.nativecode.NativeCompiler` | CLI & top-level facade (`--demo`, `--input`, `--output`, `--run`) | `.asm` or `NativeExpression`/`NativeProgram` -> `.asm` + `NativeBuildResult` | Does not accept `.java` source text; `.asm` suffix validation applies only to `--demo` |
| `NativeBuilder` | `compiler.nativecode.build.NativeBuilder` | Orchestrates `nasm -f elf64`, `ld`/`gcc -no-pie -lm`, and execution | Trusted `.asm` + output path -> ELF64 binary + `NativeBuildResult` | Requires `global _start` (`ld`) or `global main` (`gcc`); throws `IllegalStateException`/`IllegalArgumentException` |
| `NativeToolchain` | `compiler.nativecode.build.NativeToolchain` | Detects Linux x86-64 or WSL (`nasm`, `ld`, `gcc`) + `/mnt/<drive>` translation | OS/arch env -> tool commands | Probes `wsl -e uname -m`; no installed WSL distro on this Windows host |
| `NativeProcessRunner` | `compiler.nativecode.build.NativeProcessRunner` | Runs OS subprocesses with `1 MB` stdout/stderr cap & timeout | `List<String>` cmd + timeout -> `NativeProcessResult` | Calls `process.destroyForcibly()` on timeout without reaping `descendants()` |
| `NativeAssemblyGenerator` | `compiler.nativecode.codegen.NativeAssemblyGenerator` | Emits Linux x86-64 NASM (`bits 64`, `default rel`, `global main`) | `NativeProgram` / `NativeExpression` -> NASM text | Uses System V ABI + `printf`/`exit` via `gcc`; no `.rodata` float/double support |
| `ExpressionGenerator` / `StatementGenerator` | `compiler.nativecode.codegen.*` | Lowers `BinaryExpression`, `ComparisonExpression`, `LogicalExpression`, `NotExpression`, `If`, `While`, `Break`, `Continue`, `Return`, `Print`, `FunctionCall` | Programmatic tree nodes -> x86-64 NASM | Supports only `INT`, `LONG`, `BOOLEAN` (`+ - * / %`, comparisons, `&&`/`||`/`!`); no unary `-`, bitwise, shifts, casts, floats, arrays |
| `SystemVCallingConvention` | `compiler.nativecode.codegen.SystemVCallingConvention` | 6-reg arg passing (`rdi..r9`), stack alignment (`and rsp, -16`), `printf`/`exit` | `FunctionCall`, `NativeParameter` | Rejects `> 6` parameters; rejects `long -> int` narrowing; boolean printing throws `IllegalArgumentException` |
| AST Tree Models | `compiler.nativecode.tree.*` | Custom `NativeProgram`, `NativeFunction`, `NativeStatement`, `NativeExpression` (`23` files) | Programmatic construction | Separate type/AST hierarchy incompatible with `rkcc.compiler.ast` and `SemanticNode` |
| Test Harness | `modules/nativecode/src/test/*.java` (`7` files) | `NativeTestRunner`, `ControlFlowTests`, `MethodTests`, `JavaReferenceRunner`, `NativeTestSupport`, `AssemblyCallCheck` | `NativeProgram` vs `javac` reference | Compiled via manual `javac`/`java`; skipped 26 native-exec groups on Windows (`8 passed, 0 failed, 26 skipped`) |

---

## 2. 20-Question Source-Evidenced Compliance Checklist

| # | Question | Status | Code Evidence |
|---|---|---|---|
| 1 | Accepts Java source directly? | **MISSING** | `NativeCompiler.main` reads `--input <program.asm>` or `--demo <output.asm>`; zero `.java` lexer/parser |
| 2 | Accepts an existing assembly file? | **VERIFIED** | `NativeCompiler.build(Path assembly, Path executable, boolean run)` delegates directly to `NativeBuilder.build` |
| 3 | Accepts its own expression tree? | **VERIFIED** | `NativeCompiler.generateAssembly(NativeExpression)` & `generateAssembly(NativeProgram)` (`NativeAssemblyGenerator.java:18,87`) |
| 4 | Compatible with `JavaCompiler` AST (`rkcc.compiler.ast`)? | **UNSUPPORTED** | Uses unrelated `compiler.nativecode.tree.*` classes with zero dependency on `rkcc.compiler.*` |
| 5 | Can consume `SemanticAnalyzer` output (`SemanticNode`/`TypedAst`)? | **MISSING** | No adapter or dependency on `rkcc.compiler.semantic.*` exists |
| 6 | Generates its own NASM assembly? | **VERIFIED** | `NativeAssemblyGenerator`, `StatementGenerator`, `ExpressionGenerator`, `DataSectionBuilder` emit `bits 64` NASM |
| 7 | Invokes NASM? | **IMPLEMENTED BUT UNVERIFIED** *(Blocked on Windows)* | `NativeBuilder.java:67-69` runs `nasm -f elf64 <input> -o program.o`; verified syntax only; runtime blocked here |
| 8 | Creates ELF64 object files? | **IMPLEMENTED BUT UNVERIFIED** *(Blocked on Windows)* | `-f elf64` passed to `nasm` (`NativeBuilder.java:67`) |
| 9 | Integrates GNU `ld`? | **IMPLEMENTED BUT UNVERIFIED** *(Blocked on Windows)* | `NativeBuilder.java:76-78` links `_start`-only programs via `ld program.o -o <out>` |
| 10 | Integrates GCC and `libc`/`libm`? | **IMPLEMENTED BUT UNVERIFIED** *(Blocked on Windows)* | `NativeBuilder.java:72-75` runs `gcc -no-pie program.o -lm -o <out>` whenever `global main` or `extern` is present |
| 11 | Executes the resulting binary? | **IMPLEMENTED BUT UNVERIFIED** *(Blocked on Windows)* | `NativeBuilder.java:84-90` invokes binary via `NativeProcessRunner` when `runProgram == true` |
| 12 | Captures stdout and stderr? | **VERIFIED** | `NativeProcessRunner.java:26-34` reads both streams asynchronously up to `1 MB` cap into `NativeProcessResult` |
| 13 | Reports exit codes? | **VERIFIED** | `NativeBuildResult.getProgramExitCode()` & `NativeCompiler.java:119` (`Program exit code: ...`) |
| 14 | Implements process timeouts? | **PARTIALLY IMPLEMENTED** | `NativeProcessRunner.java:35-38` enforces timeouts (`20s` build, `10s` run) via `destroyForcibly()`, but lacks `descendants()` cleanup |
| 15 | Supports Linux? | **IMPLEMENTED BUT UNVERIFIED** | `NativeToolchain.detect()` supports `NativeMode.LINUX` on `amd64`/`x86_64`; awaits Linux CI execution |
| 16 | Supports Windows through WSL? | **BLOCKED** | `NativeToolchain.detect()` checks `wsl --status` + `wsl -e uname -m` + `/mnt/<drive>`, blocked by missing WSL distro on host |
| 17 | Generates native Windows PE executables? | **UNSUPPORTED** | Backend exclusively emits Linux ELF64 System V / NASM assembly; cannot target Windows PE |
| 18 | Supports floating-point operations? | **MISSING** | `NativeType` has only `INT`, `LONG`, `BOOLEAN`; zero XMM/SSE/SSE2 or float/double support |
| 19 | Supports our existing mathematical test cases (`TC-01`..`TC-40`)? | **PARTIALLY IMPLEMENTED** | Tree API handles core `int`/`long` `+ - * / %`, loops, recursion, and comparisons (`ControlFlowTests`/`MethodTests`), but lacks `.java` parsing, shifts (`TC-09`), `float`/`double` (`TC-11`, `TC-25`), `byte`/`char` (`TC-13`), arrays (`TC-22`, `TC-32`, `TC-35`, `TC-38`, `TC-39`) |
| 20 | Fully integrated or still standalone? | **PARTIALLY IMPLEMENTED (Standalone)** | Completely isolated Maven module `rkcc.native:native-toolchain`; zero callers in `modules/javacompiler/` or `modules/studio/` |
