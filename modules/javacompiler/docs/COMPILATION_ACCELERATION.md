# Compilation acceleration: audit, profiling, caching

Scope: `modules/javacompiler`. Everything below was **measured** (Linux x86-64, OpenJDK 21 compiling for Java 17, NASM 2.16,
GNU ld 2.42); raw output is in `benchmark-output.txt`. Run `CompilationAccelerationBenchmarkTest` to get the same tables on
your machine, especially on **Windows/WSL, which I could not measure**.

## 1. What is actually slow

| # | Where | Measured cost | Verdict |
|---|---|---|---|
| 1 | `NativeExecutionService.execute` runs `nasm`, `ld`/`gcc` and the program as three sequential child processes | **29 to 95 ms per run** (median 40 ms, 11 examples) | **Dominant cost: about 130 to 900x the warm in-process compile of the same example** |
| 2 | `NativeToolchainDetector.detect()` spawns 3 to 4 processes; called by `NativeExecutionService()`, `CompilerCli` and ~10 test classes, every time | **median 9.4 ms per call** on Linux; each probe is a `wsl -e ...` launch on Windows (not measured) | Large, trivially cacheable |
| 3 | First `CompilerPipeline.compile` in a fresh JVM (class loading + JIT) | **85 to 150 ms** | Hide it with `warmUp()` on a background thread |
| 4 | Repeating an identical compile (`CompilerPipeline.compile`) | **12 to 298 us warm** (median of 300 runs); a hit costs **1.4 to 3.7 us** | Cacheable (median **55x** faster), but the absolute saving is small |
| 5 | In-process micro costs (sampling profile, taken in an earlier session): `AssemblyEmitter.emit/toString` ~25% of in-process time, `AbstractTypeParser.validateTypeName` regex ~6.5%, `TokenType.fromKeyword` ~2% | tens of microseconds in total | Not worth much; see section 5 |

Warm in-process stage costs from the profiling harness (earlier session, average of 300 iterations, microseconds): lexing 3 to 35,
parsing 10 to 120, AST formatting 24 to 53, semantic 40 to 120, code generation 60 to 420. The benchmark's whole-compile medians
are 12 to 298 us. **The lexer is not a bottleneck.**

Smaller findings (fixed or noted): `NativeExecutionService` timed processes with wall-clock `Instant` (not monotonic; now
`System.nanoTime`); `requiresLibcLinking` split the whole assembly into one `String` per line (now a scan with no allocation);
`CompilerPipeline` formats the AST eagerly even when nobody displays it (21 to 50 us, now reported separately as "AST formatting",
behaviour unchanged); `NativeToolchainDetector.probeVersion` waits for exit before reading output, which cannot drain more than a
pipe buffer of output (irrelevant for `--version`, left as is).

## 2. Stage-level profiling (`rkcc.compiler.metrics`)

`CompilationResult.metrics()` returns an immutable `CompilationMetrics` (nanoseconds, `System.nanoTime`, `-1` = not run/measured):
`lexNanos, parseNanos, astFormatNanos, semanticNanos, codegenNanos, totalNanos, cacheStatus (NOT_USED|MISS|HIT), cacheLookupNanos,
originalTotalNanos`, plus `nativeAssembleNanos/nativeLinkNanos/nativeRunNanos` filled by `metrics.withNative(assemblyExecutionResult)`.

```java
CompilationResult r = pipeline.compile("Main.java", source);
CompilationMetrics m = r.metrics();
m.stageNanos();                 // LinkedHashMap "Lexing" -> ns, only for stages that ran, in pipeline order (table / bar chart)
m.toTable();  m.toJson();       // ready-made text / stable single-line JSON
m = m.withNative(nativeService.execute(request));   // adds native assemble / link / run
```

* A failed stage is still timed; later stages stay `-1` (e.g. a syntax error leaves semantic and codegen at `-1`).
* On a cache **HIT** no stage ran: stage fields are `-1`, `totalNanos` is the lookup time, `originalTotalNanos` is what the compile
  cost originally ("saved about X").
* `CompilationResult.equals/hashCode` **ignore** metrics. The old 11-argument constructor still exists (metrics = `none()`).
* `CompilerStageJsonExporter` and the CLI output are **unchanged** (`CliJsonStabilityTest` still passes). Embed `metrics.toJson()` yourself.

## 3. Caches (`rkcc.compiler.cache`)

| Class | What it does |
|---|---|
| `CacheKey` | SHA-256 of schema version + source name + target + `generateAssembly` + source code, each field length-prefixed |
| `CompilationCache` | Thread-safe in-memory LRU of `CompilationResult` (default 256). **Single flight**: concurrent identical compiles run once. Failed compilations (diagnostics) are cached too; unexpected exceptions are not |
| `CachedToolchainDetector` | Remembers `ToolchainAvailability`: available for 10 min, unavailable for only 30 s (so installing nasm is noticed), `invalidate()` for a "re-check" button |
| `NativeBuildCache` | Optional **disk** cache of linked executables keyed by assembly + toolchain identity. A hit skips `nasm` and `ld/gcc` |

```java
CompilationCache cache = new CompilationCache();                  // share one per application
CompilerPipeline pipeline = new CompilerPipeline(cache);          // CompilerPipeline() still means "no cache"
new Thread(pipeline::warmUp).start();                             // at startup, off the UI thread

NativeExecutionService native1 = new NativeExecutionService()     // now uses the cached toolchain automatically
        .withBuildCache(NativeBuildCache.inDefaultLocation());    // opt-in: ~/.rkcc/cache/native
CachedToolchainDetector.shared().invalidate();                    // after the user installs a tool
```

**Why the disk cache stores executables and not `CompilationResult`s:** a result holds tokens, AST and semantic objects (not
serialisable) and recomputes in 12 to 298 us, which is *faster than reading a file*. Assemble and link cost 8 to 35 ms, so that is
what is worth persisting. Measured with the real toolchain: **546.6 ms to 70.8 ms (87% less)** over 11 examples, with
identical exit code, stdout and stderr; the program itself still runs every time.

Contracts: cached results are shared instances (never mutate them; AST/semantic nodes are records, so nothing in the repo does).
Results of two *independent* compiles are not `equals()` because `TypedAst` has no `equals` (true before this work too);
`CompilationAssertions` in the tests compares everything observable instead.

## 4. Code changes to existing files (4 files; patch in `rkcc-compilation-acceleration.patch`)

| File | Change |
|---|---|
| `integration/CompilationResult` | new last component `metrics`, compatibility constructor, `withMetrics`, `equals/hashCode` without metrics |
| `integration/CompilerPipeline` | per-stage `nanoTime` timers (`try/finally`, so failures are timed), optional `CompilationCache` (new constructors), `warmUp()` |
| `codegen/NativeExecutionService` | default constructor uses `CachedToolchainDetector.shared()`; opt-in `NativeBuildCache`; monotonic durations; allocation-free `requiresLibcLinking` |
| `core/AbstractTypeParser` | `validateTypeName` uses a hand-written scanner (11.6x faster per call, 0 mismatches vs the regex on 400,028 inputs); the regex stays as the specification |

Heads-up for owners: `NativeExecutionService` is Ayush's area and `AbstractTypeParser` is shared type-system core. Changes are
small and covered by equivalence tests, but please review. `cache` and `codegen` now reference each other (same module, no cycle at
module level).

## 5. Evaluated and deliberately NOT changed

| Idea | Result |
|---|---|
| Pre-size `AssemblyEmitter.toString()` | benchmarked: **no gain** (-1%, once slower) |
| Single-buffer `AssemblyEmitter` | 13 to 31% faster emitter = about 5 to 25 us per compile, against 10 to 40 ms of native work; not worth touching Ayush's class |
| Run the `nasm`/`ld`/`gcc` probes in parallel | **no gain on Linux** (median 10.7 to 11.3 ms vs 7.5 to 10.6 ms); caching removes the cost anyway; untested on WSL |
| `Lexer` micro-optimisations | lexing is 3 to 40 us per compile; nothing to win |
| Disk cache of `CompilationResult` | slower than recomputing (section 3) |

## 6. Results

* Existing suite (unmodified tests, alternating runs, same machine): **17.7 to 18.1 s before, 16.8 to 17.2 s after (about 5% faster)**,
  184 passed in both. That suite is dominated by real `nasm`/`ld` processes.
* New: 64 tests (cache, key, TTL, metrics, pipeline integration, native build cache with fake and real tools, two equivalence tests,
  benchmark). Full module: **248 passed, 0 failed, 0 aborted**.
* Mutation check: 8 deliberately injected bugs (cache key ignoring the source, broken LRU, wrong TTL, broken type-name scan, broken libc
  scan, native key ignoring the assembler version, missing codegen timer, hits reported as misses) were each caught by 1 to 11 tests.

## 7. Not verified / next steps

* **Windows/WSL not measured.** `NativeBuildCache` runs the cached binary through the same path conversion as a fresh build; whether the
  executable bit survives on a `/mnt/c` cache directory is untested. The build cache is off by default for that reason.
* Biggest remaining win on WSL: run `nasm` and `ld` in **one** `wsl -e sh -c` call instead of two launches (needs measuring on Windows).
* `CompilerCli` has no `--timings` flag yet; Studio can call `metrics().toTable()/toJson()` directly.
* No cache invalidation is needed for source edits (the key is a content hash). Bump `CacheKey.SCHEMA` if codegen output ever changes
  for the same input and disk-persisted keys should be discarded.
