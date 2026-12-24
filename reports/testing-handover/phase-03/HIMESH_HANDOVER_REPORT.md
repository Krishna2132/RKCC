# Phase 03 Testing Handover Report — For Himesh

**Workflow Run**: `https://github.com/Krishna2132/RKCC/actions/runs/51464224917` (Job `159409910093`)
**Tested Commit**: `b22fbbf` (`krishna/compiler-benchmarking`)
**Environment**: `linux-amd64-jdk17.0.21.1` (Ubuntu `ubuntu-latest`, NASM 3.01, GNU ld 2.46, GCC 15.2.0, Cold cache)

## 1. Verified Native Execution Results (Linux x86-64 ELF64)
- **Standalone `NativeTestRunner --require-native`**: `34` PASS, `0` FAIL.
- **`JavaCompiler` Linux Surefire**: `197` tests across `41` suites — `0` failures, `0` errors, `0` skipped.
- **`Benchmark` Linux Surefire**: `15` tests across `6` suites — `0` failures, `0` errors, `3` skipped.

## 2. Exact Excel Updates Required (`TC-01` Smoke Benchmark)
Update **only `TC-01`** for **Config A (`-O0`)** and **Config C (`-O1`)** with the following Linux `linux-amd64-jdk17.0.21.1` measurements (5 timed runs, Cold):
- **`TC-01` Config A (`-O0`)**:
  - `Compile Median (ms)`: `0.7686`
  - `Native Build Median (ms)`: `7.3132`
  - `Native Run Median (ms)`: `1.2247`
  - `Asm Bytes` / `Asm Insns`: `1522` / `64`
  - `Verification Status`: `NATIVE_REFERENCE_MATCHED`
  - `Outcome`: `Pass`
- **`TC-01` Config C (`-O1`)**:
  - `Compile Median (ms)`: `0.7302`
  - `Native Build Median (ms)`: `6.6956`
  - `Native Run Median (ms)`: `1.1256`
  - `Asm Bytes` / `Asm Insns`: `1188` / `46`
  - `Verification Status`: `NATIVE_REFERENCE_MATCHED`
  - `Outcome`: `Pass`
- **`A vs C` Comparison (`TC-01`)**:
  - `Compile Speedup Ratio`: `1.0526` (`4.9933%` reduction), `Status`: `Measured`.

## 3. Clear Separation of Statuses
- **Verified native execution**: `NativeTestRunner` (34/34), `JavaCompiler` Surefire (197/197), and `TC-01` smoke benchmark (Config A & C).
- **Existing Windows baseline**: Remains unchanged for `TC-01`..`TC-40` Windows measurements.
- **Pending full native benchmark (`TC-02`..`TC-40`)**: Not yet executed natively on Linux; do **not** mark `TC-02`..`TC-40` as natively measured.
- **Pending TAC and graph metrics**: Blocked awaiting IR and graph capability integration.
- **Pending acceleration configurations (Config B & D)**: `Pending / Unavailable config`.

## 4. CI Maintenance Items (Recorded Separately)
- Deprecated Node.js 20 actions (`actions/checkout@v4`, `actions/setup-java@v4`, `actions/upload-artifact@v4`) and `setup-java@v4` warnings were observed in run `51464224917` and have been migrated in `.github/workflows/native-verification-ci.yml`.
