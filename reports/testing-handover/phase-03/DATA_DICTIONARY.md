# Phase 03 Data Dictionary

- **`runs.csv`:** Raw iteration rows (`5` Warm-up + `20` Timed per available config `A`/`C`; single `Unavailable` row for `B`/`D`). Empty cells denote unavailable stages/metrics (`null`, never `0.0`). Columns `A`–`AA` match workbook `Runs` (`B5:AB5`); trailing columns add `Backend`, `Verification Status`, `Native Build ms`, `Asm Bytes`, `Asm Insns`, `Exit Code`.
- **`run-statistics.csv`:** Per-`(Test ID, Config, Backend)` aggregate statistics (`Valid Timed Runs`, `MEDIAN`, inclusive Excel `PERCENTILE 0.95`, `AVERAGE`, `MIN`, `MAX`, `StdDev`, `ms/stmt`, `Compile CV %`, `Throughput stmts/s`, `Asm Bytes`, `Asm Insns`, native medians).
- **`comparisons.csv`:** `A vs B` (Accel O0), `C vs D` (Accel O1), `A vs C` (`-O0` vs `-O1`), `B vs D` (Opt with Accel). Negative percentages preserve genuine slowdowns honestly.
- **`scalability.csv`:** Sequential workload progression `TC-27` (`101`), `TC-28` (`1,001`), `TC-29` (`10,001`), `TC-30` (`50,001`) statements (`Compile Median ms`, `ms/stmt`, `Relative Scale vs TC-27`, `Asm Bytes`, `Asm Insns`).
- **`test-results.csv`:** All `TC-01`..`TC-40` outcomes separating `Correctness status` (`Pass` / `UNSUPPORTED`), `Execution status` (`ASSEMBLY_GENERATED` / `COMPILE_REJECTED` / `UNSUPPORTED` / `BLOCKED` / `NATIVE_REFERENCE_MATCHED`), and evidence path.
- **`issues.csv` & `dashboard-metrics.json`:** Open/blocked tracker items and workbook KPI summary (`null` for unmeasured native stages).
