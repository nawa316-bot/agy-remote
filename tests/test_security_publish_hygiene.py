#!/usr/bin/env python3
"""Pre-publish public-repository security gate — agy-remote (proj-1add1ead).

Security contract for publishing a PUBLIC repository
(PRD_PUBLIC_REPO_PUBLISH.md: US-PUB-02, FR-PUB-02.1, EC-PUB-04).

Blocking conditions enforced (fail-closed):
  1. No internal-only artifacts (.sandbox-logs/, security/internal_logs/) tracked in git.
  2. Root .gitignore exists and covers secret-bearing file classes.
  3. No .env / keystore / private-key / credentials file tracked.
  4. security/prepublish_scan.py exits 0 (no unsuppressed literal credential).
  5. No secret literal in `git log --all -p` history (documented fixture guarded).

Run: python3 -m unittest tests.test_security_publish_hygiene -v
"""
from __future__ import annotations

import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from security.prepublish_scan import SECRET_PATTERNS  # noqa: E402

INTERNAL_PREFIXES = (".sandbox-logs/", "security/internal_logs/")
SENSITIVE_SUFFIXES = (".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".ppk", ".env")
SENSITIVE_NAMES = {"credentials.json", "keystore.properties", "local.properties"}
SSH_KEY_PREFIXES = ("id_rsa", "id_dsa", "id_ecdsa", "id_ed25519")
REQUIRED_GITIGNORE_ENTRIES = (
    ".sandbox-logs/",
    "security/internal_logs/",
    ".env",
    "*.jks",
    "*.keystore",
    "local.properties",
)
# Documented synthetic negative-test fixture (BookmarkUrlValidator rejects URL userinfo).
FIXTURE_GUARD = "user:pass@antigravity.google.com"


def _git(*args: str) -> str:
    proc = subprocess.run(["git", *args], cwd=ROOT, capture_output=True)
    if proc.returncode != 0:
        raise AssertionError(
            f"git {' '.join(args)} failed (exit={proc.returncode}): "
            + proc.stderr.decode("utf-8", "replace")
        )
    return proc.stdout.decode("utf-8", "replace")


def tracked_files() -> list[str]:
    return [p for p in _git("ls-files", "-z").split("\0") if p]


class PublishHygieneSecurityTest(unittest.TestCase):
    def test_no_internal_only_artifacts_tracked(self):
        leaks = [f for f in tracked_files() if f.startswith(INTERNAL_PREFIXES)]
        self.assertEqual(
            [],
            leaks,
            "Artefak internal tidak boleh dipublikasikan ke repo PUBLIC. "
            "Remediasi (devops): git rm -r --cached .sandbox-logs security/internal_logs "
            "lalu amend/re-commit, dan tambahkan ke .gitignore.",
        )

    def test_gitignore_guards_secret_classes(self):
        path = ROOT / ".gitignore"
        self.assertTrue(
            path.is_file(),
            ".gitignore root wajib ada sebelum repository dipublikasikan sebagai public.",
        )
        body = path.read_text(encoding="utf-8", errors="replace")
        missing = [entry for entry in REQUIRED_GITIGNORE_ENTRIES if entry not in body]
        self.assertEqual([], missing, f"Entri .gitignore yang belum ada: {missing}")

    def test_no_sensitive_files_tracked(self):
        bad = []
        for rel in tracked_files():
            name = rel.rsplit("/", 1)[-1]
            if (
                name in SENSITIVE_NAMES
                or name.startswith(".env")
                or name.startswith(SSH_KEY_PREFIXES)
                or rel.lower().endswith(SENSITIVE_SUFFIXES)
            ):
                bad.append(rel)
        self.assertEqual([], bad, "Kelas berkas pembawa secret ter-track di git.")

    def test_prepublish_scanner_reports_no_literal_secret(self):
        proc = subprocess.run(
            [sys.executable, "security/prepublish_scan.py"],
            cwd=ROOT,
            capture_output=True,
            text=True,
        )
        self.assertEqual(
            0,
            proc.returncode,
            "prepublish_scan.py menemukan temuan HIGH/CRITICAL:\n" + proc.stdout + proc.stderr,
        )

    def test_git_history_contains_no_secret_literal(self):
        patch = _git("log", "--all", "--no-color", "--unified=0", "-p")
        hits: set[str] = set()
        for line in patch.splitlines():
            if not line.startswith("+") or len(line) > 2000:
                continue
            body = line[1:]
            if FIXTURE_GUARD in body:
                continue
            for rule, pattern in SECRET_PATTERNS:
                if pattern.search(body):
                    hits.add(rule)
        self.assertEqual(
            set(),
            hits,
            f"Pola secret ditemukan di riwayat git: {sorted(hits)}",
        )


if __name__ == "__main__":
    unittest.main()
