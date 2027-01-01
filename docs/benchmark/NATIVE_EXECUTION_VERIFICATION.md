# RKCC Native Execution and Differential Verification (Phase 03)

## 1. Execution Verification Levels

Per Phase 03.7, validation tiers are kept strictly separate:
- `REFERENCE_ONLY_VALIDATED`: Verified only against JDK `javac`/JVM via `JavaReferenceRunner`.
- `ASSEMBLY_GENERATED`: Real x86-64 NASM assembly emitted by `X86AssemblyGenerator` (`javacompiler-x86_64`) or `NativeAssemblyGenerator` (`nativecode-standalone-tree`), without ELF64 linking/running.
- `OBJECT_GENERATED` / `EXECUTABLE_GENERATED` / `NATIVE_EXECUTED` / `NATIVE_REFERENCE_MATCHED`: Achieved only when `nasm -f elf64`, `ld`/`gcc -no-pie -lm`, and actual binary execution complete on Linux x86-64 or WSL.
- `BLOCKED`: Linux ELF64 toolchain unavailable on current host.

---

## 2. Observed Verification Results (`windows-11-amd64-jdk21.0.10`)

### A. `modules/javacompiler` (Verified at `b603e06`)
- `mvn -o -B -f modules/javacompiler/pom.xml clean verify`: **`BUILD SUCCESS`** (`197` tests run, `0` failures, `0` errors, **`12` skipped**).
- Skipped tests correspond strictly to Linux ELF64 execution tests (`BackendHardeningAndSemanticsTest`: `2`, `CodeGeneratorTest`: `4`, `DifferentialTestingHarnessTest`: `2`, `FloatingPointEdgeCaseTest`: `1`, `OptimizationPipelineTest`: `1`, `RandomizedArithmeticTest`: `2`), blocked cleanly on Windows 11 due to absent `nasm` and empty WSL distribution list (`wsl -l -v`).

### B. `modules/nativecode` (Audited at `b603e06` on `RKCC-Native-Review`)
- `mvn -B -f modules/nativecode/pom.xml clean verify`: **`BUILD SUCCESS`** (`41` main classes compiled; Surefire reported `No tests to run.` because `src/test/*.java` is non-JUnit and outside `src/test/java`).
- Manual `javac` + `java compiler.nativecode.NativeTestRunner`: **`Passed: 8, failed: 0, skipped: 26`** (the 26 native comparison groups ran JVM `JavaReferenceRunner` and skipped ELF64 binary execution because WSL/`nasm` are absent on Windows).

### C. `modules/benchmark` Supported Catalog & Differential Parity
- Across `27` supported workbook cases (`TC-01`..`TC-17`, `TC-23`..`TC-31`, `TC-40`), `InProcessJavaCompilerAdapter` achieved `1,404` total rows (`54` Config `A`/`C` timed stat groups) with **`0` failures**:
  - `TC-01`..`TC-11`, `TC-15`, `TC-16`, `TC-23`..`TC-28`, `TC-31`: verified `ASSEMBLY_GENERATED` + `JavaReferenceRunner` exact parity (including `TC-12` runtime division-by-zero trap `Ref trap confirmed` and `TC-40` `100/100` random expressions).
  - `TC-17` (`10,001` stmts) & `TC-29` (`10,001` stmts) & `TC-30` (`50,001` stmts): verified `ASSEMBLY_GENERATED` cleanly (`TC-30` hits JVM 64KB single-method limit in `JavaReferenceRunner`, handled cleanly as non-fatal ref skip).
  - `TC-13`, `TC-14`: verified expected `COMPILE_REJECTED`.
- `StandaloneNativeTreeCompilerAdapter` ran independently on its `17` mapped programmatic `INT`/`LONG` tree cases (`476` rows, `17` Config `A` timed groups), generating valid x86-64 NASM (`ASSEMBLY_GENERATED`) with `0` failures while marking `-O1` and Configs `B`/`C`/`D` unsupported/unavailable.

---

## 3. Linux Native Verification Readiness

Because Windows 11 on this machine has only `C:\MinGW\bin` (`gcc 6.3.0`, `ld 2.28`, Windows PE target — incompatible with `-f elf64`), zero `nasm`, and zero installed WSL distributions, full `NATIVE_REFERENCE_MATCHED` ELF64 verification is prepared in [native-verification-ci.yml](../../.github/workflows/native-verification-ci.yml) for `ubuntu-latest`.
