# RKCC Compiler Benchmark Infrastructure & Measurement Contracts (Phase 01)

## 1. Benchmark Location & Isolation

The standalone benchmarking harness lives under `modules/benchmark/` (`rkcc.compiler:compiler-benchmark`) and consumes `rkcc.compiler:javacompiler` as a Maven dependency. Normal compiler usage (`modules/javacompiler`) does not depend on benchmark tooling, and existing `modules/studio` UI code remains untouched.

---

## 2. Planned Experimental Matrix (`A` / `B` / `C` / `D`)

| Config | Acceleration | Optimization | Mapping on `upstream/main` (`b603e06`) |
|---|---|---|---|
| **A** | Disabled | `O0` (`OptimizationLevel.NONE`) | **Available** — runs `CompilerPipeline` stages with optimization off |
| **B** | Enabled | `O0` | **Unavailable** — acceleration/caching module absent; never simulated |
| **C** | Disabled | `O1` (`OptimizationLevel.STANDARD`) | **Available** — runs `CompilerPipeline` stages with `-O1` passes |
| **D** | Enabled | `O1` | **Unavailable** — acceleration/caching module absent; never simulated |

Comparison rules (matching `RKCC_Compiler_Testing_and_Performance_Tracker.xlsx`):
- `A vs B`: Isolates acceleration (`O0`) — pending Config B implementation.
- `C vs D`: Isolates acceleration (`O1`) — pending Config D implementation.
- `A vs C`: Isolates optimization (`-O0` vs `-O1`, acceleration disabled) — **active today**.
- `B vs D`: Isolates optimization (acceleration enabled) — pending Configs B & D.

---

## 3. Monotonic Timing & Non-Overlapping Stage Boundaries

All elapsed stage durations are measured in nanoseconds using `System.nanoTime()` and converted to milliseconds (`nanos / 1_000_000.0`) only in reporting records. Activity timestamps use real UTC `Instant.now()`.

### Stage Boundary Contract
1. **Excluded overhead:** Source generation (`SourceProgramGenerator`), file reads/writes, `javax.tools` reference verification, and JSON/CSV export are never included inside compiler stage timings.
2. **Lexer ms:** Time spent inside `Lexer.tokenize(source, diagnostics)`.
3. **Parser / AST ms:** Time spent inside `Parser.parse(ListTokenStream, diagnostics)`.
4. **Semantic ms:** Time spent inside `AstSemanticAdapter.adapt(ast)` + `SemanticAnalyzer.analyze(semanticNode, diagnostics)`.
5. **TAC ms:** Phase 01: `null` (blank in CSV). Phase 02+: time spent inside `IrGenerator.generate(...)` + `IrValidator.validate(...)` only.
6. **Graph ms:** `null` (blank in CSV) until Phase 03 dependency/CFG/call graph generation exists.
7. **Opt ms:**
   - Under `O0`: `null` (optimization pass not invoked).
   - Under `O1`: time spent inside `SemanticAstOptimizer.optimize(...)` (and separately noted codegen peephole time only within codegen/opt boundary — recorded honestly).
8. **Codegen ms:** Time spent inside `X86AssemblyGenerator.generate(...)` (excluding upstream front-end stages).
9. **Compile total ms:** Sum/wall-clock span of compiler front-end + semantic + (TAC when active) + opt + assembly generation (`Compile total`), strictly **excluding** `Assemble ms`, `Link ms`, and `Native run ms`.
10. **Unavailable Rule:** Any stage not supported or blocked on the host OS is recorded as `null` in JSON and blank (`""`) in CSV — **never `0.0`**.

---

## 4. Workbook Alignment (`RKCC_Compiler_Testing_and_Performance_Tracker.xlsx`)

- Permanent test IDs `TC-01` through `TC-40` are preserved in `modules/benchmark/src/main/resources/benchmark/test-catalog.json` (`18` Core, `9` Scale, `13` Extended; `37` positive benchmark-eligible + `3` negative correctness-only: `TC-12`, `TC-13`, `TC-14`).
- CSV export emits exact headers matching the `Runs` sheet (`B5:AB5`) and `Run Statistics` sheet (`PERCENTILE` inclusive `p95`, `MEDIAN`, `MIN`, `MAX`, `AVERAGE`, `StdDev`, `ms/stmt`) so results import cleanly without modifying workbook formulas or dashboard formatting.
- Default run protocol: `5` Warm-up runs followed by `20` Timed runs (`Cold` or `Warm` cache policy recorded explicitly).
