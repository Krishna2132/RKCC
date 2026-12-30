package rkcc.compiler.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rkcc.compiler.codegen.AssemblyExecutionRequest;
import rkcc.compiler.codegen.AssemblyExecutionResult;
import rkcc.compiler.codegen.NativeExecutionService;
import rkcc.compiler.codegen.ProcessExecutionResult;
import rkcc.compiler.codegen.ToolchainAvailability;
import rkcc.compiler.integration.CompilationResult;
import rkcc.compiler.integration.CompilerPipeline;

class NativeBuildCacheTest {

    @TempDir
    Path tmp;

    private Path executable(String name, String content) throws IOException {
        Path p = Files.writeString(tmp.resolve(name), content);
        assertTrue(p.toFile().setExecutable(true, false));
        return p;
    }

    private static CacheKey key(String s) {
        return CacheKey.ofParts("test", s);
    }

    private static void age(Path cacheDir, CacheKey key, long secondsAgo) throws IOException {
        Files.setLastModifiedTime(cacheDir.resolve(key.hex() + ".bin"),
                FileTime.fromMillis(System.currentTimeMillis() - secondsAgo * 1000));
    }

    // ------------------------------------------------------------------ the disk cache itself

    @Test
    void storedExecutablesCanBeLookedUpAndStillRun() throws IOException {
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        assertTrue(cache.lookup(key("a")).isEmpty());
        cache.store(key("a"), executable("prog", "#!/bin/sh\necho cached\n"));
        Optional<Path> hit = cache.lookup(key("a"));
        assertTrue(hit.isPresent());
        assertEquals("#!/bin/sh\necho cached\n", Files.readString(hit.get()));
        assertTrue(Files.isExecutable(hit.get()));
        assertEquals(1, cache.size());
    }

    @Test
    void theLeastRecentlyUsedEntryIsPruned() throws IOException {
        Path dir = tmp.resolve("cache");
        NativeBuildCache cache = new NativeBuildCache(dir, 2);
        cache.store(key("a"), executable("a", "A"));
        age(dir, key("a"), 30);
        cache.store(key("b"), executable("b", "B"));
        age(dir, key("b"), 20);
        assertTrue(cache.lookup(key("a")).isPresent(), "using 'a' makes it the most recently used");
        cache.store(key("c"), executable("c", "C"));
        assertEquals(2, cache.size());
        assertTrue(cache.lookup(key("a")).isPresent());
        assertTrue(cache.lookup(key("c")).isPresent());
        assertTrue(cache.lookup(key("b")).isEmpty(), "'b' was the least recently used");
    }

    @Test
    void clearRemovesEverything() throws IOException {
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        cache.store(key("a"), executable("a", "A"));
        cache.store(key("b"), executable("b", "B"));
        cache.clear();
        assertEquals(0, cache.size());
    }

    @Test
    void problemsAreNeverFatal() throws IOException {
        Path blocker = Files.writeString(tmp.resolve("plain-file"), "x");
        NativeBuildCache unusable = new NativeBuildCache(blocker.resolve("cannot-be-a-directory"));
        unusable.store(key("a"), executable("a", "A"));                       // must not throw
        assertTrue(unusable.lookup(key("a")).isEmpty());
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        cache.store(key("missing"), tmp.resolve("does-not-exist"));          // must not throw
        assertTrue(cache.lookup(key("missing")).isEmpty());
    }

    @Test
    void concurrentStoresOfTheSameKeyNeverExposeAPartialFile() throws Exception {
        Path dir = tmp.resolve("cache");
        NativeBuildCache cache = new NativeBuildCache(dir);
        String content = "0123456789".repeat(50_000);
        Path source = executable("big", content);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < 20; i++) {
                        cache.store(key("same"), source);
                        Optional<Path> hit = cache.lookup(key("same"));
                        if (hit.isPresent()) assertEquals(content.length(), Files.size(hit.get()));
                    }
                    return null;                                  // a Callable, so the IOException above is allowed
                }));
            }
            for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(content, Files.readString(cache.lookup(key("same")).orElseThrow()));
        try (var files = Files.list(dir)) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")), "no temp files left behind");
        }
    }

    // ------------------------------------------------------------------ integration with NativeExecutionService (fake tools)

    /** Pretends to be nasm / ld / the program: records every command and creates the files the real tools would. */
    private static final class FakeTools implements NativeExecutionService.ProcessRunner {
        final List<List<String>> commands = Collections.synchronizedList(new ArrayList<>());

        @Override
        public ProcessExecutionResult run(List<String> command, Path workingDirectory, Duration timeout) throws IOException {
            commands.add(List.copyOf(command));
            String tool = Path.of(command.get(0)).getFileName().toString();
            if (tool.equals("nasm") || tool.equals("ld") || tool.equals("gcc")) {
                Path out = Path.of(command.get(command.indexOf("-o") + 1));
                Files.writeString(out, tool + " output");
                out.toFile().setExecutable(true, false);
                return new ProcessExecutionResult(0, "", "", Duration.ofMillis(1), false, command);
            }
            return new ProcessExecutionResult(0, "ran " + command.get(0), "", Duration.ofMillis(1), false, command);
        }
    }

    private static ToolchainAvailability fakeToolchain(String nasmVersion) {
        return new ToolchainAvailability(true, "Linux", ToolchainAvailability.ToolchainMode.DIRECT_LINUX,
                Optional.of(nasmVersion), Optional.of("GNU ld 2.42"), "ready", List.of(), List.of(), Optional.of("gcc 13"));
    }

    private static final String ASM = "section .text\nglobal _start\n_start:\n  mov rax, 60\n  xor rdi, rdi\n  syscall\n";

    @Test
    void anIdenticalProgramSkipsAssembleAndLinkTheSecondTime() {
        FakeTools tools = new FakeTools();
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        NativeExecutionService service = new NativeExecutionService(fakeToolchain("NASM 2.16"), tools, cache);

        AssemblyExecutionResult first = service.execute(new AssemblyExecutionRequest("prog", ASM));
        assertEquals(3, tools.commands.size(), "nasm, ld, run");
        assertTrue(first.assembleResult().isPresent() && first.linkResult().isPresent());
        assertEquals(1, cache.size());

        AssemblyExecutionResult second = service.execute(new AssemblyExecutionRequest("prog", ASM));
        assertEquals(4, tools.commands.size(), "only the run was added");
        assertTrue(tools.commands.get(3).get(0).startsWith(tmp.resolve("cache").toString()), "ran the cached executable");
        assertTrue(second.assembled() && second.linked() && second.executed());
        assertTrue(second.assembleResult().isEmpty() && second.linkResult().isEmpty(), "assemble and link were skipped");
        assertTrue(second.runResult().isPresent());
    }

    @Test
    void differentAssemblyOrADifferentToolchainIsAMiss() {
        FakeTools tools = new FakeTools();
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        new NativeExecutionService(fakeToolchain("NASM 2.16"), tools, cache).execute(new AssemblyExecutionRequest("p", ASM));
        assertEquals(3, tools.commands.size());
        new NativeExecutionService(fakeToolchain("NASM 2.16"), tools, cache).execute(new AssemblyExecutionRequest("p", ASM + "; changed\n"));
        assertEquals(6, tools.commands.size(), "different assembly");
        new NativeExecutionService(fakeToolchain("NASM 3.00"), tools, cache).execute(new AssemblyExecutionRequest("p", ASM));
        assertEquals(9, tools.commands.size(), "same assembly but another assembler version must not reuse the binary");
        assertEquals(3, cache.size());
    }

    @Test
    void withoutACacheNothingChanges() {
        FakeTools tools = new FakeTools();
        NativeExecutionService service = new NativeExecutionService(fakeToolchain("NASM 2.16"), tools);
        service.execute(new AssemblyExecutionRequest("prog", ASM));
        service.execute(new AssemblyExecutionRequest("prog", ASM));
        assertEquals(6, tools.commands.size(), "every run assembles, links and runs");
    }

    @Test
    void windowsLineEndingsDoNotCreateASeparateCacheEntry() {
        FakeTools tools = new FakeTools();
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        NativeExecutionService service = new NativeExecutionService(fakeToolchain("NASM 2.16"), tools, cache);
        service.execute(new AssemblyExecutionRequest("p", ASM));
        service.execute(new AssemblyExecutionRequest("p", ASM.replace("\n", "\r\n")));
        assertEquals(4, tools.commands.size(), "the service normalises CRLF to LF before hashing");
    }

    // ------------------------------------------------------------------ with the real toolchain

    @Test
    void realNasmAndLdProduceIdenticalOutputWithAndWithoutTheBuildCache() {
        ToolchainAvailability real = CachedToolchainDetector.shared().get();
        assumeTrue(real.available(), "needs nasm and ld (or WSL) on this machine");
        CompilationResult compiled = new CompilerPipeline().compile("real.java", "int a = 6; int b = a * 7;");
        assertTrue(compiled.success());
        String assembly = compiled.assembly().orElseThrow();
        NativeBuildCache cache = new NativeBuildCache(tmp.resolve("cache"));
        NativeExecutionService uncached = new NativeExecutionService();
        NativeExecutionService cached = uncached.withBuildCache(cache);

        AssemblyExecutionResult plain = uncached.execute(new AssemblyExecutionRequest("real", assembly));
        AssemblyExecutionResult miss = cached.execute(new AssemblyExecutionRequest("real", assembly));
        AssemblyExecutionResult hit = cached.execute(new AssemblyExecutionRequest("real", assembly));

        assertTrue(plain.executed() && miss.executed() && hit.executed());
        assertTrue(miss.assembleResult().isPresent(), "first run built it");
        assertTrue(hit.assembleResult().isEmpty() && hit.linkResult().isEmpty(), "second run reused it");
        ProcessExecutionResult p = plain.runResult().orElseThrow(), m = miss.runResult().orElseThrow(), h = hit.runResult().orElseThrow();
        assertEquals(p.exitCode(), m.exitCode());
        assertEquals(p.exitCode(), h.exitCode());
        assertEquals(p.stdout(), h.stdout());
        assertEquals(p.stderr(), h.stderr());
        assertNotNull(cache.directory());
    }
}
