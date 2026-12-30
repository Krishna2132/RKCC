package rkcc.studio.compiler.provider;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.studio.compiler.acceleration.AccelerationConfiguration;
import rkcc.studio.compiler.artifacts.ArtifactType;
import rkcc.studio.compiler.capabilities.CompilationStage;
import rkcc.studio.compiler.capabilities.CompilerCapabilities;
import rkcc.studio.compiler.capabilities.TargetPlatform;
import rkcc.studio.compiler.configuration.CompilerConfiguration;
import rkcc.studio.compiler.diagnostics.DiagnosticSeverity;
import rkcc.studio.compiler.execution.CompilationRequest;
import rkcc.studio.compiler.execution.CompilationResult;
import rkcc.studio.compiler.execution.CompilerProcessManager;
import rkcc.studio.compiler.execution.ExecutionRequest;
import rkcc.studio.compiler.execution.ExecutionResult;
import rkcc.studio.compiler.optimization.OptimizationConfiguration;
import rkcc.studio.compiler.toolchain.ToolStatus;
import rkcc.studio.compiler.toolchain.ToolchainDetector;
import rkcc.studio.compiler.toolchain.ToolchainReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RkccLinuxNativeBuildTest {

    private static final boolean IS_WINDOWS =
        System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    @Test
    void selectsAppropriateLinuxLinkerCommandForStartAndMainEntries(@TempDir Path tempDir) {
        Path obj = tempDir.resolve("Prog.o");
        Path exe = tempDir.resolve("Prog");
        Path ld = Path.of("/usr/bin/ld");
        Path gcc = Path.of("/usr/bin/gcc");

        String startAsm = "section .text\nglobal _start\n_start:\n    mov rax, 60\n    syscall\n";
        assertEquals(
            List.of(ld.toString(), "-o", exe.toString(), obj.toString()),
            RkccJavaCompilerProvider.buildLinuxLinkCommand(startAsm, obj, exe, ld, gcc)
        );

        assertEquals(
            List.of(gcc.toString(), "-nostdlib", "-no-pie", "-o", exe.toString(), obj.toString()),
            RkccJavaCompilerProvider.buildLinuxLinkCommand(startAsm, obj, exe, null, gcc)
        );

        String mainAsm = "section .text\nglobal main\nmain:\n    xor eax, eax\n    ret\n";
        assertEquals(
            List.of(gcc.toString(), "-no-pie", "-o", exe.toString(), obj.toString(), "-lm"),
            RkccJavaCompilerProvider.buildLinuxLinkCommand(mainAsm, obj, exe, ld, gcc)
        );
    }

    @Test
    void detectsNativeCapabilitiesOnlyWhenAssemblerAndLinkerPresentOnLinux(@TempDir Path tempDir) {
        RkccJavaCompilerProvider linuxProvider = new RkccJavaCompilerProvider("Linux");
        CompilerConfiguration cfg = CompilerConfiguration.defaults();

        ToolchainReport fullTools = reportFor(
            "Linux",
            tool("rkcc-java", tempDir.resolve("rkcc"), true),
            tool("nasm", tempDir.resolve("nasm"), true),
            tool("ld", tempDir.resolve("ld"), true),
            tool("gcc", null, false),
            tool("wsl", null, false)
        );
        CompilerCapabilities fullCaps = linuxProvider.detectCapabilities(tempDir, cfg, fullTools);
        assertTrue(fullCaps.available());
        assertTrue(fullCaps.objectGeneration());
        assertTrue(fullCaps.nativeExecutableGeneration());
        assertTrue(fullCaps.programExecution());

        ToolchainReport gccOnlyLinker = reportFor(
            "Linux",
            tool("rkcc-java", tempDir.resolve("rkcc"), true),
            tool("nasm", tempDir.resolve("nasm"), true),
            tool("ld", null, false),
            tool("gcc", tempDir.resolve("gcc"), true),
            tool("wsl", null, false)
        );
        assertTrue(linuxProvider.detectCapabilities(tempDir, cfg, gccOnlyLinker).programExecution());

        ToolchainReport missingNasm = reportFor(
            "Linux",
            tool("rkcc-java", tempDir.resolve("rkcc"), true),
            tool("nasm", null, false),
            tool("ld", tempDir.resolve("ld"), true),
            tool("gcc", null, false),
            tool("wsl", null, false)
        );
        CompilerCapabilities asmOnlyCaps = linuxProvider.detectCapabilities(tempDir, cfg, missingNasm);
        assertTrue(asmOnlyCaps.available());
        assertTrue(asmOnlyCaps.assemblyGeneration());
        assertFalse(asmOnlyCaps.programExecution());
    }

    @Test
    void assemblesLinksTracksTimingsAndCleansStaleExecutableOnFailure(@TempDir Path tempDir) throws Exception {
        Path workspace = tempDir.resolve("ws");
        Path buildDir = workspace.resolve(".rkcc-build");
        Files.createDirectories(workspace);

        Path source = workspace.resolve("NumericCalc.java");
        Files.writeString(source, "int a = 10;");

        Path modeFile = tempDir.resolve("mode.txt");
        Files.writeString(modeFile, "OK");

        Path fakeCompiler = createStubCompiler(tempDir.resolve("tools"), modeFile);
        Path fakeNasm = createStubAssembler(tempDir.resolve("tools"), modeFile);
        Path fakeLd = createStubLinker(tempDir.resolve("tools"), modeFile);

        ToolchainReport toolchain = reportFor(
            "Linux",
            tool("rkcc-java", fakeCompiler, true),
            tool("nasm", fakeNasm, true),
            tool("ld", fakeLd, true),
            tool("gcc", null, false),
            tool("wsl", null, false)
        );
        CompilerConfiguration cfg = configWithCompiler(fakeCompiler, fakeNasm, fakeLd);

        // 1. Verify Windows host preserves existing assembly-only behavior even with Linux tools in report
        RkccJavaCompilerProvider winProvider = new RkccJavaCompilerProvider("Windows 11");
        CompilerCapabilities winCaps = winProvider.detectCapabilities(workspace, cfg, toolchain);
        CompilationResult winRes = winProvider.compile(
            new CompilationRequest("b-win", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, winCaps, new CompilerProcessManager()
        );
        assertTrue(winRes.success());
        assertTrue(winRes.findRunnableArtifact().isEmpty(), "Windows provider must not run Linux native link directly");

        // 2. Verify Linux build runs NASM + linker, produces OBJECT and runnable NATIVE_EXECUTABLE
        RkccJavaCompilerProvider linuxProvider = new RkccJavaCompilerProvider("Linux");
        CompilerCapabilities linuxCaps = linuxProvider.detectCapabilities(workspace, cfg, toolchain);
        CompilationResult okRes = linuxProvider.compile(
            new CompilationRequest("b-ok", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, linuxCaps, new CompilerProcessManager()
        );
        assertTrue(okRes.success(), okRes.summaryMessage());
        assertTrue(okRes.artifacts().stream().anyMatch(a -> a.type() == ArtifactType.ASSEMBLY));
        assertTrue(okRes.artifacts().stream().anyMatch(a -> a.type() == ArtifactType.OBJECT));
        var runnableOpt = okRes.findRunnableArtifact();
        assertTrue(runnableOpt.isPresent(), "Expected runnable ELF64 artifact");
        assertEquals(ArtifactType.NATIVE_EXECUTABLE, runnableOpt.get().type());
        Path exePath = runnableOpt.get().path();
        assertTrue(Files.isRegularFile(exePath));
        assertTrue(okRes.metrics().compilerStageTimingsMs().containsKey(CompilationStage.ASSEMBLER));
        assertTrue(okRes.metrics().compilerStageTimingsMs().containsKey(CompilationStage.LINKER));

        // 3. Verify ASSEMBLER failure reports CompilationStage.ASSEMBLER diagnostic and removes stale .o & binary
        Files.writeString(modeFile, "NASM_FAIL");
        CompilationResult nasmFailRes = linuxProvider.compile(
            new CompilationRequest("b-nasm-fail", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, linuxCaps, new CompilerProcessManager()
        );
        assertFalse(nasmFailRes.success());
        assertEquals(CompilationStage.ASSEMBLER, nasmFailRes.failedStage());
        assertTrue(nasmFailRes.findRunnableArtifact().isEmpty());
        assertFalse(Files.exists(exePath), "Stale native executable must be deleted on assembler failure");
        assertFalse(Files.exists(buildDir.resolve("NumericCalc.o")), "Stale object file must be deleted on assembler failure");
        assertTrue(nasmFailRes.diagnostics().stream()
            .anyMatch(d -> d.stage() == CompilationStage.ASSEMBLER && d.line() == 12));

        // 4. Rebuild cleanly, then verify LINKER failure deletes stale executable and reports LINKER stage
        Files.writeString(modeFile, "OK");
        CompilationResult rebuilt = linuxProvider.compile(
            new CompilationRequest("b-rebuilt", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, linuxCaps, new CompilerProcessManager()
        );
        assertTrue(rebuilt.success());
        assertTrue(Files.exists(exePath));

        Files.writeString(modeFile, "LD_FAIL");
        CompilationResult linkFailRes = linuxProvider.compile(
            new CompilationRequest("b-ld-fail", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, linuxCaps, new CompilerProcessManager()
        );
        assertFalse(linkFailRes.success());
        assertEquals(CompilationStage.LINKER, linkFailRes.failedStage());
        assertTrue(linkFailRes.findRunnableArtifact().isEmpty());
        assertFalse(Files.exists(exePath), "Stale native executable must be deleted on linker failure");
        assertTrue(linkFailRes.diagnostics().stream()
            .anyMatch(d -> d.stage() == CompilationStage.LINKER && d.message().contains("undefined reference")));

        // 5. Missing nasm toolchain degrades gracefully with TOOLCHAIN warning and no runnable binary
        ToolchainReport noNasmTools = reportFor(
            "Linux",
            tool("rkcc-java", fakeCompiler, true),
            tool("nasm", null, false),
            tool("ld", fakeLd, true),
            tool("gcc", null, false),
            tool("wsl", null, false)
        );
        Files.writeString(modeFile, "OK");
        CompilationResult noNasmRes = linuxProvider.compile(
            new CompilationRequest("b-nonasm", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            noNasmTools, linuxProvider.detectCapabilities(workspace, cfg, noNasmTools), new CompilerProcessManager()
        );
        assertTrue(noNasmRes.success(), "Assembly generation should still succeed without nasm");
        assertTrue(noNasmRes.findRunnableArtifact().isEmpty());
        assertTrue(noNasmRes.diagnostics().stream()
            .anyMatch(d -> d.severity() == DiagnosticSeverity.WARNING
                && d.stage() == CompilationStage.TOOLCHAIN
                && d.message().contains("nasm")));

        // 6. Rebuild cleanly, then fail at CompilerCli stage -> stale native binary must still be deleted
        Files.writeString(modeFile, "OK");
        assertTrue(linuxProvider.compile(
            new CompilationRequest("b-ok-again", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, linuxCaps, new CompilerProcessManager()
        ).findRunnableArtifact().isPresent());
        assertTrue(Files.exists(exePath));

        Files.writeString(modeFile, "COMPILER_FAIL");
        CompilationResult compFailRes = linuxProvider.compile(
            new CompilationRequest("b-comp-fail", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            toolchain, linuxCaps, new CompilerProcessManager()
        );
        assertFalse(compFailRes.success());
        assertTrue(compFailRes.findRunnableArtifact().isEmpty());
        assertFalse(Files.exists(exePath), "Stale executable must be deleted when Java compiler fails");
        assertFalse(Files.exists(buildDir.resolve("NumericCalc.o")));

        // 7. Missing linker (neither ld nor gcc) warns with TOOLCHAIN diagnostic
        ToolchainReport noLinkerTools = reportFor(
            "Linux",
            tool("rkcc-java", fakeCompiler, true),
            tool("nasm", fakeNasm, true),
            tool("ld", null, false),
            tool("gcc", null, false),
            tool("wsl", null, false)
        );
        Files.writeString(modeFile, "OK");
        CompilationResult noLinkerRes = linuxProvider.compile(
            new CompilationRequest("b-nolinker", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            noLinkerTools, linuxProvider.detectCapabilities(workspace, cfg, noLinkerTools), new CompilerProcessManager()
        );
        assertTrue(noLinkerRes.success());
        assertTrue(noLinkerRes.findRunnableArtifact().isEmpty());
        assertTrue(noLinkerRes.diagnostics().stream()
            .anyMatch(d -> d.severity() == DiagnosticSeverity.WARNING
                && d.stage() == CompilationStage.TOOLCHAIN
                && d.message().contains("linker")));

        // 8. Execute rejects missing/non-runnable artifact cleanly without throwing
        ExecutionResult rejectedExec = linuxProvider.execute(
            new ExecutionRequest("b-nolinker", RkccJavaCompilerProvider.ID, TargetPlatform.LINUX_X86_64,
                workspace, source, noLinkerRes.findAssemblyArtifact().orElseThrow(), List.of(), ""),
            cfg, noLinkerTools, new CompilerProcessManager()
        );
        assertFalse(rejectedExec.success());
        assertEquals(-1, rejectedExec.exitCode());
    }

    @Test
    void executesRealElf64BinaryEndToEndOnLinuxWhenNasmAndLdAvailable(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeFalse(IS_WINDOWS, "Real ELF64 execution runs on Linux hosts");

        CompilerConfiguration defaults = CompilerConfiguration.defaults();
        ToolchainReport hostTools = new ToolchainDetector().detectAll(tempDir, defaults);
        Assumptions.assumeTrue(hostTools.isAvailable("nasm"), "nasm must be installed on Linux");
        Assumptions.assumeTrue(hostTools.isAvailable("ld") || hostTools.isAvailable("gcc"),
            "ld or gcc must be installed on Linux");

        Path toolsDir = tempDir.resolve("tools");
        Path workspace = tempDir.resolve("ws");
        Files.createDirectories(toolsDir);
        Files.createDirectories(workspace);

        Path asmCompiler = toolsDir.resolve("real-asm-compiler.sh");
        writeExecutableScript(asmCompiler, """
            #!/bin/sh
            OUT=""
            while [ "$#" -gt 0 ]; do
              if [ "$1" = "--output" ]; then
                OUT="$2"
                shift 2
              else
                shift
              fi
            done
            cat <<'EOF' > "$OUT"
            section .data
                msg db "RKCC_ELF64_OK", 10
                msglen equ $ - msg
            section .text
                global _start
            _start:
                mov rax, 1
                mov rdi, 1
                mov rsi, msg
                mov rdx, msglen
                syscall
                mov rax, 60
                mov rdi, 7
                syscall
            EOF
            exit 0
            """);

        ToolchainReport report = new ToolchainReport(
            Instant.now(),
            System.getProperty("os.name", "Linux"),
            System.getProperty("os.arch", "amd64"),
            List.of(
                tool("java", hostTools.find("java").map(ToolStatus::executableOrLocation).orElse(null), true),
                tool("javac", hostTools.find("javac").map(ToolStatus::executableOrLocation).orElse(null), true),
                tool("rkcc-java", asmCompiler, true),
                hostTools.find("nasm").orElseThrow(),
                hostTools.find("ld").orElseThrow(),
                hostTools.find("gcc").orElse(tool("gcc", null, false)),
                tool("wsl", null, false)
            )
        );
        CompilerConfiguration cfg = configWithCompiler(
            asmCompiler,
            hostTools.find("nasm").orElseThrow().executableOrLocation(),
            hostTools.find("ld").orElseThrow().executableOrLocation()
        );

        RkccJavaCompilerProvider provider = new RkccJavaCompilerProvider();
        CompilerCapabilities caps = provider.detectCapabilities(workspace, cfg, report);
        assertTrue(caps.programExecution());

        Path source = workspace.resolve("ExitSeven.java");
        Files.writeString(source, "int x = 7;");
        Path buildDir = workspace.resolve(".rkcc-build");

        CompilationResult compiled = provider.compile(
            new CompilationRequest("real-elf", RkccJavaCompilerProvider.ID, source, workspace, buildDir,
                TargetPlatform.LINUX_X86_64, cfg, AccelerationConfiguration.disabled(),
                OptimizationConfiguration.disabled(), true, false),
            report, caps, new CompilerProcessManager()
        );
        assertTrue(compiled.success(), compiled.summaryMessage());
        var runnable = compiled.findRunnableArtifact().orElseThrow();
        byte[] elfHeader = Files.readAllBytes(runnable.path());
        assertTrue(elfHeader.length > 4 && elfHeader[0] == 0x7f && elfHeader[1] == 'E'
            && elfHeader[2] == 'L' && elfHeader[3] == 'F', "Produced artifact must have ELF magic header");

        ExecutionResult exec = provider.execute(
            new ExecutionRequest("real-elf", RkccJavaCompilerProvider.ID, TargetPlatform.LINUX_X86_64,
                workspace, source, runnable, List.of(), ""),
            cfg, report, new CompilerProcessManager()
        );
        assertFalse(exec.success(), "Non-zero exit code 7 should report success=false cleanly");
        assertEquals(7, exec.exitCode());
        assertEquals("RKCC_ELF64_OK", exec.standardOutput().trim());
    }

    private static ToolchainReport reportFor(String osName, ToolStatus... statuses) {
        return new ToolchainReport(Instant.now(), osName, "amd64", List.of(statuses));
    }

    private static ToolStatus tool(String id, Path exe, boolean available) {
        return new ToolStatus(id, id, exe, available ? "1.0" : "", available, "linux-x86_64", "", "");
    }

    private static CompilerConfiguration configWithCompiler(Path compilerExe, Path nasmExe, Path ldExe) {
        return new CompilerConfiguration(
            RkccJavaCompilerProvider.ID,
            TargetPlatform.LINUX_X86_64,
            ".rkcc-build",
            List.of(),
            List.of(),
            "",
            "rkcc.compiler.integration.CompilerCli",
            compilerExe != null ? compilerExe.toString() : "",
            "",
            "",
            "",
            nasmExe != null ? nasmExe.toString() : "",
            "",
            ldExe != null ? ldExe.toString() : "",
            AccelerationConfiguration.disabled(),
            OptimizationConfiguration.disabled()
        );
    }

    private static Path createStubCompiler(Path dir, Path modeFile) throws IOException {
        Files.createDirectories(dir);
        if (IS_WINDOWS) {
            Path p = dir.resolve("stub-rkcc.cmd");
            Files.writeString(p, String.format("""
                @echo off
                set /p MODE=<"%s"
                if "%%MODE%%"=="COMPILER_FAIL" (
                  1>&2 echo Syntax error near line 1
                  exit /b 1
                )
                set "OUT="
                :loop
                if "%%~1"=="" goto done
                if "%%~1"=="--output" (
                  set "OUT=%%~2"
                  shift
                )
                shift
                goto loop
                :done
                > "%%OUT%%" echo section .text
                >> "%%OUT%%" echo global _start
                >> "%%OUT%%" echo _start:
                >> "%%OUT%%" echo     ret
                exit /b 0
                """, modeFile));
            return p;
        }
        Path p = dir.resolve("stub-rkcc.sh");
        writeExecutableScript(p, String.format("""
            #!/bin/sh
            MODE=$(cat "%s")
            if [ "$MODE" = "COMPILER_FAIL" ]; then
              echo "Syntax error near line 1" >&2
              exit 1
            fi
            OUT=""
            while [ "$#" -gt 0 ]; do
              if [ "$1" = "--output" ]; then
                OUT="$2"
                shift 2
              else
                shift
              fi
            done
            printf 'section .text\\nglobal _start\\n_start:\\n    ret\\n' > "$OUT"
            exit 0
            """, modeFile));
        return p;
    }

    private static Path createStubAssembler(Path dir, Path modeFile) throws IOException {
        Files.createDirectories(dir);
        if (IS_WINDOWS) {
            Path p = dir.resolve("stub-nasm.cmd");
            Files.writeString(p, String.format("""
                @echo off
                set /p MODE=<"%s"
                if "%%MODE%%"=="NASM_FAIL" (
                  1>&2 echo NumericCalc.asm:12: error: invalid operand
                  exit /b 1
                )
                set "OUT="
                :loop
                if "%%~1"=="" goto done
                if "%%~1"=="-o" (
                  set "OUT=%%~2"
                  shift
                )
                shift
                goto loop
                :done
                > "%%OUT%%" echo ELFOBJ
                exit /b 0
                """, modeFile));
            return p;
        }
        Path p = dir.resolve("stub-nasm.sh");
        writeExecutableScript(p, String.format("""
            #!/bin/sh
            MODE=$(cat "%s")
            if [ "$MODE" = "NASM_FAIL" ]; then
              echo "NumericCalc.asm:12: error: invalid operand" >&2
              exit 1
            fi
            OUT=""
            while [ "$#" -gt 0 ]; do
              if [ "$1" = "-o" ]; then
                OUT="$2"
                shift 2
              else
                shift
              fi
            done
            printf 'ELFOBJ' > "$OUT"
            exit 0
            """, modeFile));
        return p;
    }

    private static Path createStubLinker(Path dir, Path modeFile) throws IOException {
        Files.createDirectories(dir);
        if (IS_WINDOWS) {
            Path p = dir.resolve("stub-ld.cmd");
            Files.writeString(p, String.format("""
                @echo off
                set /p MODE=<"%s"
                if "%%MODE%%"=="LD_FAIL" (
                  1>&2 echo ld: undefined reference to `_start'
                  exit /b 1
                )
                set "OUT="
                :loop
                if "%%~1"=="" goto done
                if "%%~1"=="-o" (
                  set "OUT=%%~2"
                  shift
                )
                shift
                goto loop
                :done
                > "%%OUT%%" echo ELFBIN
                exit /b 0
                """, modeFile));
            return p;
        }
        Path p = dir.resolve("stub-ld.sh");
        writeExecutableScript(p, String.format("""
            #!/bin/sh
            MODE=$(cat "%s")
            if [ "$MODE" = "LD_FAIL" ]; then
              echo "ld: undefined reference to _start" >&2
              exit 1
            fi
            OUT=""
            while [ "$#" -gt 0 ]; do
              if [ "$1" = "-o" ]; then
                OUT="$2"
                shift 2
              else
                shift
              fi
            done
            printf '#!/bin/sh\\necho STUB_OK\\nexit 0\\n' > "$OUT"
            chmod +x "$OUT"
            exit 0
            """, modeFile));
        return p;
    }

    private static void writeExecutableScript(Path path, String content) throws IOException {
        Files.writeString(path, content);
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE
            );
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException ignored) {
            path.toFile().setExecutable(true, true);
        }
    }
}
