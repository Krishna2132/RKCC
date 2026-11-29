# RKCC Studio — Feature Matrix (Milestone 03)

Status legend:
- **IMPLEMENTED**: Complete, interactive, and verified in Milestones 01–03.
- **PARTIALLY IMPLEMENTED**: Core or single-level functionality works; advanced/multi-file scope planned in later milestones.
- **UI READY**: Interface, navigation, and honest empty/compatibility views exist; runtime backend planned in later milestones.
- **PENDING**: Not yet implemented; clearly disabled/annotated in UI.

| Area | Feature | Status | Target Milestone | Notes |
|---|---|---|---|---|
| **Application & Chrome** | Native Window (`1440x900`, min `1000x650`) | IMPLEMENTED | M01/M02/M03 | `StageStyle.DECORATED`, High-DPI aware, bounds persisted |
| | Midnight Violet External CSS Theme | IMPLEMENTED | M01/M02/M03 | All 13 palette tokens in `midnight-violet.css` |
| | Multi-Window (`New Window`) | IMPLEMENTED | M02 | `StudioApplication.openNewWindow()` |
| | Full Screen (`F11`) & Focus Mode | IMPLEMENTED | M02 | `View` menu & Command Palette |
| **Menu Bar** | File Menu (New, Open, Add Folder, Recent, Save/As/All, Auto Save, Close, Exit) | IMPLEMENTED | M02/M03 | Multi-root `Add Folder to Workspace...`, `Ctrl+K, S` & `Ctrl+K, Ctrl+O` chords |
| | Edit Menu (Undo/Redo, Cut/Copy/Paste, Select All, Find/Replace, Find in Files, Line Comment) | PARTIALLY IMPLEMENTED | M02/M03/M04 | `Find in Files` `IMPLEMENTED`; `Replace in Files` & `Block Comment` `PENDING` |
| | Selection Menu (Select All, Expand/Shrink, Duplicate, Move Up/Down) | IMPLEMENTED | M02 | `Add Cursor Above/Below` `PENDING` (M04) |
| | View Menu (Palette, Explorer, Search, Source Control, Run, Terminal, Extensions, Focus, Full Screen, Zoom) | IMPLEMENTED | M02/M03 | `Split Editor` `PENDING` (M04) |
| | Go Menu (`Go to File`, `Go to Line`, `Switch Document`) | PARTIALLY IMPLEMENTED | M02/M03/M04 | `Go to File` (`Ctrl+P`) & `Go to Line` `IMPLEMENTED`; Symbol/Def/Refs (M04) `PENDING` |
| | Run Menu | PENDING | M04 | All items clearly disabled & labeled `[Milestone 04]` |
| | Terminal Menu | PENDING | M04 | All items clearly disabled & labeled `[Milestone 04]` |
| | Extensions Menu | UI READY | M02/M05 | Opens Extensions Hub tabs & `.vsix` inspector |
| | Help Menu (Welcome, Getting Started, Shortcuts, Docs, Issues, About) | IMPLEMENTED | M02 | Opens Welcome, docs, and info dialogs |
| **Editing Engine** | Typing, Multiline, Selection, Double-Click Word, Line Numbers, Current Line | IMPLEMENTED | M02 | RichTextFX `CodeArea` behind `EditorSurface` |
| | Tab / Shift+Tab Indentation & Enter Auto-Indent | IMPLEMENTED | M02 | `TextEditOperations` + `EditorPreferences` |
| | Word Wrap & Configurable Font Size / Zoom | IMPLEMENTED | M02 | Bound to `EditorPreferences` (`10–28px`) |
| | Native OS Clipboard (`Cut`, `Copy`, `Paste`, Unicode, Multiline) | IMPLEMENTED | M02 | `javafx.scene.input.Clipboard.getSystemClipboard()` |
| | Independent Per-Document Undo & Redo | IMPLEMENTED | M02 | `UndoUtils.plainTextUndoManager` per surface |
| | Right-Click Editor Context Menu | IMPLEMENTED | M02 | Dynamic state + Ikonli Codicons |
| | Syntax Highlighting (Java, C, C++, Python) | PENDING | M04 | Language mode detection implemented; token styling M04 |
| **Workspace & Explorer** | Multi-Root Workspaces (`WorkspaceModel`, `WorkspaceManager`) | IMPLEMENTED | M03 | Open/Add/Remove roots without deleting disk files + dirty confirmation |
| | Lazy Hierarchical File Explorer (`ExplorerTreeView`) | IMPLEMENTED | M03 | Folders-first sort, hidden toggle, file-type icons, context menus, `F2`/`Delete`/`Ctrl+C/X/V`/`F5` |
| | Safe NIO File Operations & Recycle Bin | IMPLEMENTED | M03 | Windows invalid/reserved name guard, recursion checks, open-tab path rebasing |
| | Internal & External Drag-and-Drop | IMPLEMENTED | M03 | Move / Ctrl-Copy inside tree + external OS file/folder drop |
| | Debounced Filesystem Watcher (`FileWatcherService`) | IMPLEMENTED | M03 | Tree sync, clean external reload, dirty modification conflict prompt |
| | Multi-Tab Switching, Closing (`Close`/`Others`/`All`), Dirty Prompts | IMPLEMENTED | M02 | Preserves cursor/selection per document |
| | UTF-8 Read/Write, Line Ending Preservation (`LF`/`CRLF`/`CR`), BOM Strip | IMPLEMENTED | M02 | Rejects binary/invalid UTF-8 with clear error |
| **Search & Navigation** | Inline Find & Replace (`Aa`, Match Count, Next/Prev, Replace/All, `Esc`) | IMPLEMENTED | M02 | Highlights matches without polluting Undo stack |
| | Quick File Search (`Ctrl+P` / `QuickFileSearchOverlay`) | IMPLEMENTED | M03 | Fuzzy/substring workspace file ranking |
| | Background Workspace Text Search (`Ctrl+Shift+F` / `WorkspaceSearchPane`) | PARTIALLY IMPLEMENTED | M03/M04 | Regex, whole word, case sensitivity, globs, progress, cancel; Workspace Replace `PENDING` |
| | Dynamic Breadcrumb Bar (`BreadcrumbBar`) | IMPLEMENTED | M03 | Workspace-relative path hierarchy + sibling quick jump |
| | Centralized `CommandRegistry`, `ShortcutManager`, & Command Palette | IMPLEMENTED | M02/M03 | `Ctrl+Shift+P`, `Ctrl+K, S` & `Ctrl+K, Ctrl+O` chords, focus-aware Explorer bindings |
| **IDE Panels & Session** | Activity Rail & Resizable/Collapsible Sidebar + Developer Dock | IMPLEMENTED | M02/M03 | `Ctrl+B` & `Ctrl+J`; real event log in `Output` |
| | Dynamic Status Bar | IMPLEMENTED | M02/M03 | Workspace, file, dirty, Ln/Col, selected, lines/chars, indent, UTF-8, EOL, language, theme |
| | Session & Preference Persistence (`SessionPersistenceService`) | IMPLEMENTED | M03 | Saves/restores workspace roots, open files, cursor offsets, layout & preferences (`~/.rkcc-studio/session.properties`) |
| **Extensions & Future** | Extensions Hub Foundation & Scoped `StudioExtensionContext` | UI READY | M02/M03/M05 | Honest empty catalog; VSIX zip manifest reader; read-only extension API boundary |
| | Source Control (`JGit`) | PENDING | M05 | Honest pending UI |
| | Compiler Diagnostics (`JavaCompiler`) & `LSP4J` | PENDING | M04 | Honest pending UI |
| | Neovim RPC Integration | PENDING | Future | `EditorSurface` abstraction ready |
| | Supervisor Reverse-Engineering Requirement | PENDING | Future | Documented in `ROADMAP.md` |
