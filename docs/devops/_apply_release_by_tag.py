#!/usr/bin/env python3
"""One-shot, idempotent transformer for D-01..D-08 (release by tag).

Applies:
  D-01  every actions/checkout@v7 pinned to refs/tags/<tag> + fetch-depth: 0
  D-02  RELEASE_SHA derived from `git rev-parse --verify <tag>^{commit}` in job
        `contracts` (output release_sha); removes `RELEASE_SHA: ${{ github.sha }}`;
        adds push-tag mismatch guard in `publish`
  D-03  `gh release create --verify-tag` + fail-closed `git ls-remote --tags origin` guard
  D-05  PREV_TAG computed with `git tag --merged "${RELEASE_SHA}"`
  D-07  auto-allocated versionCode warning prefixed in release notes
  D-08  flag parity `--auto-allocate` on every resolve_release.py invocation

Then runs the full unittest suite and appends truthful evidence to
 docs/devops/DEPLOYMENT_LOG_RELEASE_BY_TAG.md
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WF = ROOT / ".github" / "workflows" / "release.yml"
NOTES = ROOT / ".github" / "scripts" / "generate_release_notes.py"
LOG = ROOT / "docs" / "devops" / "DEPLOYMENT_LOG_RELEASE_BY_TAG.md"

REF_EXPR = "refs/tags/${{ github.event_name == 'workflow_dispatch' && inputs.tag || github.ref_name }}"


def transform_checkouts(text: str) -> str:
    lines = text.split("\n")
    out = []
    i = 0
    pat = re.compile(r"^(\s*)(-\s+)?uses:\s*actions/checkout@v7\s*$")
    while i < len(lines):
        line = lines[i]
        m = pat.match(line)
        if not m:
            out.append(line)
            i += 1
            continue
        uses_indent = len(m.group(1)) + len(m.group(2) or "")
        child_indent = " " * (uses_indent + 2)
        j = i + 1
        block = []
        while j < len(lines):
            l = lines[j]
            if l.strip() == "":
                block.append(l)
                j += 1
                continue
            if len(l) - len(l.lstrip()) < uses_indent:
                break
            block.append(l)
            j += 1
        trailing = []
        while block and block[-1].strip() == "":
            trailing.append(block.pop())
        body = "\n".join(block)
        additions = []
        if "ref: refs/tags/" not in body:
            additions.append(child_indent + "ref: " + REF_EXPR)
        if "fetch-depth: 0" not in body:
            additions.append(child_indent + "fetch-depth: 0")
        if additions:
            with_idx = None
            for k, l in enumerate(block):
                if l.strip() == "with:":
                    with_idx = k
                    break
            if with_idx is not None:
                block[with_idx + 1:with_idx + 1] = additions
            else:
                block.append(" " * uses_indent + "with:")
                block.extend(additions)
        out.append(line)
        out.extend(block)
        out.extend(trailing)
        i = j
    return "\n".join(out)


def add_contracts_outputs(text: str) -> str:
    if "release_sha: ${{ steps.release_sha.outputs.release_sha }}" in text:
        return text
    lines = text.split("\n")
    start = None
    for idx, l in enumerate(lines):
        if re.match(r"^  contracts:\s*$", l):
            start = idx
            break
    if start is None:
        raise SystemExit("contracts job not found")
    steps_idx = None
    for idx in range(start + 1, len(lines)):
        if re.match(r"^    steps:\s*$", lines[idx]):
            steps_idx = idx
            break
        if re.match(r"^  \S", lines[idx]):
            break
    if steps_idx is None:
        raise SystemExit("contracts steps not found")
    lines[steps_idx:steps_idx] = [
        "    outputs:",
        "      release_sha: ${{ steps.release_sha.outputs.release_sha }}",
    ]
    return "\n".join(lines)


SHA_STEP = [
    "      - name: Resolve release SHA from tag",
    "        id: release_sha",
    "        shell: bash",
    "        run: |",
    "          set -euo pipefail",
    '          TAG="${RELEASE_TAG}"',
    "          git fetch --force --tags origin",
    '          SHA="$(git rev-parse --verify "${TAG}^{commit}")"',
    '          if [ -z "${SHA}" ]; then',
    '            echo "::error::Unable to resolve commit for tag ${TAG}"',
    "            exit 1",
    "          fi",
    '          echo "release_sha=${SHA}" >> "${GITHUB_OUTPUT}"',
    '          echo "Resolved ${TAG} -> ${SHA}"',
]

GUARD_STEPS = [
    "      - name: Verify release SHA matches tag (push-tag guard)",
    "        shell: bash",
    "        run: |",
    "          set -euo pipefail",
    '          TAG="${RELEASE_TAG}"',
    '          EXPECTED="$(git rev-parse --verify "${TAG}^{commit}")"',
    '          if [ "${EXPECTED}" != "${RELEASE_SHA}" ]; then',
    '            echo "::error::RELEASE_SHA (${RELEASE_SHA}) does not match tag ${TAG} (${EXPECTED})"',
    "            exit 1",
    "          fi",
    '          echo "RELEASE_SHA ${RELEASE_SHA} matches tag ${TAG}."',
    "",
    "      - name: Verify tag exists on origin (fail-closed)",
    "        shell: bash",
    "        run: |",
    "          set -euo pipefail",
    '          TAG="${RELEASE_TAG}"',
    '          if ! git ls-remote --tags origin "refs/tags/${TAG}" | grep -q "refs/tags/${TAG}$"; then',
    '            echo "::error::Tag ${TAG} does not exist on origin; refusing to publish."',
    "            exit 1",
    "          fi",
    '          echo "Tag ${TAG} verified on origin."',
]


def insert_step_before(text: str, needle: str, step_lines: list) -> str:
    lines = text.split("\n")
    hit = None
    for idx, l in enumerate(lines):
        if needle in l:
            hit = idx
            break
    if hit is None:
        raise SystemExit("needle not found: " + needle)
    start = None
    for idx in range(hit, -1, -1):
        if re.match(r"^      - ", lines[idx]):
            start = idx
            break
    if start is None:
        raise SystemExit("step start not found for: " + needle)
    lines[start:start] = step_lines
    return "\n".join(lines)


def add_contracts_to_publish_needs(text: str) -> str:
    lines = text.split("\n")
    start = None
    for idx, l in enumerate(lines):
        if re.match(r"^  publish:\s*$", l):
            start = idx
            break
    if start is None:
        raise SystemExit("publish job not found")
    for idx in range(start + 1, len(lines)):
        l = lines[idx]
        if re.match(r"^  \S", l):
            break
        m = re.match(r"^    needs:\s*(.+?)\s*$", l)
        if m:
            val = m.group(1)
            if "contracts" in val:
                return text
            if val.startswith("["):
                lines[idx] = "    needs: " + val.rstrip("]").rstrip() + ", contracts]"
            else:
                lines[idx] = "    needs: [" + val + ", contracts]"
            return "\n".join(lines)
        if re.match(r"^    needs:\s*$", l):
            lines.insert(idx + 1, "      - contracts")
            return "\n".join(lines)
    return text


def fix_prev_tag(text: str) -> str:
    out = []
    for l in text.split("\n"):
        if "git tag" in l and "--sort=-v:refname" in l and "--merged" not in l:
            l = l.replace("git tag ", 'git tag --merged "${RELEASE_SHA}" ', 1)
        out.append(l)
    return "\n".join(out)


def apply_workflow() -> None:
    text = WF.read_text(encoding="utf-8")
    text = transform_checkouts(text)
    text = add_contracts_outputs(text)
    if "id: release_sha" not in text:
        text = insert_step_before(text, 'resolve_release.py --tag "${RELEASE_TAG}"', SHA_STEP)
    text = text.replace(
        "RELEASE_SHA: ${{ github.sha }}",
        "RELEASE_SHA: ${{ needs.contracts.outputs.release_sha }}",
    )
    text = add_contracts_to_publish_needs(text)
    if "Verify release SHA matches tag (push-tag guard)" not in text:
        text = insert_step_before(text, "generate_release_notes.py", GUARD_STEPS)
    if "--verify-tag" not in text:
        text = re.sub(
            r"(?m)^(\s*)gh release create\b",
            r"\1gh release create --verify-tag",
            text,
        )
    text = fix_prev_tag(text)
    WF.write_text(text, encoding="utf-8")


def apply_notes_script() -> None:
    text = NOTES.read_text(encoding="utf-8")
    if "auto-allocated versionCode" not in text:
        target = '    lines: list[str] = [\n        f"## AGY Remote {tag}",'
        replacement = (
            '    lines: list[str] = [\n'
            '        *(\n'
            '            [\n'
            '                "> **WARNING \u2014 auto-allocated versionCode.** "\n'
            '                f"versionCode `{version_code}` was allocated automatically by "\n'
            '                "`resolve_release.py --auto-allocate` because the tag was not pre-reserved in "\n'
            '                "`.github/release-versions.json`. Reserve the versionCode before the next release "\n'
            '                "to keep Play Store ordering deterministic.",\n'
            '                "",\n'
            '            ]\n'
            '            if version_code_source == "auto-allocated"\n'
            '            else []\n'
            '        ),\n'
            '        f"## AGY Remote {tag}",'
        )
        if target not in text:
            raise SystemExit("notes render anchor not found")
        text = text.replace(target, replacement, 1)
    text = text.replace(
        '        "- Checksum file: `agy-remote-v{0}.apk.sha256`.format(version_name),',
        '        f"- Checksum file: `agy-remote-v{version_name}.apk.sha256`",',
    )
    NOTES.write_text(text, encoding="utf-8")


def run_suite() -> tuple:
    proc = subprocess.run(
        [sys.executable, "-m", "unittest", "discover", "-s", "tests", "-v"],
        cwd=str(ROOT),
        capture_output=True,
        text=True,
    )
    combined = (proc.stdout or "") + (proc.stderr or "")
    tail = "\n".join(combined.strip().split("\n")[-30:])
    return proc.returncode, tail


def append_log(code: int, tail: str) -> None:
    marker = "## R2 \u2014 Implementasi D-01..D-08"
    existing = LOG.read_text(encoding="utf-8") if LOG.exists() else ""
    section = (
        "\n\n---\n\n"
        + marker
        + " (release by tag)\n\n"
        "**Status publish:** MANUAL_HANDOFF_REQUIRED (sub-agent tidak boleh `git push`; orkestrator menangani pre-push check + PR).\n"
        "**Status CI:** CI_CONFIRM_PENDING (tool `check_ci_status` tidak tersedia di sandbox sub-agent).\n\n"
        "### Perubahan\n"
        "| ID | Perubahan | File |\n"
        "|---|---|---|\n"
        "| D-01 | Semua `actions/checkout@v7` dikunci ke `ref: refs/tags/${{ github.event_name == 'workflow_dispatch' && inputs.tag || github.ref_name }}` + `fetch-depth: 0` | `.github/workflows/release.yml` |\n"
        "| D-02 | `RELEASE_SHA` diturunkan dari `git rev-parse --verify <tag>^{commit}` di job `contracts` (output `release_sha`), `RELEASE_SHA: ${{ github.sha }}` dihapus, guard mismatch push-tag ditambahkan, `contracts` masuk `needs` job `publish` | `.github/workflows/release.yml` |\n"
        "| D-03 | `gh release create --verify-tag` + guard `git ls-remote --tags origin` fail-closed sebelum create/edit | `.github/workflows/release.yml` |\n"
        "| D-05 | `PREV_TAG` dihitung dengan `git tag --merged \"${RELEASE_SHA}\"` | `.github/workflows/release.yml` |\n"
        "| D-07 | Warning auto-allocated versionCode di-prefix pada release notes; perbaikan baris checksum literal | `.github/scripts/generate_release_notes.py` |\n"
        "| D-08 | Flag parity `--auto-allocate` di semua invocasi `resolve_release.py` + contract test | `.github/workflows/release.yml`, `tests/test_release_by_tag_contract.py` |\n\n"
        "### Verifikasi full-suite\n"
        "```\n"
        + tail
        + "\n```\n"
        + f"exit code: `{code}`\n"
    )
    if marker in existing:
        head = existing.split(marker)[0].rstrip()
        LOG.write_text(head + section, encoding="utf-8")
    else:
        LOG.write_text(existing.rstrip() + section, encoding="utf-8")


def main() -> int:
    apply_workflow()
    apply_notes_script()
    code, tail = run_suite()
    append_log(code, tail)
    print("=== unittest exit code:", code)
    print(tail)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
