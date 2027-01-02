# IR, TAC, Graph, and Optimization Benchmark Integration Guide

## 1. Purpose

`modules/benchmark/` is ready to measure Three-Address Code (TAC), TAC optimization passes (`tacBefore` vs `tacAfter`), dependency graph, control-flow graph (CFG), and call graph implementations without modifying compiler modules or rebuilding benchmark reporting.

Currently, `CapabilityProbe` marks:
- `tacSupported = false`
- `graphSupported = false`

All TAC/Graph JUnit benchmark checks in `SupportedCasesVerificationTest` use `Assumptions.assumeTrue(...)` so they report cleanly as **Blocked / Skipped** until TAC/IR and graph capabilities are available in the compiler.

---

## 2. Two Supported Integration Paths

### Option A: External CLI JSON Telemetry (`SubprocessCliCompilerAdapter` / `--external-cli`)

Pass `--external-cli "<command>"` to `BenchmarkCli`:

```bash
java -cp "modules/benchmark/target/compiler-benchmark-0.1.0-SNAPSHOT.jar;modules/javacompiler/target/javacompiler-0.1.0-SNAPSHOT.jar" rkcc.benchmark.BenchmarkCli \
  --run SUPPORTED --external-cli "java -cp <compiler-jar-or-classes> rkcc.compiler.integration.CompilerCli" \
  --export-dir modules/benchmark/results
```

If an external compiler `--json` output includes any of the following keys, `IrTelemetryContract.fromCompilerJson` ingests them automatically:

```json
{
  "metrics": {
    "lexerMs": 0.42,
    "parserAstMs": 1.15,
    "semanticMs": 0.88,
    "tacMs": 0.94,
    "dependencyGraphMs": 0.31,
    "cfgMs": 0.25,
    "callGraphMs": 0.12,
    "optMs": 0.53,
    "codegenMs": 1.74,
    "astNodeCount": 245
  },
  "tac": {
    "instructionCountBefore": 180,
    "instructionCountAfter": 124,
    "tempCount": 95,
    "formattedText": "..."
  },
  "graphs": {
    "nodeCount": 64,
    "edgeCount": 91
  }
}
```

### Option B: Direct In-Process Java Wiring (`InProcessJavaCompilerAdapter`)

Once TAC/IR and graph builders are merged into `modules/javacompiler`:
1. Call the IR/TAC generator and validator inside `InProcessJavaCompilerAdapter.compileTimed` wrapped with `System.nanoTime()`.
2. Populate `TimingMetrics.tacNanos()` / `graphNanos()` and `StructuralMetrics.tacBeforeCount()`, `tacAfterCount()`, `tempCount()`, `graphNodeCount()`, `graphEdgeCount()`.
3. Flip `CapabilityProbe.probe()` `tacSupported` / `graphSupported` to `true` — all blocked tests and `Runs` / `Run Statistics` / `Comparisons` / `Scalability` workbook CSV columns activate automatically.

---

## 3. Team Attribution Reference

Per repository conventions, contributor ownership for compiler modules (`IR / TAC & Semantic Optimization` and `Compilation Acceleration & Caching`) is documented in [COMPILER_ARCHITECTURE_AUDIT.md](COMPILER_ARCHITECTURE_AUDIT.md).
