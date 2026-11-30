# RKCC Studio — Extension Contribution Compatibility (Milestone 04)

## 1. Current Extension API Surface (`StudioExtensionContext`)

`rkcc.studio.extensions.StudioExtensionContext` provides a permission-scoped integration boundary without granting extensions unrestricted filesystem delete/overwrite access or requiring core editor edits:

- **Read-Only Workspace & Document State**: Active `WorkspaceModel` snapshot, active `DocumentSnapshot`, and change subscriptions.
- **Command Registration**: `registerWorkspaceCommand(StudioCommand)` integrated cleanly into `CommandRegistry` & `CommandPaletteOverlay`.
- **Language Contributions**: `registerLanguage(LanguageDefinition)` registers custom language IDs, file extensions, filenames, shebang markers, comment/bracket rules, indentation configuration, and `SyntaxTokenizer` directly into `LanguageRegistry`.
- **Snippet Contributions**: `registerSnippet(CodeSnippet)` adds custom prefixed snippets with placeholder stops into `SnippetRegistry`.
- **Custom File Associations**: `registerFileTypeAssociation(extension, LanguageMode)`.

## 2. Preparation for VS Code Extension Capture & Integration (Milestone 05+)

The supervisor's upcoming milestone introduces capturing and integrating VS Code extensions. The Milestone 04 boundaries map cleanly to VS Code's contribution model (`package.json` `contributes`):

| VS Code `contributes` Key | Potential Mapping in RKCC Studio | Runtime / Host Requirement |
|---|---|---|
| `contributes.languages` | Maps cleanly to `LanguageDefinition` (IDs, extensions, filenames, comment/bracket/indent JSON configs) | Declarative JSON ingestion only (no arbitrary JS needed) |
| `contributes.snippets` | Maps cleanly to `CodeSnippet` / `SnippetRegistry` (`prefix`, `body`, `$1`/`$0` placeholders) | Declarative JSON ingestion only |
| `contributes.themes` | Declarative CSS variable / palette token overrides planned alongside `ThemeManager` | Declarative theme parser planned (M05) |
| `contributes.grammars` (TextMate) | Adapter needed to translate TextMate `.tmLanguage.json` regex scopes to `SyntaxTokenizer` | TextMate/Oniguruma grammar adapter planned (M05) |
| `contributes.commands` / `keybindings` | Maps to `StudioCommand` / `CommandRegistry` + `ShortcutManager` | Static descriptors loadable; handler logic needs host runtime |
| Activation events & imperative JS/TS APIs (`vscode.*`) | **Not supported yet** — requires isolated extension host runtime / IPC bridge | Future extension host runtime (M05+); no third-party JS/VSIX code is executed in Milestone 04 |

## 3. Honesty Guarantee

In Milestone 04, `.vsix` inspection in `ExtensionsHubView` remains strictly read-only archive/manifest metadata inspection. No third-party extension code is executed and VS Code TextMate/JS compatibility is not claimed until implemented and verified.
