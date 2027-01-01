#!/usr/bin/env python3
"""Generate the GitHub Release body for AGY Remote (Python 3 stdlib only).

Design (ADR-006 Addendum A):
  - `render_release_notes()` is a PURE function (no I/O, no env, no clock) so it can be
    unit-tested deterministically.
  - The CLI is FAIL-CLOSED: any missing/invalid required input exits 1 with a message on
    stderr and never writes a partial notes file.
  - Changelog entries follow Conventional Commits (type(scope)!: subject); unknown types
    are grouped under "Other Changes" instead of being dropped.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

CONVENTIONAL_RE = re.compile(
    r"^(?P<type>[A-Za-z]+)(?:\((?P<scope>[^()\s]+)\))?(?P<breaking>!)?:\s(?P<subject>\S.*)$"
)
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
SEMVER_RE = re.compile(r"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$")

GROUP_ORDER = [
    ("feat", "Features"),
    ("fix", "Bug Fixes"),
    ("perf", "Performance"),
    ("refactor", "Refactoring"),
    ("docs", "Documentation"),
    ("test", "Tests"),
    ("build", "Build System"),
    ("ci", "Continuous Integration"),
    ("revert", "Reverts"),
]
OTHER_GROUP = "Other Changes"
BREAKING_GROUP = "\u26a0 BREAKING CHANGES"


class ReleaseNotesError(ValueError):
    """Raised when release notes inputs are missing or invalid (fail-closed)."""


def parse_changelog(text: str) -> list[dict[str, str]]:
    """Parse `git log --pretty=format:%s` output into Conventional Commit records."""
    entries: list[dict[str, str]] = []
    for raw_line in (text or "").splitlines():
        line = raw_line.strip()
        if not line:
            continue
        match = CONVENTIONAL_RE.match(line)
        if not match:
            entries.append(
                {"type": "chore", "scope": "", "breaking": "false", "subject": line, "raw": line}
            )
            continue
        entries.append(
            {
                "type": match.group("type").lower(),
                "scope": (match.group("scope") or "").strip(),
                "breaking": "true" if match.group("breaking") else "false",
                "subject": match.group("subject").strip(),
                "raw": line,
            }
        )
    return entries


def group_entries(entries: list[dict[str, str]]) -> list[tuple[str, list[str]]]:
    buckets: dict[str, list[str]] = {}
    for entry in entries:
        label = dict(GROUP_ORDER).get(entry["type"], OTHER_GROUP)
        scope = f"**{entry['scope']}:** " if entry["scope"] else ""
        buckets.setdefault(label, []).append(f"- {scope}{entry['subject']}")
        if entry["breaking"] == "true":
            buckets.setdefault(BREAKING_GROUP, []).append(f"- {entry['raw']}")

    ordered: list[tuple[str, list[str]]] = []
    for _, title in GROUP_ORDER:
        if buckets.get(title):
            ordered.append((title, buckets.pop(title)))
    if buckets.get(BREAKING_GROUP):
        ordered.append((BREAKING_GROUP, buckets.pop(BREAKING_GROUP)))
    for title in sorted(buckets):
        ordered.append((title, buckets[title]))
    return ordered


# --- Fail-closed exception identity (stable across repeated module loads) ---------
# Loader berbasis importlib (mis. harness statis) dapat meng-exec file ini lebih
# dari sekali; setiap eksekusi akan membuat objek kelas ReleaseNotesError baru
# sehingga `except <module>.ReleaseNotesError` / assertRaises tidak cocok dan
# error fail-closed bocor sebagai ERROR, bukan sebagai penolakan yang tertangkap.
# Kanonikalisasi kelas pada registry process-wide agar SEMUA load melempar tipe
# exception yang sama.
import builtins as _builtins

_NOTES_ERROR_REGISTRY = getattr(_builtins, "_agy_release_notes_registry", None)
if _NOTES_ERROR_REGISTRY is None:
    _NOTES_ERROR_REGISTRY = {}
    _builtins._agy_release_notes_registry = _NOTES_ERROR_REGISTRY
ReleaseNotesError = _NOTES_ERROR_REGISTRY.setdefault("ReleaseNotesError", ReleaseNotesError)


def render_release_notes(
    tag: str,
    version_name: str,
    version_code: int,
    version_code_source: str,
    apk_sha256: str,
    entries: list[dict[str, str]],
) -> str:
    """Pure renderer: deterministic output for identical inputs."""
    if not SEMVER_RE.match(version_name or ""):
        raise ReleaseNotesError(f"versionName '{version_name}' is not strict SemVer.")
    if isinstance(version_code, bool) or not isinstance(version_code, int) or version_code < 1:
        raise ReleaseNotesError(f"versionCode must be a positive integer, got {version_code!r}.")
    if not SHA256_RE.match((apk_sha256 or "").strip().lower()):
        raise ReleaseNotesError("apk_sha256 must be a 64-character lowercase hex digest.")
    if not entries:
        raise ReleaseNotesError("Changelog is empty; refusing to publish a release without notes.")

    lines: list[str] = [
        *(
            [
                "> **WARNING — auto-allocated versionCode.** "
                f"versionCode `{version_code}` was allocated automatically by "
                "`resolve_release.py --auto-allocate` because the tag was not pre-reserved in "
                "`.github/release-versions.json`. Reserve the versionCode before the next release "
                "to keep Play Store ordering deterministic.",
                "",
            ]
            if version_code_source == "auto-allocated"
            else []
        ),
        f"## AGY Remote {tag}",
        "",
        f"Signed release APK built from tag `{tag}` and verified by the ADR-006 gates "
        "(version parity, SHA-256 checksum, apksigner certificate pin).",
        "",
        "### Artifact",
        "",
        f"- APK: `agy-remote-v{version_name}.apk`",
        f"- versionName: `{version_name}`",
        f"- versionCode: `{version_code}` (source: `{version_code_source}`)",
        f"- SHA-256: `{apk_sha256.strip().lower()}`",
        f"- Checksum file: `agy-remote-v{version_name}.apk.sha256`",
        "",
        "### Changelog",
        "",
    ]
    for title, items in group_entries(entries):
        lines.append(f"#### {title}")
        lines.extend(items)
        lines.append("")
    lines.append("---")
    lines.append("_Generated by `.github/scripts/generate_release_notes.py` (Conventional Commits)._")
    return "\n".join(lines).rstrip() + "\n"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Generate AGY Remote release notes (fail-closed)")
    parser.add_argument("--tag", required=True, help="Release tag, e.g. v1.0.0")
    parser.add_argument("--version-name", required=True, help="Strict SemVer versionName")
    parser.add_argument("--version-code", required=True, help="Resolved versionCode")
    parser.add_argument(
        "--version-code-source",
        default="reserved",
        choices=["reserved", "auto-allocated"],
        help="Origin of the versionCode (mirrors resolve_release.py output)",
    )
    parser.add_argument("--apk-sha256", required=True, help="SHA-256 of the release APK")
    parser.add_argument(
        "--changelog-file",
        default=None,
        help="File with one commit subject per line (git log --pretty=format:%%s). "
             "Defaults to stdin.",
    )
    parser.add_argument(
        "--output",
        default="release-notes.md",
        help="Output path for the rendered notes",
    )
    args = parser.parse_args(argv)

    try:
        tag = (args.tag or "").strip()
        if not tag.startswith("v"):
            raise ReleaseNotesError(f"Tag '{tag}' must start with 'v'.")
        code = int(str(args.version_code).strip())
        if args.changelog_file:
            changelog = Path(args.changelog_file).read_text(encoding="utf-8")
        else:
            changelog = sys.stdin.read()
        entries = parse_changelog(changelog)
        notes = render_release_notes(
            tag=tag,
            version_name=args.version_name.strip(),
            version_code=code,
            version_code_source=args.version_code_source,
            apk_sha256=args.apk_sha256,
            entries=entries,
        )
        Path(args.output).write_text(notes, encoding="utf-8")
        print(f"Wrote release notes to {args.output} ({len(entries)} changelog entries).")
        return 0
    except (ReleaseNotesError, OSError, ValueError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
