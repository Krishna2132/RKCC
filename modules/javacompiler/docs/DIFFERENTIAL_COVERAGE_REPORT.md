# RKCC JavaCompiler — Differential Coverage & Defect Report (Phases B–D / PR #18 Reconciliation)

## 1. Tested Baseline & Environment
- **Reconciliation Branch:** `krishna/integrate-differential-testing` (branched from `upstream/main` `ca425a5567452d0c08ccb0f9d2ff570e8e3d6e43`, integrating `krishna/compiler-differential-testing` `ad8ca03` via history-preserving merge `9175dd2`)
- **Historical Phase B/C Checkpoints:** Phase B `94e89b6` (Run `51850306491`), Phase C `f1a4f1e` (Run `51867517788`)

## 2. Supported Java Subset Scope (`ca425a5`)
- **4-Way Native Supported (`Default -O0`, `Default -O1`, `TAC -O0`, `TAC -O1`):** Flat declarations and assignments across `byte`, `short`, `char`, `int`, `long`, `float`, `double`; unary (`+`, `-`, `~`), binary (`+`, `-`, `*`, `/`, `%`, `&`, `|`, `^`, `<<`, `>>`, `>>>`), explicit casts `(type)`, integer/hex/binary/floating/hex-float/char literals.
- **Default `-O0` / `-O1` Supported (`--tac-codegen` returns structured `IR_GENERATION` / `GEN_UNSUPPORTED_OPERATION`):** `boolean`, `true`/`false`, `!`, `&&`/`||`, relational comparisons (`==`, `!=`, `<`, `<=`, `>`, `>=`), `{}` blocks, `if`/`else`, `while`, `for`, `break`/`continue`, `++`/`--`.
- **Unsupported (Cleanly Rejected):** mixed boolean/int assignments (`int z = x < y;`), compound assignments (`+=`), `do-while`, `switch`, arrays, methods, classes.

## 3. Reconciled Deterministic Differential Corpus

| Category | Test Class | Unique Cases | Linux / Windows Coverage |
|---|---|---|---|
| A — Integer Arithmetic | `IntegerArithmeticDifferentialTest` | 10 (`INT-001`..`010`) | 4-way JVM + ELF64 |
| B — Integer Overflow | `IntegerOverflowDifferentialTest` | 9 (`OVF-001`..`009`) | 4-way JVM + ELF64 |
| C — Division & Remainder | `DivisionRemainderDifferentialTest` | 12 (`DIV-001`..`012`) | 4-way JVM + ELF64 |
| D — Floating-Point Semantics | `FloatingPointDifferentialTest` | 12 (`FP-001`..`012`) | 4-way JVM + ELF64 (`rawBits`) |
| E — Numeric Promotion & Casts | `NumericConversionDifferentialTest` | 10 (`CAST-001`..`010`) | 4-way JVM + ELF64 |
| F — Bitwise & Shift Masking | `BitwiseShiftDifferentialTest` | 9 (`SHIFT-001`..`009`) | 4-way JVM + ELF64 |
| G — Assignments & Dependencies | `AssignmentDifferentialTest` | 8 (`ASSIGN-001`..`008`) | 4-way JVM + ELF64 |
| H — Eval Order & Control Flow | `ControlFlowDifferentialTest` | 6 (`CTRL-001`..`006`) + 7 (`CTRL-CF-001`..`007`) + 5 unsup | 4-way trap order + Default `-O0`/`-O1` control flow (`GEN_UNSUPPORTED_OPERATION` on TAC) |
| I — Optimization Equivalence | `OptimizationEquivalenceDifferentialTest` | 12 (`OPT-001`..`012`) + reduction | 4-way JVM + ELF64 |
| J — Invalid Program Diagnostics | `InvalidProgramDifferentialTest` | 12 (`INVALID-001`..`012`) | 4-way diagnostic rejection + `javac` |
| Framework & Cache Parity | `FourWayDifferentialFrameworkTest` | 7 | Self-tests + 4-way smoke + `CompilationCache` parity & backend isolation |
| Stage Metrics Regression | `OptimizationStageMetricsRegressionTest` | 1 | `RKCC-BUG-002` AST/TAC optimizer timing attribution + cache-hit invariants |

## 4. Defect Resolution Status

| Bug ID | Severity | Status | Resolution Summary |
|---|---|---|---|
| `RKCC-BUG-001` | Low | **RESOLVED** | Updated `IrAndMetricsPipelineTest` so `tacO1` constructs `CompilationRequest(..., OptimizationLevel.STANDARD, true)` and verifies backend/optimizer exclusivity (`DEFAULT_O1` vs `TAC_O1`). |
| `RKCC-BUG-002` | Medium | **RESOLVED** | Updated `CompilerPipeline.java` so `CompilerMetrics.assemblyGenerationTimeNanos` excludes `SemanticAstOptimizer` duration (matching `CompilationMetrics.codegenNanos`) and `CompilerMetrics.optimizationTimeNanos` sums executed TAC + Semantic AST optimization durations (fixing control-flow `DEFAULT_O1` `null` timing while preserving exposed `-O1` `optimizedTacProgram`). |
