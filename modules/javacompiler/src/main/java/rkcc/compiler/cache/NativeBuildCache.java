package rkcc.compiler.cache;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Optional on-disk cache of linked executables, keyed by a hash of the assembly text plus the toolchain identity.
 *
 * <p>Measured on a typical Linux box, assembling and linking cost 8-35 ms per run while the in-process compiler costs
 * well under 1 ms, so this is where a disk cache pays off (a persisted {@code CompilationResult} would be slower to read
 * than to recompute). A hit lets {@code NativeExecutionService} skip {@code nasm} and {@code ld/gcc} and run the cached
 * binary directly.
 *
 * <p>Writes are atomic (temp file + move), so a concurrent reader or a crash never sees a half-written executable.
 * The oldest entries (by last-used time) are removed beyond {@code maxEntries}. All failures are non-fatal: a cache
 * that cannot be read or written simply behaves as a miss.
 */
public final class NativeBuildCache {

    public static final int DEFAULT_MAX_ENTRIES = 64;
    private static final String SUFFIX = ".bin";
    private static final String TEMP_SUFFIX = ".tmp";

    private final Path directory;
    private final int maxEntries;

    public NativeBuildCache(Path directory) {
        this(directory, DEFAULT_MAX_ENTRIES);
    }

    public NativeBuildCache(Path directory, int maxEntries) {
        this.directory = Objects.requireNonNull(directory, "directory must not be null");
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.maxEntries = maxEntries;
    }

    /** {@code ~/.rkcc/cache/native}. */
    public static NativeBuildCache inDefaultLocation() {
        return new NativeBuildCache(Path.of(System.getProperty("user.home"), ".rkcc", "cache", "native"));
    }

    public Path directory() {
        return directory;
    }

    /** Path of the cached executable for the key, marking it recently used; empty on a miss. */
    public Optional<Path> lookup(CacheKey key) {
        Path file = fileFor(key);
        try {
            if (!Files.isRegularFile(file) || Files.size(file) == 0 || !Files.isExecutable(file)) {
                return Optional.empty();
            }
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
            return Optional.of(file);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** Copies {@code executable} into the cache (atomically) and trims old entries. Never throws for I/O problems. */
    public void store(CacheKey key, Path executable) {
        Path target = fileFor(key);
        Path temp = null;
        try {
            Files.createDirectories(directory);
            temp = Files.createTempFile(directory, "store-", TEMP_SUFFIX);
            Files.copy(executable, temp, StandardCopyOption.REPLACE_EXISTING);
            if (!temp.toFile().setExecutable(true, false) && !Files.isExecutable(temp)) {
                return;                                              // cannot make it runnable: do not cache it
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            temp = null;
            prune();
        } catch (IOException | RuntimeException e) {
            // best effort: a failed store is just a future miss
        } finally {
            if (temp != null) {
                try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
            }
        }
    }

    /** Number of cached executables currently on disk. */
    public int size() {
        return entries().size();
    }

    /** Removes every cached executable. */
    public void clear() {
        for (Path p : entries()) {
            try { Files.deleteIfExists(p); } catch (IOException ignored) { }
        }
    }

    private void prune() {
        List<Path> all = entries();
        if (all.size() <= maxEntries) return;
        all.sort(Comparator.comparing(NativeBuildCache::lastUsed));          // oldest first
        for (int i = 0; i < all.size() - maxEntries; i++) {
            try { Files.deleteIfExists(all.get(i)); } catch (IOException ignored) { }
        }
    }

    private List<Path> entries() {
        if (!Files.isDirectory(directory)) return new ArrayList<>();
        try (Stream<Path> s = Files.list(directory)) {
            return s.filter(p -> p.getFileName().toString().endsWith(SUFFIX)).collect(Collectors.toCollection(ArrayList::new));
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    private static FileTime lastUsed(Path p) {
        try { return Files.getLastModifiedTime(p); } catch (IOException e) { return FileTime.fromMillis(0); }
    }

    private Path fileFor(CacheKey key) {
        return directory.resolve(key.hex() + SUFFIX);
    }
}
