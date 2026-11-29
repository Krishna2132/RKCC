# RKCC Studio — Feature Matrix (Milestone 02)

Status legend:
- **IMPLEMENTED**: Complete, interactive, and verified in Milestone 02.
- **PARTIALLY IMPLEMENTED**: Core or single-level functionality works; advanced/multi-file scope planned in later milestones.
- **UI READY**: Interface, navigation, and honest empty/compatibility views exist; runtime backend planned in later milestones.
- **PENDING**: Not yet implemented; clearly disabled/annotated in UI.

| Area | Feature | Status | Target Milestone | Notes |
|---|---|---|---|---|
| **Application & Chrome** | Native Window (`1440x900`, min `1000x650`) | IMPLEMENTED | M01/M02 | `StageStyle.DECORATED`, High-DPI aware |
| | Midnight Violet External CSS Theme | IMPLEMENTED | M01/M02 | All 13 palette tokens in `midnight-violet.css` |
| | Multi-Window (`New Window`) | IMPLEMENTED | M02 | `StudioApplication.openNewWindow()` |
| | Full Screen (`F11`) & Focus Mode | IMPLEMENTED | M02 | `View` menu & Command Palette |
| **Menu Bar** | File Menu (New, Open, Recent, Save/As/All, Auto Save, Close, Exit) | IMPLEMENTED | M02 | Dynamic `Open Recent` + `Ctrl+K, S` chord |
| | Edit Menu (Undo/Redo, Cut/Copy/Paste, Select All, Find/Replace, Line Comment) | IMPLEMENTED | M02 | `Find/Replace in Files` & `Block Comment` are `PENDING` (M03) |
| | Selection Menu (Select All, Expand/Shrink, Duplicate, Move Up/Down) | IMPLEMENTED | M02 | `Add Cursor Above/Below` are `PENDING` (M03) |
| | View Menu (Palette, Rail/Dock views, Focus, Full Screen, Zoom) | IMPLEMENTED | M02 | `Split Editor` is `PENDING` (M03) |
| | Go Menu (`Go to Line`) | PARTIALLY IMPLEMENTED | M02/M03/M04 | `Go to Line` `IMPLEMENTED`; `Go to File` (M03), Symbol/Def/Refs (M04) `PENDING` |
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
| | Syntax Highlighting (Java, C, C++, Python) | PENDING | M03 | Language mode detection implemented; token styling M03 |
| **Tabs & File I/O** | Multi-Tab Switching, Closing (`Close`/`Others`/`All`), Dirty Prompts | IMPLEMENTED | M02 | Preserves cursor/selection per document |
| | UTF-8 Read/Write, Line Ending Preservation (`LF`/`CRLF`/`CR`), BOM Strip | IMPLEMENTED | M02 | Rejects binary/invalid UTF-8 with clear error |
| | Recursive Workspace File Tree & Watcher | PARTIALLY IMPLEMENTED | M03 | Immediate root entries in Explorer; full tree M03 |
| **Search & Command** | Inline Find & Replace (`Aa`, Match Count, Next/Prev, Replace/All, `Esc`) | IMPLEMENTED | M02 | Highlights matches without polluting Undo stack |
| | Centralized `CommandRegistry`, `ShortcutManager`, & Command Palette | IMPLEMENTED | M02 | `Ctrl+Shift+P`, `Ctrl+K, S` chord |
| **IDE Panels** | Activity Rail & Resizable/Collapsible Sidebar + Developer Dock | IMPLEMENTED | M02 | `Ctrl+B` & `Ctrl+J`; real event log in `Output` |
| | Dynamic Status Bar | IMPLEMENTED | M02 | File, dirty, Ln/Col, selected, lines/chars, indent, UTF-8, EOL, language, theme |
| | Settings UI (Live Session Preferences) | PARTIALLY IMPLEMENTED | M02/M03 | Live UI bound to `EditorPreferences`; JSON disk persistence M03 |
| **Extensions & Future** | Extensions Hub Foundation & `.vsix` Inspection | UI READY | M02/M05 | Honest empty catalog; VSIX zip manifest reader; host runtime & VS Code capture script M05 |
| | Source Control (`JGit`) | PENDING | M05 | Honest pending UI |
| | Compiler Diagnostics (`JavaCompiler`) & `LSP4J` | PENDING | M03/M04 | Honest pending UI |
| | Neovim RPC Integration | PENDING | Future | `EditorSurface` abstraction ready |
| | Supervisor Reverse-Engineering Requirement | PENDING | Future | Documented in `ROADMAP.md` |
