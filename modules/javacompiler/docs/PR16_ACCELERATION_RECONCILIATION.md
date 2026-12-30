# PR #16 Compilation Acceleration Reconciliation (`krishna/resolve-pr-16`)

## 1. Ancestry and Merge Scope

- **Upstream baseline:** `fc3bc3140ffb63a9ce3403133caa550b22fd5908` (`upstream/main`, includes PR #15 TAC/CFG/DependencyGraph/optimization pipeline)
- **PR #16 head:** `179c326854ab32268538beddbd6dab7225a60634` (`AnkitBind21:perf/javacompiler-acceleration`, based on pre-PR #15 commit `6b4e12c41206cc6720071d96e2487da446abc62e`)
- **Reconciliation approach:** Normal `git merge` preserving PR #16's commit authorship and history, reconciling `CompilerPipeline` and `CompilationResult` alongside PR #15 rather than discarding either contributor's changes.
- **Unmodified owner-reviewed classes:** Kept PR #16 edits to `NativeExecutionService.java` and `AbstractTypeParser.java` intact for Ayush's separate review.

## 2. Reconciled Architecture and Corrected Defects

1. **`CompilationResult` backward-compatible dual metrics (`metrics()` vs `accelerationMetrics()`):**
   - Preserved all 17 PR #15 components including `Optional<CompilerMetrics> metrics()` (TAC/graph structural counts and `CompilerMetrics` timings) plus existing 11-argument and 17-argument constructors.
   - Exposed PR #16's per-request stage and cache metrics via `Optional<rkcc.compiler.metrics.CompilationMetrics> accelerationMetrics()` and `withAccelerationMetrics(...)`.
   - Updated `CompilationResult.equals`/`hashCode` to cover all non-metrics result fields (including TAC and graph artifacts) while excluding `metrics` and `accelerationMetrics` so cache hits compare equal to their originating misses.
2. **Four-way `CacheKey` isolation fix (`rkcc-compile-v2`):**
   - **Reproduced defect:** Original `CacheKey.of(CompilationRequest)` omitted `optimizationLevel` and `useTacBackend`, causing `DEFAULT_O0`, `DEFAULT_O1`, `TAC_O0`, and `TAC_O1` to collide on identical keys (`DEFAULT_O1 must not reuse DEFAULT_O0 ==> expected: <MISS> but was: <HIT>`).
   - **Fix:** Bumped `CacheKey.SCHEMA` to `"rkcc-compile-v2"` and added length-prefixed `request.optimizationLevel().name()` and `request.useTacBackend()` to the SHA-256 digest.
3. **Mid-flight `CompilationCache.clear()` repopulation fix:**
   - Added a monotonically incremented `generation` counter checked under `lock` before storing computed results so `clear()` during an in-flight compile never repopulates the cache with a stale result.
4. **PR #15 stage timings in `CompilationMetrics`:**
   - Extended `CompilationMetrics` with `tacGenNanos`, `cfgGenNanos`, `depGraphNanos`, `callGraphNanos`, `tacOptNanos`, and `semanticOptNanos` (preserving the 12-argument constructor for compatibility).
   - `CompilerPipeline` measures each stage cleanly without overlap: `semanticOptNanos` and `tacOptNanos` remain `NOT_MEASURED` (`-1L`) when optimization is disabled (`-O0`), and `semanticOptNanos` stays `NOT_MEASURED` on the TAC backend.
   - Cache hits return empty `stageNanos()`, `totalNanos == cacheLookupNanos`, and preserved `originalTotalNanos`.

## 3. Pipeline Execution Boundaries

| Stage / Operation | Cold Miss (`CacheStatus.MISS`) | Warm Hit (`CacheStatus.HIT`) |
|---|---|---|
| Cache key hash + lookup | Timed (`cacheLookupNanos`) | Timed (`cacheLookupNanos == totalNanos`) |
| Lexing / Parsing / AST formatting / Semantic | Executed & timed | Skipped (`NOT_MEASURED`) |
| TAC gen / CFG / DepGraph / CallGraph | Executed & timed | Skipped (`NOT_MEASURED`) |
| Stage 6 TAC optimization (`-O1`) | Executed when `-O1` & timed | Skipped (`NOT_MEASURED`) |
| Stage 7 Semantic AST opt (`Default -O1`) | Executed when `Default -O1` & timed | Skipped (`NOT_MEASURED`) |
| Stage 7 Assembly generation | Executed & timed | Skipped (`NOT_MEASURED`) |
| Native assemble/link/run | External via `NativeExecutionService` / `withNative(...)` | Native binary executes unless `NativeBuildCache` hits |

## 4. Verification Commands

```bash
# Linux strict native correctness gate (required before production Studio integration)
mvn -B -f modules/javacompiler/pom.xml clean verify -Drkcc.native.required=true

# Windows baseline verify
mvn -B -f modules/javacompiler/pom.xml clean verify
```
