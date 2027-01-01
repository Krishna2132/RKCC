# RKCC Native Feature and Toolchain Capability Matrix

## 1. Compiler & Native Backend Feature Matrix

| Category / Feature | `javacompiler` (`rkcc.compiler.*`) | `nativecode` (`compiler.nativecode.*`) | Classification |
|---|---|---|---|
| **Java source parsing** | Declarations/assignments/numeric expressions | None (programmatic tree / `.asm` input) | **VERIFIED** (`javacompiler`) / **MISSING** (`nativecode`) |
| **Arithmetic `+`, `-`, `*`, `/`, `%`** | Full numeric promotions across 7 primitives | `INT` & `LONG` (`BinaryExpression`) | **VERIFIED** (NASM generation) / **IMPLEMENTED BUT UNVERIFIED** (ELF64 on Linux only) |
| **Signed `/` and `%`, `MIN_VALUE / -1`, div-by-zero trap** | `idiv` / `cqo` / `MIN_VALUE` guards / `__div_zero` | `cqo`/`idiv` + `0x8000000000000000 / -1` guard + `division_by_zero` | **VERIFIED** (ASM) / **IMPLEMENTED BUT UNVERIFIED** (Windows skips ELF64) |
| **`byte`, `short`, `char` width & narrowing** | Supported (`movsx`/`movzx`/range checks) | Unsupported | **VERIFIED** (`javacompiler`) / **UNSUPPORTED** (`nativecode`) |
| **`float` / `double` SSE/SSE2, `NaN`/`Inf`/`-0.0`/`fmod`** | Supported (`FloatingPointInstructionGenerator`, `gcc -lm`) | Unsupported (`NativeType` lacks float/double) | **VERIFIED** (`javacompiler`) / **MISSING** (`nativecode`) |
| **Bitwise `&`, `\|`, `^`, `~` & Shifts `<<`, `>>`, `>>>`** | Supported on integral types | Unsupported | **VERIFIED** (`javacompiler`) / **UNSUPPORTED** (`nativecode`) |
| **`boolean`, `if/else`, `while`, `break`, `continue`, functions** | Token keywords only (no parser/codegen) | Supported in standalone tree (`ControlFlowTests`, `MethodTests`) | **UNSUPPORTED** (`javacompiler`) / **IMPLEMENTED BUT UNVERIFIED** (`nativecode` ASM/ref) |
| **NASM `-f elf64`, `ld`, `gcc -no-pie -lm` execution** | `NativeExecutionService` | `NativeBuilder` | **IMPLEMENTED BUT UNVERIFIED** *(Blocked on Windows host without WSL distro)* |
| **Windows PE executable generation** | Unsupported | Unsupported | **UNSUPPORTED** |

---

## 2. Host Toolchain Audit (`windows-11-amd64-jdk21.0.10`)

| Tool / Runtime | Status | Version / Location | Target Format | Execution Verdict |
|---|---|---|---|---|
| **JDK / `javac`** | Installed | `21.0.10+8-LTS-217` (`java` & `javac`) | JVM Bytecode | Available (`JavaReferenceRunner` active) |
| **Apache Maven** | Installed | `3.9.11` (`C:\Program Files\apache-maven-3.9.11`) | Build Tool | Available |
| **MinGW `gcc` / `ld`** | Installed (`C:\MinGW\bin`) | `gcc 6.3.0` (`MinGW.org`), `GNU ld 2.28` | Windows 32/PE | **Incompatible** with Linux ELF64 (`x86_64-nasm-proposed`) |
| **NASM** | **Missing** | Not on `PATH` | Linux ELF64 | **BLOCKED** |
| **WSL Linux Distribution** | **Missing Distro** | `wsl.exe` present; `wsl -l -v` reports no installed distro | Linux ELF64 | **BLOCKED** |
| **Linux x86-64 Kernel** | Absent natively | Host OS is Windows 11 `10.0` `amd64` | Linux ELF64 | Use `ubuntu-latest` CI workflow |
