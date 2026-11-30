#!/usr/bin/env python3
"""RKCC Studio — VS Code Extension Capture Script.

Safely discovers locally installed VS Code extensions across standard VS Code,
VS Code Insiders, VS Code CLI, and explicitly supplied extension directories,
extracts read-only manifest metadata, analyzes preliminary compatibility, and
emits a versioned JSON or CSV inventory without executing third-party code.
"""

from __future__ import annotations

import os
import platform
import shutil
import subprocess
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

SCHEMA_VERSION = "1.0.0"
MAX_MANIFEST_BYTES = 2 * 1024 * 1024
MAX_NLS_BYTES = 1024 * 1024
CLI_TIMEOUT_SECONDS = 15


@dataclass(frozen=True)
class DiscoverySourceInfo:
    source_id: str
    source_type: str
    location: str
    available: bool
    discovered_count: int = 0
    notes: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "sourceId": self.source_id,
            "sourceType": self.source_type,
            "location": self.location,
            "available": self.available,
            "discoveredCount": self.discovered_count,
            "notes": self.notes,
        }


@dataclass
class DiscoveredLocation:
    extension_dir: Path | None
    source_type: str
    cli_identifier: str | None = None
    cli_version: str | None = None
    extra_cli_versions: list[str] = field(default_factory=list)


def current_platform_name() -> str:
    system = platform.system().lower()
    if system == "windows":
        return "windows"
    if system == "darwin":
        return "macos"
    return system or "linux"


def default_vscode_extensions_dir() -> Path:
    return Path.home() / ".vscode" / "extensions"


def default_insiders_extensions_dir() -> Path:
    return Path.home() / ".vscode-insiders" / "extensions"


def default_inventory_output_path() -> Path:
    system = current_platform_name()
    if system == "windows":
        base = os.environ.get("LOCALAPPDATA")
        root = Path(base) if base else (Path.home() / "AppData" / "Local")
        return root / "RKCCStudio" / "extensions" / "inventories" / "extensions-inventory.json"
    if system == "macos":
        return (
            Path.home()
            / "Library"
            / "Application Support"
            / "RKCCStudio"
            / "extensions"
            / "inventories"
            / "extensions-inventory.json"
        )
    xdg_data = os.environ.get("XDG_DATA_HOME")
    root = Path(xdg_data) if xdg_data else (Path.home() / ".local" / "share")
    return root / "rkcc-studio" / "extensions" / "inventories" / "extensions-inventory.json"


def resolve_vscode_cli_executable() -> str | None:
    for candidate in ("code.cmd", "code") if os.name == "nt" else ("code",):
        resolved = shutil.which(candidate)
        if resolved:
            return resolved
    return None


def discover_via_vscode_cli(
    warnings: list[str],
    cli_executable: str | None = None,
) -> tuple[DiscoverySourceInfo, dict[str, list[str]]]:
    """Query `code --list-extensions --show-versions` without invoking a shell."""
    exe = cli_executable or resolve_vscode_cli_executable()
    command_label = "code --list-extensions --show-versions"
    if not exe:
        warnings.append("VS Code CLI (`code`) was not found on PATH; falling back to directory scan.")
        return (
            DiscoverySourceInfo(
                source_id="vscode-cli",
                source_type="VSCODE_CLI",
                location=command_label,
                available=False,
                discovered_count=0,
                notes="VS Code CLI executable not found on PATH.",
            ),
            {},
        )

    try:
        completed = subprocess.run(
            [exe, "--list-extensions", "--show-versions"],
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=CLI_TIMEOUT_SECONDS,
            shell=False,
            check=False,
        )
    except OSError as exc:
        msg = f"Failed to execute VS Code CLI: {exc}"
        warnings.append(msg)
        return (
            DiscoverySourceInfo(
                source_id="vscode-cli",
                source_type="VSCODE_CLI",
                location=command_label,
                available=False,
                discovered_count=0,
                notes=msg,
            ),
            {},
        )
    except subprocess.TimeoutExpired:
        msg = f"VS Code CLI timed out after {CLI_TIMEOUT_SECONDS}s."
        warnings.append(msg)
        return (
            DiscoverySourceInfo(
                source_id="vscode-cli",
                source_type="VSCODE_CLI",
                location=command_label,
                available=False,
                discovered_count=0,
                notes=msg,
            ),
            {},
        )

    if completed.returncode != 0:
        stderr_preview = (completed.stderr or "").strip()
        msg = f"VS Code CLI exited with code {completed.returncode}"
        if stderr_preview:
            msg += f": {stderr_preview}"
        warnings.append(msg)
        return (
            DiscoverySourceInfo(
                source_id="vscode-cli",
                source_type="VSCODE_CLI",
                location=command_label,
                available=False,
                discovered_count=0,
                notes=msg,
            ),
            {},
        )

    cli_versions: dict[str, list[str]] = {}
    count = 0
    for raw_line in completed.stdout.splitlines():
        line = raw_line.strip()
        if not line or "@" not in line:
            continue
        ext_id, version = line.rsplit("@", 1)
        ext_id_norm = ext_id.strip().lower()
        ver_norm = version.strip()
        if not ext_id_norm or not ver_norm:
            continue
        cli_versions.setdefault(ext_id_norm, [])
        if ver_norm not in cli_versions[ext_id_norm]:
            cli_versions[ext_id_norm].append(ver_norm)
        count += 1

    return (
        DiscoverySourceInfo(
            source_id="vscode-cli",
            source_type="VSCODE_CLI",
            location=command_label,
            available=True,
            discovered_count=count,
            notes=f"Listed {count} extension entries via VS Code CLI.",
        ),
        cli_versions,
    )


def scan_extensions_directory(
    directory: Path,
    source_id: str,
    source_type: str,
    warnings: list[str],
    errors: list[str],
) -> tuple[DiscoverySourceInfo, list[DiscoveredLocation]]:
    """Read-only scan of an extensions directory for candidate extension folders."""
    resolved_label = str(directory)
    if not directory.exists():
        warnings.append(f"Extensions directory does not exist: {resolved_label}")
        return (
            DiscoverySourceInfo(
                source_id=source_id,
                source_type=source_type,
                location=resolved_label,
                available=False,
                discovered_count=0,
                notes="Directory does not exist.",
            ),
            [],
        )
    if not directory.is_dir():
        msg = f"Extensions path is not a directory: {resolved_label}"
        errors.append(msg)
        return (
            DiscoverySourceInfo(
                source_id=source_id,
                source_type=source_type,
                location=resolved_label,
                available=False,
                discovered_count=0,
                notes="Path is not a directory.",
            ),
            [],
        )

    locations: list[DiscoveredLocation] = []
    try:
        entries = sorted(directory.iterdir(), key=lambda p: p.name.lower())
    except PermissionError as exc:
        msg = f"Permission denied reading extensions directory {resolved_label}: {exc}"
        errors.append(msg)
        return (
            DiscoverySourceInfo(
                source_id=source_id,
                source_type=source_type,
                location=resolved_label,
                available=False,
                discovered_count=0,
                notes="Permission denied.",
            ),
            [],
        )
    except OSError as exc:
        msg = f"Error reading extensions directory {resolved_label}: {exc}"
        errors.append(msg)
        return (
            DiscoverySourceInfo(
                source_id=source_id,
                source_type=source_type,
                location=resolved_label,
                available=False,
                discovered_count=0,
                notes=str(exc),
            ),
            [],
        )

    for entry in entries:
        try:
            if not entry.is_dir():
                continue
        except OSError as exc:
            warnings.append(f"Skipping unreadable entry {entry}: {exc}")
            continue
        # VS Code keeps transient UUID staging directories prefixed with '.' without package.json.
        if entry.name.startswith(".") and not (entry / "package.json").is_file():
            continue
        locations.append(DiscoveredLocation(extension_dir=entry, source_type=source_type))

    note = (
        "Directory is empty."
        if not locations
        else f"Discovered {len(locations)} candidate extension directories."
    )
    if not locations:
        warnings.append(f"No extension folders found in directory: {resolved_label}")
    return (
        DiscoverySourceInfo(
            source_id=source_id,
            source_type=source_type,
            location=resolved_label,
            available=True,
            discovered_count=len(locations),
            notes=note,
        ),
        locations,
    )
