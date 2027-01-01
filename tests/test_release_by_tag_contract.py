"""Static contract tests for D-01..D-08 (release APK lengkap berdasarkan tag).

Mengunci:
  D-01  semua actions/checkout@v7 di release.yml terkunci ke refs/tags/<tag> + fetch-depth: 0
  D-02  RELEASE_SHA berasal dari `git rev-parse --verify <tag>^{commit}` (output job contracts)
  D-03  `gh release create --verify-tag` + guard `git ls-remote --tags origin` fail-closed
  D-05  PREV_TAG memakai `git tag --merged`
  D-07  warning auto-allocated versionCode di release notes
  D-08  flag parity `--auto-allocate` pada semua invocasi resolve_release.py
"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RELEASE_WF = ROOT / ".github" / "workflows" / "release.yml"
NOTES_SCRIPT = ROOT / ".github" / "scripts" / "generate_release_notes.py"


def _checkout_blocks(text):
    lines = text.split("\n")
    pat = re.compile(r"^(\s*)(-\s+)?uses:\s*actions/checkout@v7\s*$")
    blocks = []
    i = 0
    while i < len(lines):
        m = pat.match(lines[i])
        if not m:
            i += 1
            continue
        uses_indent = len(m.group(1)) + len(m.group(2) or "")
        j = i + 1
        body = []
        while j < len(lines):
            l = lines[j]
            if l.strip() == "":
                body.append(l)
                j += 1
                continue
            if len(l) - len(l.lstrip()) < uses_indent:
                break
            body.append(l)
            j += 1
        blocks.append("\n".join(body))
        i = j
    return blocks


def _resolve_invocations(text):
    lines = text.split("\n")
    invocations = []
    i = 0
    while i < len(lines):
        if "resolve_release.py" in lines[i]:
            chunk = [lines[i]]
            j = i
            while chunk[-1].rstrip().endswith("\\") and j + 1 < len(lines):
                j += 1
                chunk.append(lines[j])
            invocations.append("\n".join(chunk))
            i = j + 1
        else:
            i += 1
    return invocations


class ReleaseByTagContractTest(unittest.TestCase):
    def setUp(self):
        self.raw = RELEASE_WF.read_text(encoding="utf-8")
        self.notes = NOTES_SCRIPT.read_text(encoding="utf-8")

    # D-01
    def test_d01_all_checkouts_pinned_to_tag_ref_and_full_history(self):
        blocks = _checkout_blocks(self.raw)
        self.assertGreaterEqual(len(blocks), 5, "release.yml harus punya >= 5 checkout")
        for idx, block in enumerate(blocks):
            self.assertIn(
                "ref: refs/tags/",
                block,
                f"checkout #{idx + 1} belum dikunci ke refs/tags/<tag>",
            )
            self.assertIn(
                "fetch-depth: 0",
                block,
                f"checkout #{idx + 1} belum fetch-depth: 0",
            )

    def test_d01_negative_checkout_without_ref_fails_closed(self):
        sample = "      - name: Checkout\n        uses: actions/checkout@v7\n        with:\n          fetch-depth: 0\n"
        blocks = _checkout_blocks(sample)
        self.assertEqual(len(blocks), 1)
        self.assertNotIn("ref: refs/tags/", blocks[0])

    # D-02
    def test_d02_release_sha_derived_from_tag_not_branch_sha(self):
        self.assertNotIn("RELEASE_SHA: ${{ github.sha }}", self.raw)
        self.assertIn("needs.contracts.outputs.release_sha", self.raw)
        self.assertIn("release_sha: ${{ steps.release_sha.outputs.release_sha }}", self.raw)
        self.assertIn("git rev-parse --verify", self.raw)
        self.assertIn("^{commit}", self.raw)
        self.assertIn("Verify release SHA matches tag (push-tag guard)", self.raw)

    # D-03
    def test_d03_verify_tag_and_ls_remote_guard(self):
        self.assertIn("--verify-tag", self.raw)
        self.assertIn("git ls-remote --tags origin", self.raw)
        self.assertIn("Verify tag exists on origin (fail-closed)", self.raw)

    # D-05
    def test_d05_prev_tag_uses_merged_into_release_sha(self):
        self.assertIn("git tag --merged", self.raw)
        self.assertIn('${RELEASE_SHA}', self.raw)

    # D-07
    def test_d07_auto_allocated_warning_prefixed_in_notes(self):
        self.assertIn("auto-allocated versionCode", self.notes)
        self.assertIn("WARNING", self.notes)
        self.assertIn('version_code_source == "auto-allocated"', self.notes)

    # D-08
    def test_d08_resolve_release_flag_parity(self):
        invocations = _resolve_invocations(self.raw)
        self.assertGreaterEqual(len(invocations), 2, "harus ada >= 2 invocasi resolve_release.py")
        for inv in invocations:
            self.assertIn("--tag", inv, f"invocasi tanpa --tag: {inv}")
            self.assertIn(
                "--auto-allocate",
                inv,
                f"flag parity dilanggar (--auto-allocate hilang): {inv}",
            )


if __name__ == "__main__":
    unittest.main()
