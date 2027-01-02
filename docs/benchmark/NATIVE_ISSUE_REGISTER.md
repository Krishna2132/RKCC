# RKCC Native Review Defect and Blocker Register (Phase 03)

## 1. Implementation Defects Identified in `modules/nativecode/`

| Issue ID | Severity | File & Line | Summary | Root Cause & Impact | Proposed Contributor Correction |
|---|---|---|---|---|---|
| `DEF-NAT-01` | **MEDIUM** | `modules/nativecode/pom.xml:1-33` | `mvn clean verify` runs `0` tests | `src/test/*.java` sits outside Maven `src/test/java` and uses custom `NativeTestRunner.main` rather than JUnit 5 Surefire; failures do not gate Maven CI automatically. | Wrap `ControlFlowTests`, `MethodTests`, and `NativeTestRunner` checks in JUnit 5 `@Test` classes under `src/test/java/compiler/nativecode/` or configure `build-helper-maven-plugin` / `exec-maven-plugin`. |
| `DEF-NAT-02` | **MEDIUM** | `modules/nativecode/src/main/java/compiler/nativecode/build/NativeProcessRunner.java:35-46` | Process timeout omits descendant process tree cleanup | Calling `process.destroyForcibly()` only kills the top-level PID (e.g. `wsl.exe`), leaving child compilers/binaries orphaned on timeout. | Terminate `process.descendants()` forcibly before `process.destroyForcibly()`, matching `NativeExecutionService`. |
| `DEF-NAT-03` | **MEDIUM** | `modules/nativecode/src/test/NativeTestSupport.java:16-26` | Non-recursive temp cleanup can leak folder | `finally` deletes only `program` and `program.asm`; if `NativeCompiler.build` or future tools create `.o` / `.elf` files in `folder`, `Files.deleteIfExists(folder)` leaves temp files or fails quietly. | Replace manual file deletes with recursive reverse-order `Files.walk(folder)` cleanup. |
| `DEF-NAT-04` | **MEDIUM** | `modules/nativecode/src/main/java/compiler/nativecode/NativeCompiler.java:62-95` | `--input` accepts non-`.asm` files without extension validation | `--demo` enforces `.asm` suffix (lines 97-99), while `--input` skips extension validation and relies only on downstream directive scan. | Validate readable regular file + expected extension or provide explicit CLI diagnostic error. |
| `DEF-NAT-05` | **HIGH** *(Integration)* | `modules/nativecode/` (`NativeType.java`, `tree/*`) | Incompatible AST/type model & missing `JavaCompiler` bridge | Supports only `INT`, `LONG`, `BOOLEAN` arithmetic (`+ - * / %`), lacking `byte`/`short`/`char`/`float`/`double`, shifts, casts, and `rkcc.compiler.semantic.SemanticNode` adapter. | Expose either a `SemanticNode` lowering adapter or preserve `modules/javacompiler`'s `X86AssemblyGenerator` and use `NativeBuilder` only as an interchangeable ELF64 execution provider. |
| `DEF-NAT-06` | **LOW** | `modules/nativecode/.gitignore:1-3` | Missing `target/` ignore rule | `.gitignore` lists `build/`, `.build/`, `*.o` but omits Maven `target/`, causing untracked files after every `mvn compile`/`verify`. | Append `target/` to `modules/nativecode/.gitignore`. |

---

## 2. Environmental & Upstream Feature Blockers (Non-Defects)

| Blocker ID | Scope | Cause | Impact | Resolution Path |
|---|---|---|---|---|
| `ENV-WIN-01` | Local ELF64 execution | Windows 11 host lacks `nasm` and an installed WSL x86-64 distro (`MinGW` GCC 6.3.0 / `ld` 2.28 target Windows PE only) | `Assemble ms`, `Link ms`, `Native run ms`, `Binary bytes` remain `null`; `12` `javacompiler` + `26` `NativeTestRunner` native checks skip cleanly | Execute on Linux (`ubuntu-latest`) via `.github/workflows/native-verification-ci.yml` |
| `BLK-IR-01` | `TAC`, `Graph`, `-O1` TAC opts | No IR/TAC or graph module integrated in `modules/javacompiler` | `TAC ms`, `TAC before/after`, `Graph ms` remain `null`; `3` JUnit TAC/Graph benchmark tests skip via `Assumptions` | Ready for ingestion via `IrTelemetryContract` once merged |
| `BLK-ACC-01` | Configs `B` and `D` | No compiler caching or acceleration flags exist | Configs `B` and `D` marked `Unavailable` | Ready once acceleration flags are implemented |
