# Native Performance & Scalability Report (Phase 03)

**Tested Branch / Commit:** `krishna/compiler-benchmarking` @ `0494769`
**Environment:** `windows-11-amd64-jdk21.0.10`, `AMD Ryzen 7 7840HS w/ Radeon 780M Graphics` (`16` logical cores), `Cold` cache policy, `5` warm-ups + `20` measured iterations

---

## 1. Selected `javacompiler-x86_64` Measurements (Configs `A` vs `C`)

| Test ID | Description | Config `A` Median (ms) | Config `C` Median (ms) | `A` Asm Bytes | `C` Asm Bytes | `% Reduction (Compile Time)` |
|---|---|---:|---:|---:|---:|---:|
| `TC-01` | Operator precedence arithmetic | `0.5952` | `0.6017` | `1,522` | `1,188` | `-1.1%` |
| `TC-07` | Signed negative div & mod | `0.2330` | `0.3339` | `2,365` | `1,759` | `-43.3%` |
| `TC-11` | IEEE 754 `double` arithmetic | `0.2199` | `0.2809` | `3,143` | `2,994` | `-27.7%` |
| `TC-27` | Modulo step (`101` stmts) | `0.9689` | `1.0381` | `42,002` | `1,184` | `-7.1%` |
| `TC-28` | Modulo step (`1,001` stmts) | `5.2585` | `8.2830` | `414,402` | `1,184` | `-57.5%` |
| `TC-29` | Modulo step (`10,001` stmts) | `60.7410` | `170.4941` | `4,183,402` | `1,184` | `-180.7%` |
| `TC-30` | Modulo step (`50,001` stmts) | `492.3087` | `893.0870` | `21,023,402` | `1,184` | `-81.4%` |
| `TC-40` | `Random(42)` 100 expressions | `1.2995` | `3.8277` | `44,049` | `31,352` | `-194.6%` |

---

## 2. Independent Standalone Expression-Tree Comparison (`nativecode-standalone-tree`, Config `A`)

*(Note: Measures `NativeCompiler.generateAssembly(NativeProgram)` only — excludes Java lexing, parsing, and semantic analysis which `nativecode` does not implement.)*

| Test ID | Description | Codegen Median (ms) | `CV %` | Asm Bytes |
|---|---|---:|---:|---:|
| `TC-01` | Operator precedence tree | `0.0851` | `31.79%` | `1,530` |
| `TC-15` | Sequential increment (`101` stmts) | `0.1448` | `34.51%` | `14,524` |
| `TC-16` | Sequential increment (`1,001` stmts) | `0.9920` | `21.38%` | `136,924` |
| `TC-27` | Modulo step (`101` stmts) | `0.2951` | `91.21%` | `60,953` |
| `TC-28` | Modulo step (`1,001` stmts) | `0.8046` | `30.77%` | `606,158` |

---

## 3. Evidence-Based Bottleneck Observations

1. **NASM Code Size Explosion Under `-O0` vs Constant Folding Under `-O1`:** On `TC-30` (`50,001` modulo steps), `-O0` emits **21.02 MB** of unoptimized NASM while `-O1` (`SemanticAstOptimizer` constant propagation + DCE) shrinks output to **1,184 bytes** (over `99.99%` reduction).
2. **`-O1` Compile-Time Overhead:** Across all `27` supported cases, enabling `-O1` increases compiler latency (average `-63.86%` speedup / compile slowdown in `dashboard-metrics.json`) because optimization adds AST traversal + peephole passes on top of uncached compilation (`Configs B`/`D` acceleration remains blocked).
3. **Native Runtime Unmeasured Locally:** Native executable speedup from `-O1`'s `99.99%` assembly shrinkage (`TC-30`) awaits execution on Linux x86-64 CI (`ubuntu-latest`).
