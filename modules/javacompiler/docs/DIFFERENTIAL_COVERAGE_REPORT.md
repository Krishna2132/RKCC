# RKCC JavaCompiler — Differential Coverage & Defect Report (Phases B–C)

## 1. Tested Baseline & Environment
- **Branch:** `krishna/compiler-differential-testing` (branched from `upstream/main` at `fc3bc3140ffb63a9ce3403133caa550b22fd5908`)
- **Phase B Linux & Windows CI Verification:** Commit `94e89b6b3683c09ad81c0c3a5db8cc1ce7959b69` — Run [`51850306491`](https://github.com/Krishna2132/RKCC/actions/runs/51850306491) (`success` on Linux strict `-Drkcc.native.required=true` with `0` skipped, and Windows).
- **Phase C Full Corpus CI Verification:** Commit `f1a4f1ef54809a893e7e4a0dac67c23ba26182e9` — Run [`51867517788`](https://github.com/Krishna2132/RKCC/actions/runs/51867517788) (`success` on Linux [`160356605725`](https://github.com/Krishna2132/RKCC/actions/runs/51867517788/job/160356605725) and Windows [`160356605944`](https://github.com/Krishna2132/RKCC/actions/runs/51867517788/job/160356605944)).
- **Local Windows Host:** Java `21.0.10` (`--release 17`), Maven `3.9.11`, Windows 11 `amd64` (`Tests run: 320, Failures: 0, Errors: 0, Skipped: 14`; native execution marked `ENVIRONMENT_UNAVAILABLE` due to absent NASM/Linux ELF64 runtime).
- **Production Compiler Source Changes:** `0` files modified under `modules/javacompiler/src/main`.

## 2. Supported Java Subset Scope (`upstream/main` `fc3bc31`)
- **Supported:** Flat declaration statements (`<primitive> name [= expr];`) and assignment statements (`name = expr;`) across `byte`, `short`, `char`, `int`, `long`, `float`, `double`; unary (`+`, `-`, `~`), binary (`+`, `-`, `*`, `/`, `%`, `&`, `|`, `^`, `<<`, `>>`, `>>>`), explicit casts `(type)`, integer/hex/binary/floating/hex-float/char literals.
- **Unsupported (Cleanly Rejected):** `boolean`, `true`/`false`, `&&`/`||`/`!`, comparisons (`==`, `!=`, `<`, `>`, `<=`, `>=`), `if`/`else`, `while`/`for`, `{}` blocks, `++`/`--`, compound assignments (`+=`, `-=`), methods, arrays, classes.

## 3. Phase C Deterministic Regression Coverage Matrix

| Category | Test Class | Unique Programs | JUnit Cases | Linux 4-Way Native Comparisons | Windows Result | Linux CI (`51867517788`) |
|---|---|---|---|---|---|---|
| A — Integer Arithmetic | `IntegerArithmeticDifferentialTest` | 10 (`INT-001`..`010`) | 10 | 40 (`10 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| B — Integer Overflow | `IntegerOverflowDifferentialTest` | 9 (`OVF-001`..`009`) | 9 | 36 (`9 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| C — Division & Remainder | `DivisionRemainderDifferentialTest` | 12 (`DIV-001`..`012`) | 12 | 48 (`12 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| D — Floating-Point Semantics | `FloatingPointDifferentialTest` | 12 (`FP-001`..`012`) | 12 | 48 (`12 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| E — Numeric Promotion & Casts | `NumericConversionDifferentialTest` | 10 (`CAST-001`..`010`) | 10 | 40 (`10 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| F — Bitwise & Shift Masking | `BitwiseShiftDifferentialTest` | 9 (`SHIFT-001`..`009`) | 9 | 36 (`9 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| G — Assignments & Dependencies | `AssignmentDifferentialTest` | 8 (`ASSIGN-001`..`008`) | 8 | 32 (`8 × 4`) | JVM + 4-cfg compile PASS (`ENV_UNAVAILABLE`) | PASS (`0` failures) |
| H — Eval Order / Trap Preservation | `ControlFlowDifferentialTest` | 6 (`CTRL-001`..`006`) + 8 unsup | 7 | 24 (`6 × 4`) | JVM + 4-cfg compile/reject PASS | PASS (`0` failures) |
| I — Optimization Equivalence | `OptimizationEquivalenceDifferentialTest` | 12 (`OPT-001`..`012`) + reduction | 13 | 48 (`12 × 4`) | JVM + 4-cfg compile/opt PASS | PASS (`0` failures) |
| J — Invalid Program Diagnostics | `InvalidProgramDifferentialTest` | 12 (`INVALID-001`..`012`) | 12 | N/A (`48` rejected) | 4-cfg rejection + `javac` PASS | PASS (`0` failures) |
| **Total Phase C Corpus** | **10 Category Classes** | **100** (`88` valid + `12` invalid) | **102** | **352** (+12 smoke = 364) | **102/102 PASS** (`0` native skips masked) | **PASS (`320` total, `0` skipped)** |

## 4. Documented Defects Discovered During Audit (Production Code Untouched)

| Bug ID | Severity | Affected Area / Commit | Expected Behavior | Actual Defect & Root Cause Evidence | Proposed Phase D / Integration Fix |
|---|---|---|---|---|---|
| `RKCC-BUG-001` | Low | `IrAndMetricsPipelineTest.java:123-124` (`fc3bc31`) | Variable `tacO1` tests `TAC_O1` (`useTacBackend = true`, `OptimizationLevel.STANDARD`). | Calls `CompilationRequest.of("tac1.java", source, OptimizationLevel.STANDARD)`, setting `useTacBackend = false` (`DEFAULT_O1`). | Construct `CompilationRequest` with `useTacBackend = true` and verify all 4 configurations in `IrAndMetricsPipelineTest`. |
| `RKCC-BUG-002` | Medium | `CompilerPipeline.java:332-439`, `517-548` (`fc3bc31`) | `DEFAULT_O1` should time `SemanticAstOptimizer` in `optimizationTimeNanos` and avoid misleading TAC comments/timings; `callGraph*` metrics distinguished clearly. | Stage 6 always executes `TacOptimizer` and writes `optNanos` even when `useTacBackend = false`; Stage 7 discards `optimizedTacProgram` and runs `SemanticAstOptimizer` inside `asmGenNanos`. Line 413 comment incorrectly claims TAC backend runs at `-O1`. | Attribute `optimizationTimeNanos` to the active backend's optimizer (`SemanticAstOptimizer` vs `TacOptimizer`) or run `TacOptimizer` only when requested/needed, and align line 413 comment. |
