# RKCC Studio — In-Process Compiler, Acceleration, and Metrics Integration

## 1. Architecture Overview

RKCC Studio (`modules/studio`) now integrates the reconciled RKCC Java compiler (`rkcc.compiler:javacompiler:0.1.0-SNAPSHOT`, combining PR #15's typed TAC, CFG, dependency graph, and `-O1` optimizations with PR #16's `CompilationCache` and nanosecond `CompilationMetrics`) while preserving external CLI execution fallback and Linux ELF64 assembly/linking.

```text
MainShell / DocumentModel (revision + SHA-256 snapshot)
  -> CompilerService (sequence + active-context stale rejection)
     -> RkccJavaCompilerProvider
        ├── [Default] InProcessRkccCompilerBridge
        │     ├── CompilationCache (LRU, 256 entries, single-flight, generation guard)
        │     ├── CompilerPipeline (NONE/-O0 or STANDARD/-O1; Default AST or Typed TAC)
        │     ├── Structured exports: Tokens, Typed AST, TAC, Opt TAC, CFG, DepGraph, CallGraph
        │     ├── Nanosecond CompilationMetrics (stageNanos, toTable, toJson, HIT vs MISS)
        │     └── [Linux opt-in only] NativeBuildCache (~/.rkcc/cache/native)
        └── [Fallback] External CompilerCli ProcessBuilder (when executable/dir/flag configured)
     -> [Linux Host] nasm -f elf64 + ld/gcc -> ELF64 executable (with stale cleanup on failure)
```

## 2. Maven & CI Dependency Resolution

- `modules/studio/pom.xml` depends explicitly on `rkcc.compiler:javacompiler:0.1.0-SNAPSHOT`.
- `.github/workflows/studio-linux-ci.yml` builds and installs `modules/javacompiler` (`mvn -B -DskipTests -f modules/javacompiler/pom.xml install`) prior to running Studio tests under `xvfb-run` with `-Dprism.order=sw`.
- `ToolchainDetector` detects the in-process `CompilerPipeline` automatically when no explicit external path is configured, allowing external user workspaces to compile without hardcoding developer paths.

## 3. Dual Path Policy (In-Process vs External CLI Fallback)

`InProcessRkccCompilerBridge.shouldUseExternalCli(CompilerConfiguration)` delegates to the legacy `ProcessBuilder` CLI path whenever any custom `rkccExecutablePath`, `rkccCompilerLocation`, or `rkccCapabilitiesFlag` is configured:

- **In-Process Mode (Default):** Uses session-scoped `CompilationCache`, background `warmUpAsync()`, `stageNanos()`, `toTable()`, `toJson()`, `Default`/`TAC` backend selection, and `-O0`/`-O1` levels.
- **External CLI Mode:** Preserves existing external compiler and stub test workflows (`CompilerExecutionAndBenchmarkTest`, `RkccLinuxNativeBuildTest`) and does not falsely advertise in-process cache controls.

## 4. Document Revision & Concurrency Safeguards

- `DocumentModel` maintains a monotonic `revision` (`AtomicLong`) that advances on text edits, disk reloads, and path rebasing (while saving unchanged text leaves revision intact).
- `CompilationRequest` carries `documentId`, `documentRevision`, `sourceSnapshot`, and SHA-256 `sourceSnapshotHash`.
- `CompilerService` pairs monotonic `compileSequence` checks on the worker thread with `Platform.runLater` active-context checks in `MainShell`, marking superseded or switched-tab results stale (`stale = true`, clearing runnable artifacts and blocking outdated execution).

## 5. Structured Metrics & Cache-Aware Benchmarking

- `CompilerStageMetricsSnapshot` captures `CacheStatus` (`NOT_USED`, `MISS`, `HIT`), ordered `stageNanos()`, `cacheLookupNanos()`, historical `originalTotalNanos()`, live `CacheStats`, PR #15 IR/graph structural counts, `toTable()`, and `toJson()`.
- On a **Cache HIT**, `DeveloperDockCompilerTabs` clears active stage bars and explicitly reports that compiler pipeline stages did not re-execute, displaying only the lookup duration and historical fresh-compile duration.
- **Native Build Cache Safety:** `NativeBuildCache` integration remains disabled by default on all platforms and cannot be activated on Windows or WSL.

## 6. Independent Windows Benchmark Measurements

Measured on Windows 11 x86-64 (JDK 21.0.10, `KineticAccel.java`, 50 warm-up / 150 measured iterations for in-process paths; 10 runs for CLI spawn):

| Execution Path | Median | Mean | StdDev | Notes |
|---|---|---|---|---|
| External CLI `ProcessBuilder` (`CompilerCli`) | 452.36 ms | 452.38 ms | 17.99 ms | Full subprocess JVM startup + CLI `--json` |
| Full Studio Request — Uncached (`Default -O0`) | 2.14 ms | 2.30 ms | 0.67 ms | Includes `.asm` disk write & artifact history |
| Full Studio Request — Cache HIT (`Default -O0`) | 1.67 ms | 1.79 ms | 0.50 ms | 1.28x faster than uncached Studio request; **270.9x** faster than CLI |
| Full Studio Request — Uncached (`TAC -O1`) | 2.41 ms | 2.65 ms | 1.35 ms | Includes TAC/CFG/DepGraph + `-O1` passes |
| Full Studio Request — Cache HIT (`TAC -O1`) | 1.70 ms | 1.77 ms | 0.44 ms | 1.42x faster than uncached Studio request |
| Pure Backend `CompilerPipeline` — Uncached (`TAC -O1`) | 0.2757 ms | 0.3215 ms | 0.1039 ms | Pure in-memory compiler stages |
| Pure Backend `CompilerPipeline` — Cache HIT (`TAC -O1`) | 0.0124 ms | 0.0145 ms | 0.0050 ms | **22.2x** faster (`95.5%` reduction) |
