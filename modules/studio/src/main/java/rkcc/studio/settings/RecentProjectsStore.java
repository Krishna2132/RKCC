package rkcc.studio.settings;

import rkcc.studio.workspace.RecentEntry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Persists and retrieves real recent file/folder entries using tab-separated UTF-8 storage.
 */
public final class RecentProjectsStore {

    private final Path storagePath;
    private final int maxEntries;

    public RecentProjectsStore(int maxEntries) {
        this(defaultStoragePath(), maxEntries);
    }

    public RecentProjectsStore(Path storagePath, int maxEntries) {
        this.storagePath = Objects.requireNonNull(storagePath, "storagePath must not be null");
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.maxEntries = maxEntries;
    }

    public static Path defaultStoragePath() {
        return Path.of(System.getProperty("user.home"), ".rkcc-studio", "recent-projects.tsv");
    }

    public Path storagePath() {
        return storagePath;
    }

    public List<RecentEntry> load() {
        if (!Files.isRegularFile(storagePath)) {
            return List.of();
        }
        try {
            List<String> lines = Files.readAllLines(storagePath, StandardCharsets.UTF_8);
            List<RecentEntry> entries = new ArrayList<>();
            for (String line : lines) {
                if (line.isBlank()) {
                    continue;
                }
                RecentEntry parsed = parseLine(line);
                if (parsed != null) {
                    entries.add(parsed);
                }
                if (entries.size() >= maxEntries) {
                    break;
                }
            }
            return Collections.unmodifiableList(entries);
        } catch (IOException e) {
            return List.of();
        }
    }

    public List<RecentEntry> record(RecentEntry entry) throws IOException {
        Objects.requireNonNull(entry, "entry must not be null");
        List<RecentEntry> updated = new ArrayList<>();
        updated.add(entry);
        for (RecentEntry existing : load()) {
            if (!existing.path().equals(entry.path())) {
                updated.add(existing);
            }
            if (updated.size() >= maxEntries) {
                break;
            }
        }
        save(updated);
        return Collections.unmodifiableList(updated);
    }

    public void clear() throws IOException {
        Files.deleteIfExists(storagePath);
    }

    private void save(List<RecentEntry> entries) throws IOException {
        Path parent = storagePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        List<String> lines = entries.stream()
            .map(e -> e.kind().name() + "\t" + e.lastOpened().toString() + "\t" + e.path().toString())
            .toList();
        Files.write(storagePath, lines, StandardCharsets.UTF_8);
    }

    private static RecentEntry parseLine(String line) {
        String[] parts = line.split("\t", 3);
        if (parts.length != 3) {
            return null;
        }
        try {
            RecentEntry.EntryKind kind = RecentEntry.EntryKind.valueOf(parts[0].trim());
            Instant timestamp = Instant.parse(parts[1].trim());
            Path path = Path.of(parts[2]);
            return new RecentEntry(path, kind, timestamp);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
