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

## 3. Milestone 04 Workbench Layout & Syntax Color System

- **Syntax Palette (`midnight-violet.css`)**:
  - Keywords / Tags / Headings: `#C4B5FD` (bold)
  - Strings / Characters: `#7DD3A5`
  - Types / Classes: `#67D4D1`
  - Functions / Attributes / JSON Keys: `#82AAFF`
  - Numbers / Booleans: `#F6C177`
  - Annotations / Escapes: `#FBBF24`
  - Comments: `#858B9C` (italic)
  - Operators: `#D8DEE9`
  - Default Source Text: `#E4E4E7`
- **Editor Surface Aids**:
  - **Custom Gutter**: Right-aligned absolute or relative line numbers + `CHEVRON_DOWN`/`CHEVRON_RIGHT` fold toggles.
  - **Interactive Minimap (`CodeMinimap`)**: Syntax-tinted compact `Canvas` overview with draggable `#A78BFA` viewport lens.
  - **Sticky Scroll (`StickyScrollHeader`)**: Clickable enclosing class/method/section headers pinned cleanly below tabs.
  - **Visual Guides (`EditorGuideCanvas`)**: Visible-paragraph indentation guides, optional column ruler, and space/tab/trailing whitespace glyphs.
  - **Split Editor Groups (`EditorGroupPane`)**: Horizontal & vertical split dividers, independent tab headers (`Split Right`, `Split Down`, `Close Group`), and `#A78BFA` active-group top border accent.
  - **Searchable Overlays**: `LanguagePickerOverlay` (clickable from Status Bar language button) and `SnippetPickerOverlay` (`Ctrl+Space`).
