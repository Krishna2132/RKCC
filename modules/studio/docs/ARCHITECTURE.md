# RKCC Studio — Architecture (Milestone 01)

## 1. Module Isolation & Build Structure

RKCC Studio lives in `modules/studio/` as an independent Maven project (`rkcc.studio:rkcc-studio`) targeting Java 21 LTS. Existing code under `src/java/editor/` and compiler modules such as `modules/boolean/` remain untouched.

## 2. Package Boundaries

| Package | Milestone 01 Status | Responsibility |
|---|---|---|
| `rkcc.studio.app` | Active | `StudioLauncher`, `StudioApplication` lifecycle, `StudioMetadata`, global `Scene` accelerators. |
| `rkcc.studio.ui` | Active | Primary views: `MainShell`, `WelcomeView`, and lightweight `QuickDocumentView` (RichTextFX). |
| `rkcc.studio.ui.components` | Active | Vector `StudioLogo`, `ActionRowButton`, `ShortcutBadge`, and `StatusBar`. |
| `rkcc.studio.ui.layout` | Active | `WorkspaceHeader` top bar layout. |
| `rkcc.studio.ui.theme` | Active | `StudioTheme` design tokens and `ThemeManager` external CSS loader. |
| `rkcc.studio.workspace` | Active | `WorkspaceService`, `WorkspaceSummary`, and `RecentEntry` domain logic and UTF-8 I/O. |
| `rkcc.studio.services` | Active | `ServiceRegistry` wiring core services independently from JavaFX UI nodes. |
| `rkcc.studio.settings` | Active | `StudioSettings` defaults/validation and `RecentProjectsStore` local TSV persistence. |
| `rkcc.studio.commands` | Active | `StudioCommand` and `CommandRegistry` decoupling actions and shortcut metadata from controls. |
| `rkcc.studio.editor` | Reserved | Package boundary for future multi-tab buffers, split panes, and syntax highlighting. |
| `rkcc.studio.extensions` | Reserved | Package boundary for future extension manifest loading and plugin lifecycle. |
| `rkcc.studio.terminal` | Reserved | Package boundary for future embedded terminal processes. |
| `rkcc.studio.git` | Reserved | Package boundary for future JGit repository inspection and diffing. |
| `rkcc.studio.neovim` | Reserved | Package boundary for future Neovim RPC client integration. |
| `rkcc.studio.diagnostics` | Reserved | Package boundary for future LSP4J and `JavaCompiler` diagnostics. |

## 3. Separation of Concerns

- **Domain & Persistence (`workspace`, `settings`, `commands`, `services`)**: Pure Java 21 types with zero dependency on JavaFX UI controls, enabling fast headless JUnit 5 verification.
- **Presentation (`ui`, `ui.components`, `ui.layout`, `ui.theme`)**: Receives callbacks and services from `MainShell` and renders state declaratively via external CSS (`midnight-violet.css`).
- **Window Strategy**: Uses native `StageStyle.DECORATED` window chrome (`1440 x 900` default, `1000 x 650` minimum) in Milestone 01 to guarantee reliable OS snapping, DPI scaling, minimizing, maximizing, and resizing.

## 4. Future Integration Readiness

Future milestones will plug into `ServiceRegistry` and `CommandRegistry` without rewriting the application shell:
- **Jackson** for extension manifests and JSON settings serialization.
- **JGit** inside `rkcc.studio.git`.
- **LSP4J** and **`javax.tools.JavaCompiler`** inside `rkcc.studio.diagnostics`.
- **Neovim RPC** inside `rkcc.studio.neovim`.
- **Reverse-engineering tooling** (documented in `ROADMAP.md`) as a dedicated future analysis/inspection milestone once core IDE editing and language pipelines are established.
