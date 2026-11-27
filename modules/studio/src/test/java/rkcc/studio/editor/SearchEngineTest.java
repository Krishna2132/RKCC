package rkcc.studio.editor;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchEngineTest {

    @Test
    void findsMatchesWithLineColumnMetadataAndCaseSensitivity() {
        String text = "Alpha beta\nalpha ALPHA";
        List<SearchEngine.SearchMatch> insensitive = SearchEngine.findAll(text, "alpha", false);
        assertEquals(3, insensitive.size());
        assertEquals(1, insensitive.get(0).line());
        assertEquals(1, insensitive.get(0).column());
        assertEquals(2, insensitive.get(1).line());
        assertEquals(1, insensitive.get(1).column());

        List<SearchEngine.SearchMatch> sensitive = SearchEngine.findAll(text, "alpha", true);
        assertEquals(1, sensitive.size());
        assertEquals(2, sensitive.get(0).line());

        assertTrue(SearchEngine.findAll(text, "", false).isEmpty());
    }

    @Test
    void replacesAllOccurrencesWithoutMutatingOnEmptyQuery() {
        String text = "foo bar foo";
        var unchanged = SearchEngine.replaceAll(text, "", "baz", false);
        assertEquals(0, unchanged.replacedCount());
        assertEquals(text, unchanged.updatedText());

        var replaced = SearchEngine.replaceAll(text, "foo", "qux", true);
        assertEquals(2, replaced.replacedCount());
        assertEquals("qux bar qux", replaced.updatedText());
    }
}
