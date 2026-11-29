# RKCC Studio — Architecture (Milestone 03)

## 1. Module Isolation & Build Structure

RKCC Studio lives in `modules/studio/` as an independent Maven project (`rkcc.studio:rkcc-studio`) targeting Java 21 LTS. Legacy code under `src/java/editor/` and compiler modules such as `modules/boolean/` remain untouched.

## 2. Package Boundaries

| Package | Status | Key Types & Responsibility |
|---|---|---|
| `rkcc.studio.app` | Active | `StudioLauncher`, `StudioApplication` (multi-window + CLI workspace/file launch), `StudioMetadata`. |
| `rkcc.studio.editor` | Active | Engine-independent editing model & pure operations: `EditorSurface`, `DocumentModel` (with path rebase & disk reload), `DocumentManager`, `LineEnding`, `LanguageMode`, `TextEditOperations`, `SearchEngine`. |
| `rkcc.studio.ui.editor` | Active | `RichTextEditorSurface` adapting RichTextFX `CodeArea` to `EditorSurface`, OS clipboard, context menu, external reload sync, and `UndoUtils.plainTextUndoManager`. |
| `rkcc.studio.ui` | Active | `MainShell`, `EditorWorkspacePane` (multi-tab host + dirty prompts + jump-to-location), `WelcomeView`, `ExtensionsHubView`, `SettingsView`. |
| `rkcc.studio.ui.components` | Active | `StudioLogo`, `ActionRowButton`, `ShortcutBadge`, `StatusBar`, `FindReplaceBar`, `GoToLineBar`, `CommandPaletteOverlay`, `QuickFileSearchOverlay`, `BreadcrumbBar`, `FileIconProvider`. |
| `rkcc.studio.ui.layout` | Active | `WorkspaceHeader`, `StudioMenuBar`, `ActivityRail`, `SidebarPane`, `ExplorerTreeView`, `WorkspaceSearchPane`, `DeveloperDock`. |
| `rkcc.studio.ui.theme` | Active | `StudioTheme` tokens and `ThemeManager` external CSS loader. |
| `rkcc.studio.commands` | Active | `StudioCommands`, `StudioCommand`, `CommandRegistry`, `ShortcutManager` (centralized dispatch + `Ctrl+K, S` / `Ctrl+K, Ctrl+O` chords + Explorer-scoped bindings). |
| `rkcc.studio.workspace` | Active | `WorkspaceModel`, `WorkspaceManager`, `WorkspaceService`, `FileSystemService`, `FileOperationService`, `FileTreeModel`, `FileWatcherService`, `FileDocumentData`, `WorkspaceSummary`, `RecentEntry`. |
| `rkcc.studio.search` | Active | `QuickFileSearchService` (`Ctrl+P` index & ranking), `WorkspaceSearchService` (background multi-file regex/glob search with cancellation). |
| `rkcc.studio.settings` | Active | `StudioSettings`, `EditorPreferences`, `RecentProjectsStore`, `SessionState`, `SessionPersistenceService`. |
| `rkcc.studio.services` | Active | `ServiceRegistry`, `NotificationService` (real timestamped event log + status updates). |
| `rkcc.studio.extensions` | Foundation | `ExtensionEntry`, `ExtensionCatalogService`, `StudioExtensionContext` (permission-scoped read-only workspace/document API). |
| `rkcc.studio.terminal` | Reserved | Planned Milestone 04 PTY/process terminal integration. |
| `rkcc.studio.git` | Reserved | Planned Milestone 05 JGit integration. |
| `rkcc.studio.neovim` | Reserved | Planned future Neovim RPC client integration. |
| `rkcc.studio.diagnostics` | Reserved | Planned Milestone 04 `JavaCompiler` and LSP4J diagnostics integration. |

## 3. Decoupling for Future Integrations

- **Neovim Readiness**: `DocumentModel`, `DocumentManager`, `TextEditOperations`, and `SearchEngine` have zero JavaFX node dependencies, and UI commands operate against `EditorSurface`, enabling an alternate Neovim-backed surface in future milestones without rewriting menus, tabs, or shortcuts.
- **Single-Path Command Execution**: Menus, keyboard shortcuts (`ShortcutManager`), right-click context menus, and `CommandPaletteOverlay` all invoke `CommandRegistry` using `StudioCommands` IDs so business logic is never duplicated.
- **Per-Document Undo Isolation**: Each open `DocumentModel` binds to its own `RichTextEditorSurface` with `UndoUtils.plainTextUndoManager`, preserving independent undo/redo stacks, caret offsets, and selections across tab switches and isolating search-highlight styling from undo history.
