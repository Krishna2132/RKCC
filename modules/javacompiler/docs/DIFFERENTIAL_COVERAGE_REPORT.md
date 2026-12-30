# RKCC JavaCompiler — Differential Coverage & Defect Report (Phases B–D & Phase III TAC Control Flow)

## 1. Tested Baseline & Environment
- **Official Post-PR #19 Main Baseline:** `d2e57abf6530cb5f73a8cb7b07bb7a326a11aba5` (`krishna/integrate-differential-testing` `e99060f` merged via PR #19)
- **Phase III Branch:** `krishna/tac-controlflow` (adding native TAC boolean, relational, short-circuit, branching, loop, and `++`/`--` lowering)

## 2. Supported Java Subset Scope
- **4-Way Native Supported (`Default -O0`, `Default -O1`, `TAC -O0`, `TAC -O1`):** Declarations and assignments across `byte`, `short`, `char`, `int`, `long`, `float`, `double`, and `boolean` (`true`/`false`); unary (`+`, `-`, `~`, `!`), binary (`+`, `-`, `*`, `/`, `%`, `&`, `|`, `^`, `<<`, `>>`, `>>>`, `==`, `!=`, `<`, `<=`, `>`, `>=`, short-circuit `&&`/`||`), integral `++`/`--`, explicit numeric casts `(type)`, `{}` scoped blocks, `if`/`else`, `while`, `for`, `break`, and `continue`.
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
| H — Eval Order & Control Flow | `ControlFlowDifferentialTest` | 6 (`CTRL-001`..`006`) + 15 (`CTRL-CF-001`..`015`) + 5 unsup | **Full 4-way JVM + ELF64** (all 4 configs) + syntax rejection |
| I — Optimization Equivalence | `OptimizationEquivalenceDifferentialTest` | 12 (`OPT-001`..`012`) + reduction | 4-way JVM + ELF64 |
| J — Invalid Program Diagnostics | `InvalidProgramDifferentialTest` | 12 (`INVALID-001`..`012`) | 4-way diagnostic rejection + `javac` |
| Framework & Cache Parity | `FourWayDifferentialFrameworkTest` | 7 | Self-tests + 4-way smoke + `CompilationCache` parity & control-flow isolation |
| Stage Metrics Regression | `OptimizationStageMetricsRegressionTest` | 1 | `RKCC-BUG-002` AST/TAC optimizer timing attribution + cache-hit invariants |

## 4. Defect Resolution Status

| Bug ID | Severity | Status | Resolution Summary |
|---|---|---|---|
| `RKCC-BUG-001` | Low | **RESOLVED** | Updated `IrAndMetricsPipelineTest` so `tacO1` constructs `CompilationRequest(..., OptimizationLevel.STANDARD, true)` and verifies backend/optimizer exclusivity (`DEFAULT_O1` vs `TAC_O1`). |
| `RKCC-BUG-002` | Medium | **RESOLVED** | Updated `CompilerPipeline.java` so `CompilerMetrics.assemblyGenerationTimeNanos` excludes `SemanticAstOptimizer` duration (matching `CompilationMetrics.codegenNanos`) and `CompilerMetrics.optimizationTimeNanos` sums executed TAC + Semantic AST optimization durations (fixing control-flow `DEFAULT_O1` `null` timing while preserving exposed `-O1` `optimizedTacProgram`). |
