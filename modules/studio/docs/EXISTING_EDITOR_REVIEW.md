# Existing Editor Architecture Review (`src/java/editor`)

This review documents the factual state of the existing editor implementation inspected in `src/java/editor/` prior to creating `modules/studio/`.

## 1. Inspected Source Inventory

The existing implementation resides in package `editor` under `src/java/editor/` and consists of 12 Java source files with no external dependencies and no build manifest (`pom.xml` or `build.gradle`):

| File | Lines | Observed Responsibility |
|---|---:|---|
| `Main.java` | 10 | Application entry point (`main`), invokes `ThemeInstaller.install()` and `new EditorFrame()`. |
| `EditorFrame.java` | 40 | Builds an undecorated `JFrame("Editor")` with a 5px `EmptyBorder`, attaches `TitleBar`, `EditorPane`, `WindowController`, `WindowDragHandler`, and `ResizeHandler`; sets min size `500x350`, initial size `1000x650`, and maximizes at startup. |
| `EditorMenuBar.java` | 59 | `JMenuBar` defining `File` (`New`, `Open`, `Save`, `Save As`, `Exit`), `Edit` (`Cut`, `Copy`, `Paste`), and `About` (`About Us`). Only `itemExit` has an `ActionListener` (`onExit.run()`); the remaining 8 menu items have no listeners attached. |
| `EditorPane.java` | 55 | `JScrollPane` wrapping a plain `JTextArea` (`Consolas` 16pt, tab size 4, `EmptyBorder(10, 14, 10, 14)`) with `FlatScrollBarUI` (12px) and explicit cursor resets. |
| `Theme.java` | 26 | Final class exposing 13 static `java.awt.Color` palette constants (`TITLE_BG = 0x16161E`, `EDITOR_BG = 0x1A1B26`, `ACCENT = 0x7AA2F7`, etc.), `TITLE_HEIGHT = 34`, and `RESIZE_EDGE = 5`. |
| `ThemeInstaller.java` | 53 | Applies `UIManager.getCrossPlatformLookAndFeelClassName()` and configures Swing `UIManager` colors/fonts (`Segoe UI` 13pt) for `MenuBar`, `Menu`, `MenuItem`, `PopupMenu`, and `Separator`. |
| `TitleBar.java` | 74 | Custom `JPanel` (34px high) displaying a `"{ }"` `JLabel`, `EditorMenuBar`, centered `"Editor"` title, and three `WindowButton` controls (`MIN`, `MAX`, `CLOSE`). |
| `WindowButton.java` | 72 | Custom-painted `JButton` (`46 x 33`) drawing minimize, maximize/restore, and close glyphs via `Graphics2D`. |
| `WindowController.java` | 63 | Owns maximize/restore bounds using `GraphicsEnvironment.getMaximumWindowBounds()`, minimize (`JFrame.ICONIFIED`), and close (`frame.dispose(); System.exit(0)`). |
| `WindowDragHandler.java` | 63 | `MouseAdapter` enabling window dragging, double-click maximize toggle, and proportional un-maximize on drag. |
| `ResizeHandler.java` | 110 | `MouseAdapter` performing 8-way edge/corner hit detection across the 5px `RESIZE_EDGE` border and clamping to `frame.getMinimumSize()`. |
| `FlatScrollBarUI.java` | 49 | `BasicScrollBarUI` subclass removing arrow buttons and painting flat rectangular scrollbar thumbs/tracks. |

## 2. UI Framework & Dependencies

- **Framework**: JDK Swing / AWT (`javax.swing.*`, `java.awt.*`).
- **Third-Party Libraries**: None.
- **Build System**: None detected in `src/java/editor/` (root `.gitignore` references `out/` and `*.class`).

## 3. Observed File Editing Capabilities

- Supports single-buffer in-memory typing in a plain `javax.swing.JTextArea`.
- Does **not** implement file opening, saving, creating new documents, dirty-state tracking, multi-file tabs, workspace tree browsing, line numbering, syntax highlighting, undo/redo history management, or status reporting.

## 4. Strengths & Reusable Concepts

- **Clear single-responsibility decomposition**: Window dragging, edge resizing, maximize state, scrollbar painting, and menu construction are cleanly isolated into small, focused classes.
- **Consistent palette centralization**: `Theme.java` and `ThemeInstaller.java` centralize color tokens rather than scattering RGB literals across components.
- **Thoughtful custom chrome details**: `WindowDragHandler` handles drag-from-maximized proportional restoration, and `EditorPane` explicitly guards child cursors from inheriting edge-resize cursors.

## 5. Architectural Limitations & Compatibility Issues

1. **Swing/AWT Coupling vs. JavaFX Stack**: Every UI class extends Swing/AWT types (`JFrame`, `JPanel`, `JTextArea`, `BasicScrollBarUI`), making direct reuse inside a JavaFX + RichTextFX + JavaFX CSS architecture impractical.
2. **Thread-Safety on Startup**: `Main.main` instantiates `EditorFrame` directly on the main thread rather than dispatching onto the AWT Event Dispatch Thread (`SwingUtilities.invokeLater`).
3. **Inconsistent Exit Behavior**: `EditorMenuBar` receives `frame::dispose` for `File -> Exit`, whereas the title bar close button calls `WindowController.close()` (`frame.dispose(); System.exit(0)`).
4. **Undecorated Frame Trade-offs**: Using `frame.setUndecorated(true)` with a custom 5px `ResizeHandler` foregoes native OS window snapping, native drop shadows, and per-monitor DPI window chrome handling.
5. **Hardcoded Styling & Missing Service Layer**: Colors and fonts (`Consolas`, `Segoe UI`) are compiled Java constants rather than external stylesheets, and there are no abstractions for workspace state, settings persistence, commands, diagnostics, or extensions.

## 6. Architectural Decision

Preserve `src/java/editor/` completely untouched as the legacy Swing prototype and build RKCC Studio in the isolated Maven module `modules/studio/` on Java 21, JavaFX, RichTextFX, Ikonli, and external JavaFX CSS.
