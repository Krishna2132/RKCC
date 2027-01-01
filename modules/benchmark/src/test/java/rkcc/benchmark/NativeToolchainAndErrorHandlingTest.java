package rkcc.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compiler.nativecode.NativeCompiler;
import compiler.nativecode.NativeType;
import compiler.nativecode.build.NativeBuilder;
import compiler.nativecode.tree.Assignment;
import compiler.nativecode.tree.BlockStatement;
import compiler.nativecode.tree.BooleanValue;
import compiler.nativecode.tree.BreakStatement;
import compiler.nativecode.tree.ContinueStatement;
import compiler.nativecode.tree.IfStatement;
import compiler.nativecode.tree.IntegerValue;
import compiler.nativecode.tree.NativeProgram;
import compiler.nativecode.tree.PrintStatement;
import compiler.nativecode.tree.VariableDeclaration;
import compiler.nativecode.tree.VariableReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.NativeExecutionException;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.NativeToolchainDetector;
import rkcc.compiler.integration.CompilerPipeline;
import rkcc.compiler.integration.CompilationRequest;

class NativeToolchainAndErrorHandlingTest {

    @Test
    void detectsToolchainStatusHonestlyWithoutConfusingMinGwWithElf64() {
        var avail = new NativeToolchainDetector().detect();
        JavaCompilerNativeExecutionProvider jcProvider = new JavaCompilerNativeExecutionProvider(avail);
        StandaloneNativeBuilderProvider nbProvider = new StandaloneNativeBuilderProvider();

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win") && !avail.available()) {
            assertFalse(jcProvider.isToolchainAvailable());
            assertFalse(nbProvider.isToolchainAvailable());
            NativeExecutionProvider.NativeExecutionReport rep =
                    jcProvider.execute("tc01", "bits 64\nglobal _start\n_start:\n", "20", false);
            assertEquals(VerificationStatus.BLOCKED, rep.verificationStatus());
            assertNull(rep.assembleNanos());
            assertNull(rep.linkNanos());
            assertNull(rep.nativeRunNanos());
            assertNull(rep.binaryBytes());
        } else {
            assertTrue(jcProvider.isToolchainAvailable());
        }
    }

    @Test
    void validatesNativeBuilderErrorAndCollisionGuardsWhenToolchainPresentOrRejectsCleanly(@TempDir Path tempDir) throws Exception {
        Path spacedUnicodeDir = tempDir.resolve("dir with spaces_\u03b1");
        Files.createDirectories(spacedUnicodeDir);
        Path validAsm = spacedUnicodeDir.resolve("sample prog.asm");
        Files.writeString(validAsm, "bits 64\nglobal _start\nsection .text\n_start:\n  mov rax, 60\n  xor rdi, rdi\n  syscall\n", StandardCharsets.UTF_8);

        Path missingFile = spacedUnicodeDir.resolve("does-not-exist.asm");
        Path dirAsOutput = spacedUnicodeDir.resolve("outDir");
        Files.createDirectories(dirAsOutput);

        NativeToolchainDetector detector = new NativeToolchainDetector();
        if (!detector.detect().available()) {
            assertThrows(NativeExecutionException.class,
                    () -> new NativeExecutionService().execute(new AssemblyExecutionRequest("sample", Files.readString(validAsm))));
            assertThrows(IllegalStateException.class,
                    () -> new NativeBuilder().build(missingFile, spacedUnicodeDir.resolve("out"), false));
            return;
        }

        NativeBuilder builder = new NativeBuilder();
        assertThrows(IllegalArgumentException.class, () -> builder.build(missingFile, spacedUnicodeDir.resolve("out"), false));
        assertThrows(IllegalArgumentException.class, () -> builder.build(validAsm, validAsm, false));
        assertThrows(IllegalArgumentException.class, () -> builder.build(validAsm, dirAsOutput, false));
        assertThrows(IllegalArgumentException.class, () -> builder.build(validAsm, spacedUnicodeDir.resolve("collide.asm"), false));
    }

    @Test
    void verifiesStandaloneNativeTreeSemanticsAndInvalidConstructRejection() {
        NativeCompiler nc = new NativeCompiler();

        String tc01Asm = nc.generateAssembly(StandaloneNativeTreeCompilerAdapter.buildTreeFor("TC-01"));
        assertTrue(tc01Asm.contains("bits 64"));
        assertTrue(tc01Asm.contains("global main"));
        assertTrue(tc01Asm.contains("imul "));
        assertTrue(tc01Asm.contains("idiv "));
        assertTrue(tc01Asm.contains("section .note.GNU-stack"));

        String tc08Asm = nc.generateAssembly(StandaloneNativeTreeCompilerAdapter.buildTreeFor("TC-08"));
        assertTrue(tc08Asm.contains("movsxd rax, eax"));

        String tc12Asm = nc.generateAssembly(StandaloneNativeTreeCompilerAdapter.buildTreeFor("TC-12"));
        assertTrue(tc12Asm.contains("division_by_zero"));

        assertThrows(IllegalArgumentException.class, () -> nc.generateAssembly(new NativeProgram(List.of(new BreakStatement()))));
        assertThrows(IllegalArgumentException.class, () -> nc.generateAssembly(new NativeProgram(List.of(new ContinueStatement()))));
        assertThrows(IllegalArgumentException.class, () -> nc.generateAssembly(new NativeProgram(List.of(
                new PrintStatement(new BooleanValue(true))))));
        assertThrows(IllegalArgumentException.class, () -> nc.generateAssembly(new NativeProgram(List.of(
                new VariableDeclaration("x", NativeType.INT, null),
                new IfStatement(new BooleanValue(true), new Assignment("x", new IntegerValue(1, NativeType.INT))),
                new PrintStatement(new VariableReference("x", NativeType.INT))))));
        assertThrows(IllegalArgumentException.class, () -> nc.generateAssembly(new NativeProgram(List.of(
                new VariableDeclaration("a", NativeType.INT, null),
                new BlockStatement(List.of(new VariableDeclaration("a", NativeType.INT, null)))))));
        assertNotNull(StandaloneNativeTreeCompilerAdapter.buildTreeFor("TC-26"));
    }

    @Test
    void verifiesLiveElf64ExecutionAgainstJvmReferenceWhenLinuxToolchainAvailable() {
        JavaCompilerNativeExecutionProvider provider = new JavaCompilerNativeExecutionProvider();
        Assumptions.assumeTrue(provider.isToolchainAvailable(),
                "BLOCKED: Linux ELF64 toolchain (nasm/ld/gcc or WSL Linux distro) unavailable on host.");

        String source = "int result = 12 + 3 * 4 - 8 / 2;";
        var compileRes = new CompilerPipeline().compile(CompilationRequest.of("TC-01.java", source));
        assertTrue(compileRes.success());

        var report = provider.execute("TC-01", compileRes.assembly().orElseThrow(), "result=20", false);
        assertEquals(VerificationStatus.NATIVE_REFERENCE_MATCHED, report.verificationStatus());
        assertEquals(0, report.exitCode());
        assertTrue(report.stdout().contains("result=20"));
    }
}
