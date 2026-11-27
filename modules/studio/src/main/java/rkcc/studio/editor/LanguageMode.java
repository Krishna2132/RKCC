package rkcc.studio.editor;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Language mode metadata inferred from file extensions.
 */
public enum LanguageMode {

    PLAIN_TEXT("Plain Text", null),
    JAVA("Java", "//"),
    C("C", "//"),
    CPP("C++", "//"),
    PYTHON("Python", "#"),
    MARKDOWN("Markdown", null),
    JSON("JSON", null),
    XML("XML", null),
    YAML("YAML", "#"),
    CSS("CSS", null),
    SHELL("Shell", "#");

    private final String displayName;
    private final String lineCommentPrefix;

    LanguageMode(String displayName, String lineCommentPrefix) {
        this.displayName = displayName;
        this.lineCommentPrefix = lineCommentPrefix;
    }

    public String displayName() {
        return displayName;
    }

    public String lineCommentPrefix() {
        return lineCommentPrefix;
    }

    public static LanguageMode fromPath(Path path) {
        if (path == null || path.getFileName() == null) {
            return PLAIN_TEXT;
        }
        String fileName = path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return PLAIN_TEXT;
        }
        String ext = fileName.substring(dot + 1);
        return switch (ext) {
            case "java" -> JAVA;
            case "c", "h" -> C;
            case "cpp", "cc", "cxx", "hpp", "hh", "hxx" -> CPP;
            case "py", "pyi" -> PYTHON;
            case "md", "markdown" -> MARKDOWN;
            case "json" -> JSON;
            case "xml", "pom", "fxml" -> XML;
            case "yml", "yaml" -> YAML;
            case "css" -> CSS;
            case "sh", "bash", "zsh", "ps1" -> SHELL;
            default -> PLAIN_TEXT;
        };
    }
}
