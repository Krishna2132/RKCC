package rkcc.compiler.codegen;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import rkcc.compiler.cache.CacheKey;
import rkcc.compiler.cache.CachedToolchainDetector;
import rkcc.compiler.cache.NativeBuildCache;
import java.util.stream.Stream;

/**
 * Assembles, links, and executes generated Linux x86-64 NASM programs in an
 * isolated temporary workspace using validated {@link ProcessBuilder} arguments
 * and strict timeouts.
 */
public final class NativeExecutionService {

    /**
     * Abstraction over external process execution for deterministic testing.
     */
    @FunctionalInterface
    public interface ProcessRunner {
        ProcessExecutionResult run(List<String> command, Path workingDirectory, Duration timeout)
                throws IOException, InterruptedException;
    }

    private final ToolchainAvailability availability;
    private final ProcessRunner processRunner;
    /** Optional on-disk cache of linked executables; {@code null} means every run assembles and links. */
    private final NativeBuildCache buildCache;

    /**
     * Creates a service using the process-wide <i>cached</i> {@link NativeToolchainDetector} result and OS processes,
     * so constructing a service no longer spawns {@code nasm}/{@code ld}/{@code gcc} (or several {@code wsl} processes)
     * each time. Call {@code CachedToolchainDetector.shared().invalidate()} to force re-detection.
     */
    public NativeExecutionService() {
        this(CachedToolchainDetector.shared().get(), NativeExecutionService::runOsProcess);
    }

    /**
     * Creates a service with explicit toolchain metadata and process runner.
     */
    public NativeExecutionService(ToolchainAvailability availability, ProcessRunner processRunner) {
        this(availability, processRunner, null);
    }

    /**
     * @param buildCache when non-null, an identical assembly program (same toolchain) reuses its previously linked
     *                   executable and skips the assemble and link steps; the program itself is still run every time
     */
    public NativeExecutionService(ToolchainAvailability availability, ProcessRunner processRunner,
                                  NativeBuildCache buildCache) {
        this.availability = Objects.requireNonNull(availability, "availability must not be null");
        this.processRunner = Objects.requireNonNull(processRunner, "processRunner must not be null");
        this.buildCache = buildCache;
    }

    /** A service with the same toolchain and runner that reuses linked executables from {@code cache}. */
    public NativeExecutionService withBuildCache(NativeBuildCache cache) {
        return new NativeExecutionService(availability, processRunner, cache);
    }

    /**
     * Returns the detected toolchain availability for this service.
     */
    public ToolchainAvailability getAvailability() {
        return availability;
    }

    /**
     * Writes {@code assemblySource}, assembles with NASM ({@code -f elf64}), links with GNU {@code ld},
     * runs the resulting binary, and cleans up temporary files safely.
     */
    public AssemblyExecutionResult execute(AssemblyExecutionRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        if (!availability.available() || availability.mode() == ToolchainAvailability.ToolchainMode.UNAVAILABLE) {
            throw new NativeExecutionException(availability.summary()
                    + " Install prerequisites: " + String.join(" ; ", availability.installInstructions()));
        }

        long totalStartNanos = System.nanoTime();
        Path workDir = null;
        try {
            workDir = Files.createTempDirectory("rkcc-native-");
            Path asmFile = workDir.resolve(request.programName() + ".asm");
            Path objFile = workDir.resolve(request.programName() + ".o");
            Path exeFile = workDir.resolve(request.programName());

            String lfAssembly = request.assemblySource().replace("\r\n", "\n");

            CacheKey buildKey = buildCache == null ? null : CacheKey.ofParts(
                    "native-build", lfAssembly, availability.mode().name(),
                    availability.nasmVersion().orElse(""), availability.linkerVersion().orElse(""),
                    availability.gccVersion().orElse(""));
            Optional<Path> cachedExe = buildKey == null ? Optional.empty() : buildCache.lookup(buildKey);
            if (cachedExe.isPresent()) {
                // Cache hit: skip nasm and ld/gcc entirely and run the previously linked executable.
                String cachedArg = NativeToolchainDetector.toExecutionPath(cachedExe.get(), availability.mode());
                ProcessExecutionResult cachedRun = processRunner.run(
                        wrapCommand(availability.mode(), List.of(cachedArg)), workDir, request.executionTimeout());
                return new AssemblyExecutionResult(
                        true,
                        true,
                        !cachedRun.timedOut(),
                        availability,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(cachedRun),
                        Duration.ofNanos(System.nanoTime() - totalStartNanos));
            }

            Files.writeString(asmFile, lfAssembly, StandardCharsets.UTF_8);

            String asmArg = NativeToolchainDetector.toExecutionPath(asmFile, availability.mode());
            String objArg = NativeToolchainDetector.toExecutionPath(objFile, availability.mode());
            String exeArg = NativeToolchainDetector.toExecutionPath(exeFile, availability.mode());

            List<String> nasmCmd = wrapCommand(
                    availability.mode(),
                    List.of("nasm", "-f", "elf64", asmArg, "-o", objArg));
            ProcessExecutionResult nasmRes = processRunner.run(nasmCmd, workDir, request.toolTimeout());
            if (!nasmRes.succeeded()) {
                return new AssemblyExecutionResult(
                        false,
                        false,
                        false,
                        availability,
                        Optional.of(nasmRes),
                        Optional.empty(),
                        Optional.empty(),
                        Duration.ofNanos(System.nanoTime() - totalStartNanos));
            }

            List<String> linkBaseCmd = requiresLibcLinking(lfAssembly)
                    ? List.of("gcc", "-no-pie", objArg, "-lm", "-o", exeArg)
                    : List.of("ld", objArg, "-o", exeArg);
            List<String> ldCmd = wrapCommand(availability.mode(), linkBaseCmd);
            ProcessExecutionResult ldRes = processRunner.run(ldCmd, workDir, request.toolTimeout());
            if (!ldRes.succeeded()) {
                return new AssemblyExecutionResult(
                        true,
                        false,
                        false,
                        availability,
                        Optional.of(nasmRes),
                        Optional.of(ldRes),
                        Optional.empty(),
                        Duration.ofNanos(System.nanoTime() - totalStartNanos));
            }

            if (buildKey != null) {
                buildCache.store(buildKey, exeFile);     // best effort; a failed store is only a future miss
            }

            List<String> execCmd = wrapCommand(availability.mode(), List.of(exeArg));
            ProcessExecutionResult execRes = processRunner.run(execCmd, workDir, request.executionTimeout());
            return new AssemblyExecutionResult(
                    true,
                    true,
                    !execRes.timedOut(),
                    availability,
                    Optional.of(nasmRes),
                    Optional.of(ldRes),
                    Optional.of(execRes),
                    Duration.ofNanos(System.nanoTime() - totalStartNanos));
        } catch (IOException ex) {
            throw new NativeExecutionException("I/O error during native execution: " + ex.getMessage(), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new NativeExecutionException("Interrupted while running native execution workflow", ex);
        } finally {
            deleteDirectoryQuietly(workDir);
        }
    }

    static boolean requiresLibcLinking(String assemblySource) {
        if (assemblySource == null || assemblySource.isBlank()) {
            return false;
        }
        // Scan line by line without allocating a String per line; trimming matches String.trim() (chars <= ' ').
        int length = assemblySource.length();
        int lineStart = 0;
        while (lineStart <= length) {
            int lineEnd = assemblySource.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = length;
            int from = lineStart;
            int to = lineEnd;
            while (from < to && assemblySource.charAt(from) <= ' ') from++;
            while (to > from && assemblySource.charAt(to - 1) <= ' ') to--;
            int len = to - from;
            if ((len == 11 && assemblySource.startsWith("global main", from))
                    || (len >= 7 && assemblySource.startsWith("extern ", from))) {
                return true;
            }
            lineStart = lineEnd + 1;
        }
        return false;
    }

    static List<String> wrapCommand(ToolchainAvailability.ToolchainMode mode, List<String> baseArgs) {
        if (mode == ToolchainAvailability.ToolchainMode.WSL_LINUX) {
            List<String> wrapped = new ArrayList<>(baseArgs.size() + 2);
            wrapped.add("wsl");
            wrapped.add("-e");
            wrapped.addAll(baseArgs);
            return List.copyOf(wrapped);
        }
        return List.copyOf(baseArgs);
    }

    private static ProcessExecutionResult runOsProcess(
            List<String> command,
            Path workingDirectory,
            Duration timeout) throws IOException, InterruptedException {
        long startNanos = System.nanoTime();
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workingDirectory.toFile());
        Process proc = pb.start();

        ByteArrayOutputStream stdoutBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream stderrBuf = new ByteArrayOutputStream();
        Thread outReader = startStreamPump(proc.getInputStream(), stdoutBuf);
        Thread errReader = startStreamPump(proc.getErrorStream(), stderrBuf);

        boolean finished = proc.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        boolean timedOut = !finished;
        if (timedOut) {
            proc.destroyForcibly();
            proc.waitFor(2, TimeUnit.SECONDS);
        }
        outReader.join(2000);
        errReader.join(2000);

        int exitCode = timedOut ? -1 : proc.exitValue();
        return new ProcessExecutionResult(
                exitCode,
                stdoutBuf.toString(StandardCharsets.UTF_8),
                stderrBuf.toString(StandardCharsets.UTF_8),
                Duration.ofNanos(System.nanoTime() - startNanos),
                timedOut,
                command);
    }

    private static Thread startStreamPump(InputStream in, ByteArrayOutputStream out) {
        Thread thread = new Thread(() -> {
            try (in) {
                in.transferTo(out);
            } catch (IOException ignored) {
                // Stream closes when process terminates.
            }
        });
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort cleanup.
                }
            });
        } catch (IOException ignored) {
            // Best-effort cleanup.
        }
    }
}
