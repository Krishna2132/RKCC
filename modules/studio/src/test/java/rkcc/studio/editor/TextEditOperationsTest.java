package rkcc.studio.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextEditOperationsTest {

    @Test
    void indentsAndUnindentsMultipleLinesWithSpaces() {
        String source = "alpha\nbeta\ngamma";
        var indented = TextEditOperations.indentLines(source, 0, source.length(), 4, true);
        assertEquals("    alpha\n    beta\n    gamma", indented.text());

        var unindented = TextEditOperations.unindentLines(
            indented.text(), indented.selectionStart(), indented.selectionEnd(), 4);
        assertEquals(source, unindented.text());
    }

    @Test
    void computesAutoIndentForBlockOpening() {
        String source = "    if (ready) {";
        String indent = TextEditOperations.computeAutoIndentForNewline(source, source.length(), 4, true);
        assertEquals("        ", indent);
    }

    @Test
    void duplicatesAndMovesLinesCleanly() {
        String source = "first\nsecond\nthird";
        var dup = TextEditOperations.duplicateLine(source, 7);
        assertEquals("first\nsecond\nsecond\nthird", dup.text());

        var movedUp = TextEditOperations.moveLineUp(source, 7);
        assertEquals("second\nfirst\nthird", movedUp.text());

        var movedDown = TextEditOperations.moveLineDown("second\nfirst\nthird", 1);
        assertEquals("first\nsecond\nthird", movedDown.text());
    }

    @Test
    void togglesLineComments() {
        String source = "int a = 1;\nint b = 2;";
        var commented = TextEditOperations.toggleLineComment(source, 0, source.length(), "//");
        assertEquals("// int a = 1;\n// int b = 2;", commented.text());

        var uncommented = TextEditOperations.toggleLineComment(
            commented.text(), commented.selectionStart(), commented.selectionEnd(), "//");
        assertEquals(source, uncommented.text());
    }
}
