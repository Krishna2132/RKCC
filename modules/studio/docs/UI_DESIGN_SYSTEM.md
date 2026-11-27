# RKCC Studio — UI Design System (`Midnight Violet`)

## 1. Visual Identity

RKCC Studio uses the **Midnight Violet** dark theme: a low-glare slate surface hierarchy accented with restrained violet highlights, crisp `1px` structural borders, vector-only iconography (Ikonli Codicons + JavaFX `SVGPath`), and disciplined desktop spacing.

## 2. Color Tokens

All tokens are defined in `src/main/resources/rkcc/studio/theme/midnight-violet.css` and mirrored in `StudioTheme.MIDNIGHT_VIOLET`:

| Token | CSS Variable | Hex | Role |
|---|---|---|---|
| Editor Background | `-rkcc-bg-editor` | `#111318` | Primary canvas and code editing surface |
| Sidebar Background | `-rkcc-bg-sidebar` | `#191C23` | Action rows, surface panels, document toolbar, status bar |
| Toolbar Background | `-rkcc-bg-toolbar` | `#20232C` | Top workspace header and shortcut keycaps |
| Elevated Surface | `-rkcc-bg-elevated` | `#252833` | Hover states, tags, and badges |
| Primary Accent | `-rkcc-accent-primary` | `#A78BFA` | Focus rings, active border highlights, caret, icons |
| Secondary Accent | `-rkcc-accent-secondary` | `#C4B5FD` | Hover icon highlights, Welcome heading, theme indicator |
| Primary Text | `-rkcc-text-primary` | `#E4E4E7` | Titles, filenames, primary labels, code text |
| Secondary Text | `-rkcc-text-secondary` | `#9296A5` | Descriptions, file paths, keycap labels, metadata |
| Borders | `-rkcc-border` | `#303441` | `1px` crisp dividers and surface outlines |
| Success | `-rkcc-success` | `#7DD3A5` | Ready status indicator |
| Warning | `-rkcc-warning` | `#FBBF24` | Pending integration indicators and warnings |
| Error | `-rkcc-error` | `#F87171` | Error status indicator |
| Selection | `-rkcc-selection` | `#30283E` | Text selection, active pressed state, primary button fill |

## 3. Typography & Iconography

- **UI Font Stack**: `"Segoe UI", "Inter", "System"` (`13px` base, `28px` brand title, `15px` welcome heading, `11px` metadata/status).
- **Monospace Stack**: `"Consolas", "Cascadia Mono", "JetBrains Mono", "Monospaced"` (`14px` code surface, `13px` line numbers, `11px` paths and shortcut badges).
- **Vector Brand Mark**: `StudioLogo` rendered exclusively with JavaFX vector primitives (`Polygon`, `Rectangle`, `SVGPath`).
- **Vector Navigation Icons**: `org.kordamp.ikonli.codicons.Codicons` (`NEW_FILE`, `GO_TO_FILE`, `FOLDER_OPENED`, `FOLDER`, `FILE_CODE`, `GIT_PULL_REQUEST`, `TERMINAL`, `SAVE`, `SAVE_AS`, `ARROW_LEFT`, `CLOSE`). No emoji icons.

## 4. Design Constraints

- Flat, high-precision IDE layout with minimal radii (`3px`–`4px` on controls, `0px` on shell toolbars and status bar).
- No decorative gradients, no floating card bloat, and no gratuitous animations.
- Accessible text contrast across all background/foreground combinations.
- Responsive container (`maxWidth = 980px`) verified across `1000 x 650` minimum through `1440 x 900` default and maximized windows.
