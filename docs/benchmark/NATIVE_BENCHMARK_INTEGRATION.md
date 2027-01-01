# Native Benchmark Integration Architecture (Phase 03)

## 1. Provider-Independent Contracts in `modules/benchmark/`

Rather than modifying `modules/javacompiler/` or duplicating toolchain binaries inside `modules/benchmark/`, Phase 03 introduces a clean provider-independent integration layer:

1. **`VerificationStatus`**: Explicitly separates `REFERENCE_ONLY_VALIDATED`, `ASSEMBLY_GENERATED`, `OBJECT_GENERATED`, `EXECUTABLE_GENERATED`, `NATIVE_EXECUTED`, `NATIVE_REFERENCE_MATCHED`, `COMPILE_REJECTED`, `UNSUPPORTED`, and `BLOCKED`.
2. **`NativeExecutionProvider`**:
   - `JavaCompilerNativeExecutionProvider` wraps `rkcc.compiler.codegen.NativeToolchainDetector` + `NativeExecutionService`, reading exact NASM (`assembleResult`), linker (`linkResult`), and binary runtime (`runResult`) durations on Linux/WSL cleanly without altering `NativeExecutionService`.
   - `StandaloneNativeBuilderProvider` wraps `compiler.nativecode.build.NativeToolchain` + `NativeBuilder`, recording total native build wall-clock (`nativeBuildTotalNanos`) while leaving internal sub-stage fields `null` because `NativeBuilder.build` bundles NASM, link, and run inside one call.
3. **`StandaloneNativeTreeCompilerAdapter`**: Evaluates `modules/nativecode`'s `NativeCompiler`/`NativeAssemblyGenerator` strictly under `backendId = "nativecode-standalone-tree"` (`Config A` only) for mapped programmatic trees without claiming Java source parsing.
4. **Extended `TimingMetrics` & `StructuralMetrics`**: Preserve full backward compatibility with Phase 01 CSV/JSON columns while appending `Backend`, `Verification Status`, `Native Build ms`, `Asm Bytes`, `Asm Insns`, `Exit Code`, `Compile CV %`, and `Throughput stmts/s`.
5. **Strict Null/Blank Discipline**: Missing `TAC ms`, `Graph ms`, and Windows-blocked `Assemble ms` / `Link ms` / `Native run ms` / `Binary bytes` serialize as `null` in JSON and blank cells in CSV.
