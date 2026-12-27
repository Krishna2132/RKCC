package rkcc.compiler.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * {@code AbstractTypeParser.isValidTypeName} replaced a regex on a hot path. The regex stays in the source as the
 * specification; this test proves both accept exactly the same strings.
 */
class TypeNameValidationEquivalenceTest {

    private static boolean regex(String s) {
        return AbstractTypeParser.VALID_TYPE_NAME_PATTERN.matcher(s).matches();
    }

    @Test
    void agreesWithTheRegexOnHandPickedNames() {
        String[] names = {"int", "double", "String", "java.lang.String", "int[]", "int[][]", "a.b.c[][]", "$x", "_", "a1", "A.B",
                "", ".", "a.", ".a", "a..b", "a[", "a[]]", "[]", "1a", "a b", " int", "int ", "a.b[]c", "a.1b", "a[ ]",
                "\u00e9", "a\u0000", "a\n", "int\n", "long[] ", "a.b.", "a.b[", "x[]y"};
        for (String name : names) {
            assertEquals(regex(name), AbstractTypeParser.isValidTypeName(name), "'" + name.replace("\n", "\\n") + "'");
        }
    }

    @Test
    void agreesWithTheRegexOnHundredsOfThousandsOfRandomStrings() {
        Random random = new Random(2026);
        String alphabet = "abcXYZ_$019.[] \t\n-\u00e9\u4e2d";
        List<String> corpus = new ArrayList<>();
        for (int i = 0; i < 300_000; i++) {
            int length = random.nextInt(14);
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < length; j++) sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
            corpus.add(sb.toString());
        }
        int accepted = 0;
        for (String s : corpus) {
            boolean expected = regex(s);
            assertEquals(expected, AbstractTypeParser.isValidTypeName(s), "'" + s.replace("\n", "\\n") + "'");
            if (expected) accepted++;
        }
        assertTrue(accepted > 1_000, "the corpus must contain plenty of valid names, otherwise this test proves little: " + accepted);
    }

    @Test
    void structuredNamesAreAllAccepted() {
        for (String base : new String[]{"a", "Abc", "_x1", "$y", "java.util.Map", "a.b.c.d"}) {
            for (int dims = 0; dims < 4; dims++) {
                String name = base + "[]".repeat(dims);
                assertTrue(AbstractTypeParser.isValidTypeName(name), name);
                assertTrue(regex(name), name);
            }
        }
    }
}
