# Maven Central Rate Limiting Incident (Run 51464224917)

## Incident Summary

- **Workflow**: `.github/workflows/native-verification-ci.yml` (`RKCC Strict Linux Native & Benchmark Verification`)
- **Run / Job**: Run `51464224917` / Job `159036986974`
- **Failed Step**: `Build and install nativecode module`
- **Confirmed Root Cause**: Maven Central returned `HTTP 429 Too Many Requests` while resolving `maven-clean-plugin:3.2.0`, causing the build to fail before Java compilation or native execution testing.

## Corrective Measures

1. **Maven Dependency Caching**:
   - Configured `actions/setup-java@v5` with `cache: 'maven'` and explicit `cache-dependency-path` entries for `modules/nativecode/pom.xml`, `modules/javacompiler/pom.xml`, and `modules/benchmark/pom.xml`.
2. **Bounded Retries for Transient Dependency Failures**:
   - Added `.github/scripts/mvn-retry.sh` and wrapped the workflow's Maven invocations (`nativecode`, `javacompiler`, `benchmark`).
   - Retries up to 4 total attempts with increasing delays (`15s`, `30s`, `60s`) only when the build log matches transient dependency/network errors (such as `429`, `Too Many Requests`, `Could not transfer artifact`, `502`/`503`/`504`, or connection/DNS timeouts).
   - Genuine compilation errors, test assertion failures, and native execution failures are not retried or suppressed.
3. **Supported GitHub Actions Versions (Node.js 24)**:
   - Migrated `actions/checkout@v4` to `actions/checkout@v6`, `actions/setup-java@v4` to `actions/setup-java@v5`, and `actions/upload-artifact@v4` to `actions/upload-artifact@v6`.
4. **Failure Artifact Collection**:
   - Updated `Upload test and native benchmark reports` (`if: always()`) to include `modules/nativecode/target/surefire-reports/**` and `reports/ci-logs/**` alongside existing `javacompiler`, `benchmark`, and `reports/linux-ci-smoke/**` outputs.

## Verification Status

- Local Maven verification on `krishna/compiler-benchmarking`:
  - `mvn -B -f modules/nativecode/pom.xml test` — **BUILD SUCCESS**
  - `mvn -B -f modules/javacompiler/pom.xml test-compile` — **BUILD SUCCESS**
  - `mvn -B -f modules/benchmark/pom.xml test-compile` — **BUILD SUCCESS**
- Strict Linux native execution (`NativeTestRunner --require-native`, `javacompiler` native execution, and `TC-01` smoke benchmark) remains to be verified on GitHub Actions `ubuntu-latest`.
