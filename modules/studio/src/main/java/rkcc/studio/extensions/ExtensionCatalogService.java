package rkcc.studio.extensions;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Honest Extensions Hub foundation service. Does not fabricate marketplace items or claim
 * native VS Code extension execution inside JavaFX; inspects real local VSIX archives only.
 */
public final class ExtensionCatalogService {

    public record VsixInspectionResult(
        Path vsixPath,
        String name,
        String publisher,
        String version,
        String description,
        boolean hasPackageManifest
    ) {
    }

    private final Path extensionsDirectory;
    private final List<ExtensionEntry> installedExtensions = new ArrayList<>();

    public ExtensionCatalogService() {
        this(defaultExtensionsDirectory());
    }

    public ExtensionCatalogService(Path extensionsDirectory) {
        this.extensionsDirectory = Objects.requireNonNull(
            extensionsDirectory, "extensionsDirectory must not be null");
    }

    public static Path defaultExtensionsDirectory() {
        return Path.of(System.getProperty("user.home"), ".rkcc-studio", "extensions");
    }

    public Path extensionsDirectory() {
        return extensionsDirectory;
    }

    public List<ExtensionEntry> entriesForCategory(ExtensionEntry.Status category, String searchQuery) {
        String needle = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<ExtensionEntry> source = category == ExtensionEntry.Status.INSTALLED
            ? installedExtensions
            : List.of();
        if (needle.isEmpty()) {
            return Collections.unmodifiableList(source);
        }
        return source.stream()
            .filter(e -> e.displayName().toLowerCase(Locale.ROOT).contains(needle)
                || e.id().toLowerCase(Locale.ROOT).contains(needle)
                || e.description().toLowerCase(Locale.ROOT).contains(needle))
            .toList();
    }

    /**
     * Inspects a real .vsix archive (ZIP package) without executing external code or installing
     * an unverified runtime bundle.
     */
    public VsixInspectionResult inspectVsixArchive(Path vsixFile) throws IOException {
        Objects.requireNonNull(vsixFile, "vsixFile must not be null");
        Path normalized = vsixFile.toAbsolutePath().normalize();
        if (!Files.isRegularFile(normalized)) {
            throw new IOException("VSIX file does not exist: " + normalized);
        }
        try (ZipFile zip = new ZipFile(normalized.toFile(), StandardCharsets.UTF_8)) {
            ZipEntry manifest = zip.getEntry("extension/package.json");
            if (manifest == null) {
                return new VsixInspectionResult(
                    normalized,
                    normalized.getFileName().toString(),
                    "Unknown",
                    "Unknown",
                    "No extension/package.json manifest found inside VSIX archive.",
                    false
                );
            }
            try (InputStream stream = zip.getInputStream(manifest)) {
                String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                String name = extractJsonField(json, "displayName")
                    .or(() -> extractJsonField(json, "name"))
                    .orElse(normalized.getFileName().toString());
                String publisher = extractJsonField(json, "publisher").orElse("Unspecified");
                String version = extractJsonField(json, "version").orElse("Unspecified");
                String description = extractJsonField(json, "description")
                    .orElse("Inspected VSIX manifest; runtime installation is planned for Milestone 05.");
                return new VsixInspectionResult(normalized, name, publisher, version, description, true);
            }
        } catch (IOException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new IOException("Invalid VSIX archive: " + normalized, ex);
        }
    }

    private static Optional<String> extractJsonField(String json, String fieldName) {
        String key = "\"" + fieldName + "\"";
        int keyIdx = json.indexOf(key);
        if (keyIdx < 0) {
            return Optional.empty();
        }
        int colon = json.indexOf(':', keyIdx + key.length());
        if (colon < 0) {
            return Optional.empty();
        }
        int firstQuote = json.indexOf('"', colon + 1);
        if (firstQuote < 0) {
            return Optional.empty();
        }
        int endQuote = json.indexOf('"', firstQuote + 1);
        if (endQuote <= firstQuote) {
            return Optional.empty();
        }
        String value = json.substring(firstQuote + 1, endQuote).trim();
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }
}
