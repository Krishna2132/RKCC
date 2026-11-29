# RKCC Studio — Development Roadmap

## Milestone 01 — Architecture Review & Desktop Foundation (Completed)
- Factual architecture review of `src/java/editor`.
- Isolated Maven module under `modules/studio/` (Java 21, JavaFX 21, RichTextFX, Ikonli, JUnit 5).
- Midnight Violet external CSS design system, vector logo, native `1440 x 900` window, and Welcome screen.

## Milestone 02 — Complete IDE Components & Functional Text Editing Engine (Completed)
- Complete 9-menu bar (`File`, `Edit`, `Selection`, `View`, `Go`, `Run`, `Terminal`, `Extensions`, `Help`) with honest planned-milestone labels on unavailable actions.
- RichTextFX editing engine (`RichTextEditorSurface`) decoupled behind `EditorSurface` with line numbers, current-line highlight, word wrap, Tab/Shift+Tab indentation, Enter auto-indent, line operations, comment toggling, and zoom.
- Native OS clipboard (`Cut`, `Copy`, `Paste`, `Select All`) and per-document independent Undo/Redo.
- Multi-tab management (`DocumentManager`, `EditorWorkspacePane`) with dirty indicators, cursor/selection preservation, and unsaved confirmation prompts.
- UTF-8 file I/O preserving `LF`/`CRLF`/`CR` line endings and stripping UTF-8 BOM cleanly.
- Inline Find & Replace, Go to Line, right-click context menu, dynamic Status Bar, Command Palette, Activity Rail, collapsible/resizable Sidebar & Developer Dock, Settings view, and Extensions Hub foundation.

## Milestone 03 — Advanced File Explorer & Intelligent Workspace Management (Completed)
- Multi-root workspace lifecycle (`WorkspaceModel`, `WorkspaceManager`, `Add/Remove Folder`, unsaved confirmation on workspace switch/close).
- Lazy hierarchical `ExplorerTreeView` with context menus, sorting, hidden-file toggle, file-type icons, active highlight, tooltips, keyboard navigation (`F2`, `Delete`, `Ctrl+C/X/V`, `F5`), and internal + external drag-and-drop.
- Real Java NIO `FileOperationService` with Windows filename validation, recursion/self-move guards, Recycle Bin deletion (`Desktop.moveToTrash`), and open-document path rebasing.
- Debounced `FileWatcherService` (`WatchService`) with safe reload and dirty-buffer conflict resolution.
- `QuickFileSearchOverlay` (`Ctrl+P`), background `WorkspaceSearchPane` (`Ctrl+Shift+F`), dynamic `BreadcrumbBar`, `SessionPersistenceService`, and scoped `StudioExtensionContext`.

## Milestone 04 — Syntax Highlighting, Language Server Protocol (LSP4J), Run & Integrated Terminal (Planned)
- Language syntax highlighting and Jackson-backed JSON settings + `JavaCompiler` diagnostics integration.
- LSP4J client wiring (`Go to Definition`, `Go to References`, `Go to Symbol`) for Java, C/C++, and Python.
- Split Editor, Workspace Replace preview, real OS PTY integrated terminal (`Terminal` menu & dock), and Run/Debug configurations.

## Milestone 05 — Git Integration (JGit) & Extension Ecosystem (Planned)
- JGit repository status, branch detection, and diff gutter (`Source Control`).
- **VS Code Extension Capture & Manifest Compatibility**: Dedicated script for capturing VS Code extensions (supervisor requirement), Jackson-based manifest processing, local extension installation from `.vsix`, and compatible studio extension host runtime.

## Future Specialized Integrations (Pending — Not Yet Implemented)
- **Neovim RPC Integration (`rkcc.studio.neovim`)**: Embedded Neovim Msgpack-RPC integration leveraging the `EditorSurface` / `DocumentModel` abstraction.
- **Supervisor Reverse-Engineering Requirement**: Planned analysis/inspection capabilities aligned with RKCC compiler targets; tracked as a future milestone and not claimed as implemented.
