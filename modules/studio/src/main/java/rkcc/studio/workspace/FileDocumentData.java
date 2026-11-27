package rkcc.studio.workspace;

import rkcc.studio.editor.LineEnding;

import java.nio.charset.Charset;
import java.nio.file.Path;

/**
 * Loaded file payload preserving normalized content, line ending format, and encoding.
 */
public record FileDocumentData(
    Path filePath,
    String normalizedText,
    LineEnding lineEnding,
    Charset encoding
) {
}
