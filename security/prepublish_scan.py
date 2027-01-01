#!/usr/bin/env python3
"""Pre-publish secret & hygiene scanner for agy-remote (go-public gate).

Scans every tracked and untracked-unignored file in the repository for
hardcoded credentials, private keys, keystores, URL-embedded credentials,
and internal-only artifacts that must not be published to a public remote.

Never prints matched secret values; only rule name + file:line.

Run: python3 security/prepublish_scan.py
Exit 0 = no High/Critical findings; 1 = findings present.
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

SECRET_PATTERNS = [
    ("private_key_block", re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----")),
    ("github_token", re.compile(r"\bgh[pousr]_[A-Za-z0-9]{20,}")),
    ("github_pat", re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}")),
    ("aws_access_key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ("google_api_key", re.compile(r"\bAIza[0-9A-Za-z_\-]{20,}")),
    ("google_oauth_secret", re.compile(r"\bGOCSPX-[A-Za-z0-9_\-]{10,}")),
    ("slack_token", re.compile(r"\bxox[baprs]-[A-Za-z0-9\-]{10,}")),
    ("sk_token", re.compile(r"(?<![A-Za-z0-9])sk-[A-Za-z0-9_\-]{16,}")),
    ("url_basic_auth", re.compile(r"https?://[^/\s:@\"']+:[^/\s@\"']+@")),
    ("bearer_literal", re.compile(r"(?i)\bBearer\s+[A-Za-z0-9._\-]{16,}")),
    ("generic_secret_assignment", re.compile(
        r"(?i)\b(api[_-]?key|secret|password|passwd|token|credential)\b"
        r"\s*[:=]\s*[\"'][^\"'\s]{8,}[\"']")),
]

CONFIG_UNQUOTED_PATTERN = re.compile(
    r"(?i)^\s*(api[_-]?key|secret|password|passwd|token|credential|signing\.password|storePassword|keyPassword)"
    r"\s*[:=]\s*\S{6,}"
)
CONFIG_EXTS = {".properties", ".yml", ".yaml", ".env", ".cfg", ".ini"}

SENSITIVE_FILE_PATTERNS = [
    re.compile(r"(^|/)\.env(\.[^/]*)?$"),
    re.compile(r"(^|/)id_(rsa|dsa|ecdsa|ed25519)(\.pub)?$"),
    re.compile(r"\.(jks|keystore|p12|pfx|pem|key|ppk)$"),
    re.compile(r"(^|/)(credentials|service[-_]?account[^/]*)\.json$"),
    re.compile(r"(^|/)keystore\.properties$"),
    re.compile(r"(^|/)local\.properties$"),
]

INTERNAL_ONLY_PATTERNS = [
    ("sandbox_logs", re.compile(r"^\.sandbox-logs/")),
    ("internal_meta_logs", re.compile(r"^security/internal_logs/")),
]

# Negative-test fixtures that legitimately contain credential-looking literals.
# Key: (relative_path, rule_name) -> exact substring that MUST be present on the
# matched line for the suppression to apply. If the line changes, the finding
# re-appears automatically (fail-closed). Every suppression is printed so the
# allowlist stays auditable.
FIXTURE_GUARDS = {
    # BookmarkUrlValidatorTest asserts that URLs carrying userinfo are NOT
    # bookmarkable; the literal below is a synthetic negative-test fixture.
    (
        "app/src/test/java/com/agy/remote/data/BookmarkUrlValidatorTest.kt",
        "url_basic_auth",
    ): "user:pass@antigravity.google.com",
}

SUPPRESSED: list[tuple[str, str, int]] = []

TEXT_EXTS = {".md", ".txt", ".yml", ".yaml", ".json", ".kt", ".kts", ".xml",
              ".py", ".properties", ".pro", ".log", ".gradle", ".gitignore", ".gitkeep", ""}
MAX_BYTES = 2_000_000


def git_files():
    tracked = subprocess.run(
        ["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, check=True
    ).stdout.decode("utf-8", "replace")
    untracked = subprocess.run(
        ["git", "ls-files", "-o", "--exclude-standard", "-z"],
        cwd=ROOT, capture_output=True, check=True,
    ).stdout.decode("utf-8", "replace")
    return [p for p in tracked.split("\0") if p], [p for p in untracked.split("\0") if p]


def is_text(path: Path) -> bool:
    if path.suffix.lower() in TEXT_EXTS:
        return True
    try:
        chunk = path.read_bytes()[:4096]
    except OSError:
        return False
    return b"\0" not in chunk


def scan_file(rel: str) -> list[tuple[str, str, int]]:
    p = ROOT / rel
    findings = []
    if not p.is_file():
        return findings
    try:
        if p.stat().st_size > MAX_BYTES:
            return findings
    except OSError:
        return findings
    for pat in SENSITIVE_FILE_PATTERNS:
        if pat.search(rel):
            findings.append(("HIGH", "sensitive_filename", 0))
    for sev, pat in INTERNAL_ONLY_PATTERNS:
        if pat.search(rel):
            findings.append((sev.upper(), pat.pattern, 0))
    if not is_text(p):
        return findings
    try:
        lines = p.read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError:
        return findings
    for idx, line in enumerate(lines, 1):
        for rule, pat in SECRET_PATTERNS:
            if pat.search(line):
                guard = FIXTURE_GUARDS.get((rel, rule))
                if guard and guard in line:
                    SUPPRESSED.append((rel, rule, idx))
                    continue
                findings.append(("HIGH", rule, idx))
        if p.suffix.lower() in CONFIG_EXTS and CONFIG_UNQUOTED_PATTERN.search(line):
            findings.append(("HIGH", "config_secret_unquoted", idx))
    return findings


def main() -> int:
    SUPPRESSED.clear()
    tracked, untracked = git_files()
    findings = []
    internal_dirs = {}
    for rel in tracked + untracked:
        for sev, rule, line in scan_file(rel):
            if sev in ("HIGH", "CRITICAL"):
                findings.append((sev, rel, rule, line))
            else:
                internal_dirs.setdefault(rel.split("/")[0] + "/" + rel.split("/")[1] if "/" in rel else rel, set()).add(sev)
    print(f"tracked_files={len(tracked)} untracked_files={len(untracked)}")
    print(f"gitignore_present={(ROOT / '.gitignore').is_file()}")
    if findings:
        print("SECRET/HYGIENE FINDINGS:")
        for sev, rel, rule, line in findings:
            loc = f"{rel}:{line}" if line else rel
            print(f"  [{sev}] {rule} -> {loc}")
    else:
        print("SECRET/HYGIENE FINDINGS: none")
    print(f"suppressed_fixture_matches={len(SUPPRESSED)}")
    for rel, rule, line in SUPPRESSED:
        print(f"  [SUPPRESSED-FIXTURE] {rule} -> {rel}:{line}")
    # Internal-only artifact classes (information disclosure risk, not credentials)
    tracked_internal = [r for r in tracked if r.startswith('.sandbox-logs/')]
    print(f"tracked_sandbox_logs={len(tracked_internal)}")
    if tracked_internal:
        print("  [MEDIUM] internal_sandbox_logs tracked in git: " + ", ".join(sorted(tracked_internal)))
    # Workflow secret interpolation audit (informational)
    wf_hits = []
    for wf in sorted((ROOT / '.github' / 'workflows').glob('*.yml')):
        txt = wf.read_text(encoding='utf-8', errors='replace')
        if 'secrets.' in txt:
            n = len(re.findall(r'secrets\.[A-Za-z0-9_]+', txt))
            wf_hits.append(f"{wf.name}:{n}")
    print("workflow_secret_refs=" + (",".join(wf_hits) if wf_hits else "none"))
    # History gate (SEC-PUB-01): .sandbox-logs must never appear in ANY commit,
    # not just the current tree. Fail-closed until history is rewritten (orphan/squash).
    history_logs = []
    try:
        import subprocess
        hist = subprocess.run(
            ["git", "log", "--all", "--name-only", "--pretty=format:", "--", ".sandbox-logs"],
            capture_output=True, text=True, check=False, cwd=str(ROOT)
        )
        history_logs = sorted({p.strip() for p in hist.stdout.splitlines() if p.strip()})
    except Exception as exc:
        print(f"history_scan_error={exc}")
        history_logs = ["<history-scan-error>"]
    print(f"history_sandbox_logs_entries={len(history_logs)}")
    if history_logs:
        print("  [HIGH] internal_sandbox_logs present in git history: " + ", ".join(history_logs))
    return 1 if (findings or history_logs) else 0


if __name__ == "__main__":
    sys.exit(main())
