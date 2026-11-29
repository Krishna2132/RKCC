package rkcc.studio.editor;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/**
 * Engine-independent document state representing an open buffer or file.
 */
public final class DocumentModel {

    private final UUID id;
    private Path filePath;
    private String untitledName;
    private String savedText;
    private String currentText;
    private LineEnding lineEnding;
    private Charset encoding;
    private int caretOffset;
    private int anchorOffset;

    public DocumentModel(String untitledName) {
        this(null, Objects.requireNonNull(untitledName, "untitledName must not be null"), "", LineEnding.detect(""));
    }

    public DocumentModel(Path filePath, String untitledName, String lfContent, LineEnding lineEnding) {
        this.id = UUID.randomUUID();
        this.filePath = filePath != null ? filePath.toAbsolutePath().normalize() : null;
        this.untitledName = untitledName;
        String safe = LineEnding.normalizeToLf(lfContent != null ? lfContent : "");
        this.savedText = safe;
        this.currentText = safe;
        this.lineEnding = Objects.requireNonNull(lineEnding, "lineEnding must not be null");
        this.encoding = StandardCharsets.UTF_8;
        this.caretOffset = 0;
        this.anchorOffset = 0;
    }

    public UUID id() {
        return id;
    }

    public Path filePath() {
        return filePath;
    }

    public String displayName() {
        if (filePath != null && filePath.getFileName() != null) {
            return filePath.getFileName().toString();
        }
        return untitledName;
    }

    public String currentText() {
        return currentText;
    }

    public void updateText(String newLfText) {
        this.currentText = LineEnding.normalizeToLf(newLfText != null ? newLfText : "");
    }

    public boolean isDirty() {
        return !Objects.equals(savedText, currentText);
    }

    public void markSaved(Path savedPath, String savedLfContent) {
        if (savedPath != null) {
            this.filePath = savedPath.toAbsolutePath().normalize();
        }
        String normalized = LineEnding.normalizeToLf(savedLfContent != null ? savedLfContent : currentText);
        this.savedText = normalized;
        this.currentText = normalized;
    }

    public void rebaseFilePath(Path newFilePath) {
        this.filePath = Objects.requireNonNull(newFilePath, "newFilePath must not be null")
            .toAbsolutePath().normalize();
    }

    public void reloadFromDisk(String lfContent, LineEnding lineEnding) {
        String normalized = LineEnding.normalizeToLf(lfContent != null ? lfContent : "");
        this.savedText = normalized;
        this.currentText = normalized;
        if (lineEnding != null) {
            this.lineEnding = lineEnding;
        }
    }

    public LineEnding lineEnding() {
        return lineEnding;
    }

    public void setLineEnding(LineEnding lineEnding) {
        this.lineEnding = Objects.requireNonNull(lineEnding, "lineEnding must not be null");
    }

    public Charset encoding() {
        return encoding;
    }

    public void setEncoding(Charset encoding) {
        this.encoding = Objects.requireNonNull(encoding, "encoding must not be null");
    }

    public LanguageMode languageMode() {
        return LanguageMode.fromPath(filePath);
    }

    public int caretOffset() {
        return caretOffset;
    }

    public int anchorOffset() {
        return anchorOffset;
    }

    public void updateSelection(int anchorOffset, int caretOffset) {
        this.anchorOffset = Math.max(0, anchorOffset);
        this.caretOffset = Math.max(0, caretOffset);
    }

    public int lineCount() {
        if (currentText.isEmpty()) {
            return 1;
        }
        int lines = 1;
        for (int i = 0; i < currentText.length(); i++) {
            if (currentText.charAt(i) == '\n') {
                lines++;
            }
        }
        return lines;
    }

    public int characterCount() {
        return currentText.length();
    }
}
