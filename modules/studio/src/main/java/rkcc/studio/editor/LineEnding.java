package rkcc.studio.editor;

import java.util.Objects;

/**
 * Represents and preserves file line-ending conventions.
 */
public enum LineEnding {

    LF("\n", "LF"),
    CRLF("\r\n", "CRLF"),
    CR("\r", "CR");

    private final String separator;
    private final String label;

    LineEnding(String separator, String label) {
        this.separator = separator;
        this.label = label;
    }

    public String separator() {
        return separator;
    }

    public String label() {
        return label;
    }

    /**
     * Detects the dominant line-ending convention in raw text, defaulting to system/LF.
     */
    public static LineEnding detect(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return System.lineSeparator().equals("\r\n") ? CRLF : LF;
        }
        int crlf = 0;
        int lf = 0;
        int cr = 0;
        for (int i = 0; i < rawText.length(); i++) {
            char c = rawText.charAt(i);
            if (c == '\r') {
                if (i + 1 < rawText.length() && rawText.charAt(i + 1) == '\n') {
                    crlf++;
                    i++;
                } else {
                    cr++;
                }
            } else if (c == '\n') {
                lf++;
            }
        }
        if (crlf == 0 && lf == 0 && cr == 0) {
            return System.lineSeparator().equals("\r\n") ? CRLF : LF;
        }
        if (crlf >= lf && crlf >= cr) {
            return CRLF;
        }
        if (lf >= cr) {
            return LF;
        }
        return CR;
    }

    /**
     * Normalizes any line endings to LF for internal editing buffers.
     */
    public static String normalizeToLf(String rawText) {
        Objects.requireNonNull(rawText, "rawText must not be null");
        if (rawText.indexOf('\r') < 0) {
            return rawText;
        }
        return rawText.replace("\r\n", "\n").replace('\r', '\n');
    }

    /**
     * Converts LF-normalized text back to this line-ending format for persistence.
     */
    public String applyToLfText(String lfText) {
        Objects.requireNonNull(lfText, "lfText must not be null");
        String normalized = normalizeToLf(lfText);
        return this == LF ? normalized : normalized.replace("\n", separator);
    }
}
