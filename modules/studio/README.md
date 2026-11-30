# RKCC Studio

RKCC Studio is a modular Java 21 / JavaFX desktop code editor built under `modules/studio/` as the next-generation editing environment for the RKCC project.

## Technology Stack

- **JDK**: Java 21 LTS
- **UI Toolkit**: JavaFX `21.0.8` (`javafx-base`, `javafx-graphics`, `javafx-controls`)
- **Code Surface**: RichTextFX `0.11.7` (`CodeArea`, `UndoUtils.plainTextUndoManager`, `LineNumberFactory`, `VirtualizedScrollPane`)
- **Vector Icons**: Ikonli `12.4.0` (`ikonli-javafx`, `ikonli-codicons-pack`)
- **Build & Launch**: Apache Maven (`javafx-maven-plugin` `0.0.8`)
- **Testing**: JUnit 5 (`junit-jupiter` `5.11.4`)
- **Theme**: External JavaFX CSS (`Midnight Violet`)

## Quick Start

Compile and run the full test suite from `modules/studio/`:

```powershell
cd modules/studio
mvn clean verify
```

Launch RKCC Studio:

```powershell
cd modules/studio
mvn javafx:run
```

## Milestone Summary

- **Milestone 01**: Legacy Swing editor review (`src/java/editor/`), isolated `modules/studio/` Maven setup, Midnight Violet theme, native `1440 x 900` window, Welcome screen, and basic file actions.
- **Milestone 02**: Complete 9-menu IDE bar, RichTextFX text editing engine (indentation, auto-indent, word wrap, line operations, comment toggling, zoom), native OS clipboard integration, per-document independent Undo/Redo, multi-tab management with dirty-state confirmation, UTF-8 file handling with line-ending preservation, inline Find & Replace + Go to Line, right-click editor context menu, centralized `CommandRegistry` + `ShortcutManager` (with `Ctrl+K, S` chord), Command Palette, Activity Rail + collapsible/resizable Sidebar & Developer Dock, Extensions Hub foundation, and dynamic Status Bar.
- **Milestone 03**: Intelligent multi-root workspace management (`WorkspaceManager`, `SessionPersistenceService`), lazy hierarchical `ExplorerTreeView` with context menus, real Java NIO file/folder operations (Recycle Bin trash + Windows filename validation + open-tab rebasing), internal & external drag-and-drop, debounced `FileWatcherService` reload/conflict handling, Quick File Search (`Ctrl+P`), background Workspace Text Search (`Ctrl+Shift+F`), dynamic `BreadcrumbBar`, Explorer keyboard bindings, and scoped `StudioExtensionContext`.
- **Milestone 04**: Extensible 17-language system (`LanguageRegistry`, `LanguageDetector`, `HighlightingService`, `LexicalHighlighters`, `SnippetRegistry`), Midnight Violet lexical syntax palette, lexical-aware smart bracket matching & auto-closing pairs, gutter code folding (brace, Python indentation, Markdown headings), interactive Canvas minimap, horizontal/vertical Split Editor Groups sharing synchronized `DocumentModel` state, Sticky Scroll headers, viewport visual guides (indent guides, column ruler, visible/trailing whitespace), searchable Language (`StatusBar` button) and Snippet (`Ctrl+Space`) pickers, and expanded persisted `SettingsView`.

## Documentation Index

- [Development Rules (`AGENTS.md`)](AGENTS.md)
- [Language Support](docs/LANGUAGE_SUPPORT.md)
- [Syntax Highlighting](docs/SYNTAX_HIGHLIGHTING.md)
- [Editor Architecture & Neovim Readiness](docs/EDITOR_ARCHITECTURE.md)
- [Extension Compatibility](docs/EXTENSION_COMPATIBILITY.md)
- [Performance Report](docs/PERFORMANCE_REPORT.md)
- [Workspace Management & Explorer](docs/WORKSPACE_MANAGEMENT.md)
- [Feature Matrix](docs/FEATURE_MATRIX.md)
- [Keyboard Shortcuts](docs/KEYBOARD_SHORTCUTS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Existing Editor Review](docs/EXISTING_EDITOR_REVIEW.md)
- [UI Design System](docs/UI_DESIGN_SYSTEM.md)
- [Roadmap](docs/ROADMAP.md)
- [Progress](docs/PROGRESS.md)
- [Work Log](docs/WORK_LOG.md)
