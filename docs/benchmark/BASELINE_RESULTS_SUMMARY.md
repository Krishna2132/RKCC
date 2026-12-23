# RKCC Compiler Benchmarking — Baseline Results & Integration Readiness

**Branch:** `krishna/compiler-benchmarking`
**Upstream Base Commit:** `b603e068ecd7f07d24deda29a7c023d814ee6feb` (`b603e06`)
**Host Environment (`EnvironmentDetector`):** `windows-11-amd64-jdk21.0.10`, CPU `AMD Ryzen 7 7840HS w/ Radeon 780M Graphics` (`16` logical cores), Cache Policy `Cold`

---

## 1. Test & Verification Gate Results

| Module / Check | Command | Executed | Passed | Failed | Errors | Skipped / Blocked | Notes |
|---|---|---|---|---|---|---|---|
| `modules/javacompiler` | `mvn -o -f modules/javacompiler/pom.xml clean verify` | `197` | `185` | `0` | `0` | `12` | Native ELF64 tests skipped cleanly (Windows lacks `nasm`/WSL Linux distro). Reverted all duplicate IR commits cleanly. |
| `modules/benchmark` | `mvn -o -f modules/benchmark/pom.xml clean verify` | `10` | `7` | `0` | `0` | `3` | `3` TAC/Graph-dependent tests in `SupportedCasesVerificationTest` blocked honestly via `Assumptions.assumeTrue(...)` pending Janesh's implementation. |

---

## 2. Empirical Supported Suite (`BenchmarkCli --audit --run SUPPORTED --warmups 5 --runs 20`)

- **Total Cases Run:** `27` supported workbook test cases (`TC-01`..`TC-17`, `TC-23`..`TC-31`, `TC-40`).
- **Remaining Deferred Cases:** `13` Extended cases (`TC-18`..`TC-22`, `TC-32`..`TC-39`) requiring unimplemented control flow, arrays, loops, classes, methods, `boolean`, and `String`.
- **Total Run Records Generated:** `1404` (`27` cases x `2` available configs `[A, C]` x `25` runs `[5 Warm-up + 20 Timed]` + `27` x `2` `[B, D]` marked `Unavailable`).

### Selected Scalability (`TC-27` to `TC-30`) Summary (`modules/benchmark/results/scalability.csv`)

| Test ID | Config | Statements | Compile Median (ms) | Compile ms/stmt | Relative Scale vs TC-27 |
|---|---|---:|---:|---:|---:|
| `TC-27` | `A` (`-O0`) | `101` | `0.9149` | `0.0091` | `1.0000` |
| `TC-27` | `C` (`-O1`) | `101` | `1.3007` | `0.0129` | `1.0000` |
| `TC-28` | `A` (`-O0`) | `1001` | `7.1903` | `0.0072` | `7.8591` |
| `TC-28` | `C` (`-O1`) | `1001` | `10.7174` | `0.0107` | `8.2400` |
| `TC-29` | `A` (`-O0`) | `10001` | `55.1738` | `0.0055` | `60.3058` |
| `TC-29` | `C` (`-O1`) | `10001` | `172.9713` | `0.0173` | `132.9883` |
| `TC-30` | `A` (`-O0`) | `50001` | `556.2049` | `0.0111` | `607.9406` |
| `TC-30` | `C` (`-O1`) | `50001` | `924.3975` | `0.0185` | `710.7196` |

- **Empirical Observation (`A vs C`):** `-O1` (`SemanticAstOptimizer` + `PeepholeOptimizer`) currently increases front/middle-end compile time across sequential programs (`-20.9%` on `TC-01` and `-66.2%` on `TC-30`), establishing a real, uninflated baseline for Ankit's caching/acceleration work and Janesh's TAC/optimization passes.
- **Blocked Columns Left Blank (`null`):** `TAC ms`, `TAC before`, `TAC after`, `Graph ms`, `Graph nodes`, `Graph edges`, `Assemble ms`, `Link ms`, `Native run ms`, `Binary bytes`, and Configs `B` / `D`.

---

## 3. Reproducing Full CSV & JSON Exports

```bash
java -cp "modules/benchmark/target/compiler-benchmark-0.1.0-SNAPSHOT.jar;modules/javacompiler/target/javacompiler-0.1.0-SNAPSHOT.jar" \
  rkcc.benchmark.BenchmarkCli --audit --run SUPPORTED --warmups 5 --runs 20 --export-dir modules/benchmark/results
```
