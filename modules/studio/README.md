# RKCC Studio

RKCC Studio is a modular Java 21 / JavaFX desktop code editor built under `modules/studio/` as the next-generation editing environment for the RKCC project.

## Technology Stack (Milestone 01)

- **JDK**: Java 21 LTS
- **UI Toolkit**: JavaFX `21.0.8` (`javafx-base`, `javafx-graphics`, `javafx-controls`)
- **Code Surface**: RichTextFX `0.11.7`
- **Vector Icons**: Ikonli `12.4.0` (`ikonli-javafx`, `ikonli-codicons-pack`)
- **Build & Launch**: Apache Maven (`javafx-maven-plugin` `0.0.8`)
- **Testing**: JUnit 5 (`junit-jupiter` `5.11.4`)
- **Theme**: External JavaFX CSS (`Midnight Violet`)

## Quick Start

Run verification and tests from `modules/studio/`:

```powershell
cd modules/studio
mvn clean verify
```

Launch RKCC Studio:

```powershell
cd modules/studio
mvn javafx:run
```

## Milestone 01 Scope

- Preserves the legacy Swing editor under `src/java/editor/` untouched.
- Establishes the isolated `modules/studio/` Maven module and package layout.
- Implements the Midnight Violet external CSS design system.
- Provides a native-decorated `1440 x 900` window (`1000 x 650` minimum) with a balanced Welcome screen, geometric vector logo, functional **New File** (`Ctrl+N`), **Open File** (`Ctrl+O`), **Open Folder** (`Ctrl+Shift+O`), **Save** (`Ctrl+S`), honest empty/populated Recent Projects history, keyboard shortcut hints, and a minimal status bar.
- Marks upcoming integrations (Git/JGit, Neovim RPC, LSP, Extensions, Integrated Terminal, JavaCompiler diagnostics) honestly as pending rather than mocking them.

## Documentation Index

- [Development Rules (`AGENTS.md`)](AGENTS.md)
- [Existing Editor Review](docs/EXISTING_EDITOR_REVIEW.md)
- [Architecture](docs/ARCHITECTURE.md)
- [UI Design System](docs/UI_DESIGN_SYSTEM.md)
- [Roadmap](docs/ROADMAP.md)
- [Progress](docs/PROGRESS.md)
- [Work Log](docs/WORK_LOG.md)
