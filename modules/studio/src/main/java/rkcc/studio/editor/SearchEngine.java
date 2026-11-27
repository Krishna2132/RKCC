package rkcc.studio.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Pure text search and replacement utilities independent of UI controls.
 */
public final class SearchEngine {

    public record SearchMatch(int start, int end, int line, int column) {
    }

    public record ReplaceResult(String updatedText, int replacedCount) {
    }

    private SearchEngine() {
    }

    public static List<SearchMatch> findAll(String text, String query, boolean caseSensitive) {
        if (text == null || query == null || query.isEmpty()) {
            return List.of();
        }
        String haystack = caseSensitive ? text : text.toLowerCase();
        String needle = caseSensitive ? query : query.toLowerCase();

        List<SearchMatch> matches = new ArrayList<>();
        int from = 0;
        int line = 1;
        int lineStart = 0;
        int lastScanned = 0;

        while (true) {
            int idx = haystack.indexOf(needle, from);
            if (idx < 0) {
                break;
            }
            for (int i = lastScanned; i < idx; i++) {
                if (text.charAt(i) == '\n') {
                    line++;
                    lineStart = i + 1;
                }
            }
            lastScanned = idx;
            int col = (idx - lineStart) + 1;
            matches.add(new SearchMatch(idx, idx + query.length(), line, col));
            from = idx + Math.max(1, query.length());
        }
        return Collections.unmodifiableList(matches);
    }

    public static int findNextIndex(List<SearchMatch> matches, int fromOffset) {
        if (matches == null || matches.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i).start() >= fromOffset) {
                return i;
            }
        }
        return 0;
    }

    public static int findPreviousIndex(List<SearchMatch> matches, int fromOffset) {
        if (matches == null || matches.isEmpty()) {
            return -1;
        }
        for (int i = matches.size() - 1; i >= 0; i--) {
            if (matches.get(i).start() < fromOffset) {
                return i;
            }
        }
        return matches.size() - 1;
    }

    public static ReplaceResult replaceAll(
        String text,
        String query,
        String replacement,
        boolean caseSensitive
    ) {
        Objects.requireNonNull(text, "text must not be null");
        if (query == null || query.isEmpty()) {
            return new ReplaceResult(text, 0);
        }
        String safeReplacement = replacement != null ? replacement : "";
        List<SearchMatch> matches = findAll(text, query, caseSensitive);
        if (matches.isEmpty()) {
            return new ReplaceResult(text, 0);
        }
        StringBuilder out = new StringBuilder(text.length());
        int cursor = 0;
        for (SearchMatch match : matches) {
            out.append(text, cursor, match.start());
            out.append(safeReplacement);
            cursor = match.end();
        }
        out.append(text, cursor, text.length());
        return new ReplaceResult(out.toString(), matches.size());
    }
}
