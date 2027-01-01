# Phase 03 Reproduction Guide

Run all commands from `C:\Users\krish\Documents\RKCC\RKCC-Benchmark`.

## 1. Maven Module Verification
```bash
# Build/install nativecode module (online once if maven-jar-plugin:3.4.2 isn't cached)
mvn -B -f modules/nativecode/pom.xml clean install -DskipTests

# Run standalone NativeTestRunner (add --require-native on Linux/WSL)
javac --release 17 -d out $(find modules/nativecode/src/main modules/nativecode/src/test -name "*.java")
java -cp out compiler.nativecode.NativeTestRunner

# Verify javacompiler (add -Drkcc.native.required=true on Linux)
mvn -o -B -f modules/javacompiler/pom.xml clean verify

# Verify benchmark suite + native integration checks
mvn -o -B -f modules/benchmark/pom.xml clean verify
```

## 2. Full Catalog & Handover Benchmark Export
```bash
java -cp "modules/benchmark/target/compiler-benchmark-0.1.0-SNAPSHOT.jar;modules/javacompiler/target/javacompiler-0.1.0-SNAPSHOT.jar;%USERPROFILE%\.m2\repository\rkcc\native\native-toolchain\0.1.0-SNAPSHOT\native-toolchain-0.1.0-SNAPSHOT.jar" \
  rkcc.benchmark.BenchmarkCli --audit --run SUPPORTED --warmups 5 --runs 20 --attempt-native \
  --export-handover reports/testing-handover/phase-03 --repo .
```

## 3. Standalone Expression-Tree Comparison (`nativecode-standalone-tree`)
```bash
java -cp "modules/benchmark/target/compiler-benchmark-0.1.0-SNAPSHOT.jar;modules/javacompiler/target/javacompiler-0.1.0-SNAPSHOT.jar;%USERPROFILE%\.m2\repository\rkcc\native\native-toolchain\0.1.0-SNAPSHOT\native-toolchain-0.1.0-SNAPSHOT.jar" \
  rkcc.benchmark.BenchmarkCli --audit \
  --run TC-01,TC-02,TC-03,TC-04,TC-05,TC-06,TC-07,TC-08,TC-10,TC-12,TC-15,TC-16,TC-23,TC-24,TC-26,TC-27,TC-28 \
  --standalone-native-tree --warmups 5 --runs 20 --attempt-native \
  --export-dir reports/testing-handover/phase-03/evidence/standalone-tree --repo .
```
