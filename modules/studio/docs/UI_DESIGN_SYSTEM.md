# RKCC Studio — UI Design System (`Midnight Violet`)

## 1. Visual Identity

RKCC Studio uses the **Midnight Violet** dark theme: a low-glare slate surface hierarchy accented with restrained violet highlights, crisp `1px` structural borders, vector-only iconography (Ikonli Codicons + JavaFX `SVGPath`), and disciplined desktop spacing.

## 2. Color Tokens

All tokens are defined in `src/main/resources/rkcc/studio/theme/midnight-violet.css` and mirrored in `StudioTheme.MIDNIGHT_VIOLET`:

| Token | CSS Variable | Hex | Role |
|---|---|---|---|
| Editor Background | `-rkcc-bg-editor` | `#111318` | Primary canvas, active tab, and code editing surface |
| Sidebar Background | `-rkcc-bg-sidebar` | `#191C23` | Activity rail, sidebar, tab strip, dock, context menus, status bar |
| Toolbar Background | `-rkcc-bg-toolbar` | `#20232C` | Top header, Find/Replace bar, Command Palette container, keycaps |
| Elevated Surface | `-rkcc-bg-elevated` | `#252833` | Hover states, active rail icons, tags, badges |
| Primary Accent | `-rkcc-accent-primary` | `#A78BFA` | Active tab indicator, focus rings, caret, icons |
| Secondary Accent | `-rkcc-accent-secondary` | `#C4B5FD` | Hover icons, dirty markers, Welcome heading, category labels |
| Primary Text | `-rkcc-text-primary` | `#E4E4E7` | Titles, filenames, menu labels, code text |
| Secondary Text | `-rkcc-text-secondary` | `#9296A5` | Descriptions, paths, line numbers, keycaps, output logs |
| Borders | `-rkcc-border` | `#303441` | `1px` crisp dividers, split pane borders, surface outlines |
| Success | `-rkcc-success` | `#7DD3A5` | Ready status indicator |
| Warning | `-rkcc-warning` | `#FBBF24` | Pending integration indicators and chord prompt |
| Error | `-rkcc-error` | `#F87171` | Error status indicator |
| Selection | `-rkcc-selection` | `#30283E` | Text selection, active list rows, pressed states |

## 3. Milestone 03 Workbench Layout

- **Top Header**: Integrated vector mark, 9-menu bar (`Add Folder to Workspace...`, `Find in Files`, `Go to File...`), active single/multi-root workspace badge (`project (+N)`), Command Palette button, Sidebar & Developer Dock toggles.
- **Left Navigation**: `46px` vector `ActivityRail` + resizable/collapsible `SidebarPane` (`220px` min width, `Ctrl+B`) hosting:
  - **Explorer (`ExplorerTreeView`)**: Open Editors list, compact Explorer toolbar (`New File`, `New Folder`, `Expand Folders`, `Collapse All`, `Reveal Active File`, `Show/Hide Hidden`, `Refresh`), lazy multi-root `TreeView` with type-specific Ikonli Codicons and drag-and-drop highlight borders.
  - **Workspace Search (`WorkspaceSearchPane`)**: Query field with `Aa` / `ab` / `.*` toggles, include/exclude glob filters, progress indicator, and grouped match tree.
- **Center Multi-Tab Workspace**: Tab strip with active `#A78BFA` top accent, dynamic `BreadcrumbBar` (`root > path > file.ext` with directory sibling menus), inline docked `FindReplaceBar` & `GoToLineBar`, centered `CommandPaletteOverlay`, and centered `QuickFileSearchOverlay` (`Ctrl+P`).
- **Bottom Developer Dock**: Resizable/collapsible panel (`120px` min height, `Ctrl+J`) with `Problems`, `Output`, `Terminal`, and `Debug Console`.
- **Dynamic Status Bar**: Non-truncating real workspace indicator, active file state, cursor/selection count, line/char totals, indentation, UTF-8 encoding, line ending (`LF`/`CRLF`), language mode, and theme name.
