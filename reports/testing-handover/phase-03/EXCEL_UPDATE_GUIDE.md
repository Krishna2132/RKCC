# Excel / Google Sheet Update Guide (`RKCC_Compiler_Testing_and_Performance_Tracker.xlsx`)

**Spreadsheet Link:** `https://docs.google.com/spreadsheets/d/1rUDyEbwltEHDpQyAUNbraizBNF7juG9Dp3H56pbAJV8/edit?gid=861286879`
*(Do NOT overwrite workbook formulas or rename permanent `TC-01`–`TC-40` IDs.)*

---

## Sheet-by-Sheet Mapping Rules

1. **`Environment`:**
   - Source: [ENVIRONMENT.md](ENVIRONMENT.md) / `benchmark-report.json -> environment`
   - Set `Environment ID = windows-11-amd64-jdk21.0.10`, `OS = Windows 11 10.0 (amd64)`, `CPU = AMD Ryzen 7 7840HS w/ Radeon 780M Graphics (16 cores)`, `Java = 21.0.10`, `Maven = 3.9.11`, `NASM/WSL = Missing/Empty (MinGW PE incompatible with ELF64)`, `Commit = 0494769`, `Branch = krishna/compiler-benchmarking`, `Cache = Cold`.

2. **`Test Cases` (`B6:P45`):**
   - Preserve existing historical baseline definitions and formulas.
   - Update verification status/evidence columns for `TC-01`–`TC-17`, `TC-23`–`TC-31`, `TC-40` from `test-results.csv` (`Correctness status = Pass`, `Execution status = ASSEMBLY_GENERATED` or `COMPILE_REJECTED`; note native ELF64 execution awaits Linux CI).
   - Keep `TC-18`–`TC-22`, `TC-32`–`TC-39` as `UNSUPPORTED` (`Deferred` awaiting control flow, classes, methods, arrays, `boolean`, `String`).

3. **`Runs` (`B5:AB5`):**
   - Import values directly from `runs.csv` columns `A`–`AA` (`Test ID` through `Outcome`), preserving the 5 `Warm-up` + 20 `Timed` structure per config (`A`, `C`) and `Unavailable` rows (`B`, `D`).
   - Keep empty/blank cells (`""`) for `TAC ms`, `Graph ms`, `Assemble ms`, `Link ms`, `Native run ms`, `TAC before`, `TAC after`, `Graph nodes`, `Graph edges`, `Binary bytes` (NEVER enter `0.0`).
   - Extra Phase 03 metadata (`Backend`, `Verification Status`, `Native Build ms`, `Asm Bytes`, `Asm Insns`, `Exit Code`) sits in trailing columns `AB`–`AG`.

4. **`Run Statistics`:**
   - Formula cells (`MEDIAN`, `PERCENTILE(..., 0.95)`, `MIN`, `MAX`, `AVERAGE`, `ms/stmt`) automatically recalculate once `Runs` is populated.
   - Cross-check computed sheet values against `run-statistics.csv` (which also reports `Compile CV %`, `Throughput stmts/s`, `Asm Bytes`, `Asm Insns`).

5. **`Comparisons`:**
   - Preserve formulas for `A vs B`, `C vs D`, `A vs C`, `B vs D`.
   - Verify `A vs C` matches `comparisons.csv` (showing real `-O1` compile-time overhead `-63.86%` average across 27 cases; `A vs B`, `C vs D`, `B vs D` remain pending acceleration).

6. **`Scalability`:**
   - Cross-check `TC-27` (`101`), `TC-28` (`1,001`), `TC-29` (`10,001`), `TC-30` (`50,001`) rows against `scalability.csv` (`A` `0.9689 -> 5.2585 -> 60.7410 -> 492.3087 ms`; `C` `1.0381 -> 8.2830 -> 170.4941 -> 893.0870 ms`).

7. **`Issues`:**
   - Append rows from `issues.csv` (`ISS-001` TAC/Graph blocked, `ISS-002` Acceleration blocked, `ISS-003` Windows ELF64 native toolchain blocked) plus native review defects `DEF-NAT-01`..`DEF-NAT-06` from `docs/benchmark/NATIVE_ISSUE_REGISTER.md`.

8. **`Targets` & `Summary`:**
   - Do not edit formulas. Only `-O1` vs `-O0` (`A vs C`) has active baseline numbers; `TAC`, `Graph`, `Acceleration`, and `Native Runtime` targets remain pending integration/Linux CI.
