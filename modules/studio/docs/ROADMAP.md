# RKCC Studio — Development Roadmap

## Milestone 01 — Architecture Review & Desktop Foundation (Current)
- Factual architecture review of `src/java/editor`.
- Isolated Maven module under `modules/studio/` (Java 21, JavaFX 21, RichTextFX, Ikonli, JUnit 5).
- Midnight Violet external CSS design system.
- Native `1440 x 900` (`1000 x 650` min) window with Welcome screen, geometric vector logo, functional New File / Open File / Open Folder / Save actions, honest Recent Projects state, shortcut hints, and status bar.

## Milestone 02 — Workspace Explorer & Multi-Tab RichTextFX Editor (Planned)
- Resizable file explorer sidebar bound to `WorkspaceService`.
- Multi-tab editor host in `rkcc.studio.editor` with dirty-state prompts and split view groundwork.
- Syntax highlighting foundations for Java, C, C++, and Python.

## Milestone 03 — Settings, Command Palette & Diagnostics (Planned)
- Jackson-backed JSON user/workspace settings persistence.
- Searchable command palette (`Ctrl+Shift+P`).
- Integrated `JavaCompiler` / compiler-module diagnostics bridge in `rkcc.studio.diagnostics`.

## Milestone 04 — Language Server Protocol (LSP4J) & Integrated Terminal (Planned)
- LSP4J client wiring for Java, C/C++ (`clangd`), and Python (`pyright` / `pylsp`).
- Embedded PTY/process terminal pane in `rkcc.studio.terminal`.

## Milestone 05 — Git Integration (JGit) & Extension Ecosystem (Planned)
- JGit repository status, branch detection, and diff gutter in `rkcc.studio.git`.
- Extension manifest schema (Jackson) and plugin lifecycle in `rkcc.studio.extensions`.

## Future Specialized Integrations (Pending — Not Yet Implemented)
- **Neovim RPC Integration (`rkcc.studio.neovim`)**: Embedded Neovim process communication over Msgpack-RPC for optional modal editing and buffer synchronization. Currently marked as `Pending` in the UI and roadmap; no Neovim RPC client has been implemented yet.
- **Supervisor Reverse-Engineering Requirement**: Planned study and architectural inspection capability (including bytecode/binary/AST inspection and toolchain reverse-engineering support aligned with RKCC compiler targets) requested by the project supervisor. Currently unimplemented and tracked as a pending future milestone; no reverse-engineering functionality is claimed as complete.
