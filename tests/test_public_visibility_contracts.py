"""Static contract tests — Public repository visibility (proj-1add1ead).

Lock the PUBLIC visibility of repository `agy-remote` without network/gh CLI.
Grounded on docs/devops/PUBLISH_HANDOFF.md + DEPLOYMENT_LOG.md (§4.3.1).
"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOCS_DIR = ROOT / "docs" / "devops"
REPO = "agy-remote"

FENCE_RE = re.compile(r"```[A-Za-z0-9_-]*\s*\n(.*?)```", re.DOTALL)
CONT_RE = re.compile(r"\\\s*\n\s*")
ALLOW_TEXT = ("tanpa", "dilarang", "jangan", "hindari")


def devops_docs():
    return {p.name: p.read_text(encoding="utf-8") for p in sorted(DOCS_DIR.glob("*.md"))}


def logical_lines(text):
    """Join backslash line-continuations so wrapped commands are checked as one unit."""
    return [ln.strip() for ln in CONT_RE.sub(" ", text).splitlines()]


def fenced_commands(text):
    out = []
    for block in FENCE_RE.findall(text):
        for raw in CONT_RE.sub(" ", block).splitlines():
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            out.append(line)
    return out


def create_command_lines(docs):
    found = []
    for name, text in docs.items():
        for line in logical_lines(text):
            if "gh repo create" in line and ("--source" in line or "--remote" in line):
                found.append((name, line))
    return found


def visibility_violations(docs):
    violations = []
    for name, text in docs.items():
        if "--private" in text:
            violations.append(f"{name}: sisa flag --private")
        if re.search(r"--visibility[\s=]+private\b", text):
            violations.append(f"{name}: --visibility private masih ada")
        for line in logical_lines(text):
            if "gh repo create" in line and ("--source" in line or "--remote" in line):
                if "--public" not in line:
                    violations.append(f"{name}: gh repo create tanpa --public")
                if REPO not in line:
                    violations.append(f"{name}: target repo bukan {REPO}")
        for cmd in fenced_commands(text):
            low = cmd.lower()
            if "--force" in cmd and not any(w in low for w in ALLOW_TEXT):
                violations.append(f"{name}: flag --force pada perintah (EC-PUB-05): {cmd[:90]}")
    return violations


class PublicVisibilityContractTest(unittest.TestCase):
    def setUp(self):
        self.docs = devops_docs()
        self.combined = "\n".join(self.docs.values())

    def test_docs_present(self):
        self.assertIn("PUBLISH_HANDOFF.md", self.docs)
        self.assertIn("DEPLOYMENT_LOG.md", self.docs)

    def test_zero_visibility_violations(self):
        self.assertEqual(visibility_violations(self.docs), [])

    def test_every_create_command_is_public_for_agy_remote(self):
        lines = create_command_lines(self.docs)
        self.assertGreaterEqual(len(lines), 2)
        for name, line in lines:
            self.assertIn("--public", line, msg=f"{name}: {line}")
            self.assertIn(REPO, line, msg=f"{name}: {line}")

    def test_edit_command_offers_public_visibility_and_consequences_flag(self):
        self.assertRegex(self.combined, r"gh repo edit[^\n]*--visibility public")
        self.assertIn("--accept-visibility-change-consequences", self.combined)

    def test_proof_command_uses_gh_repo_view_json_visibility(self):
        self.assertRegex(self.combined, r"gh repo view[^\n]*--json[^\n]*visibility")

    def test_no_private_visibility_references(self):
        self.assertNotIn("--private", self.combined)
        self.assertNotRegex(self.combined, r"--visibility[\s=]+private\b")

    def test_pre_publish_full_suite_gate_documented(self):
        self.assertIn("python3 -m unittest discover -s tests", self.combined)

    def test_workflows_never_bootstrap_repo(self):
        for wf in ("build.yml", "release.yml"):
            text = (ROOT / ".github" / "workflows" / wf).read_text(encoding="utf-8")
            self.assertNotIn("gh repo create", text, msg=wf)
            self.assertNotIn("--private", text, msg=wf)

    def test_prd_and_repo_name_consistent(self):
        prd = (ROOT / "PRD_PUBLIC_REPO_PUBLISH.md").read_text(encoding="utf-8")
        self.assertIn(REPO, prd)
        self.assertIn("PUBLIC", prd.upper())
        self.assertTrue((ROOT / "PRD_CI_PUBLISH_PUBLIC_ADDENDUM.md").exists())

    # --- Negative / parity tests: validator must not be a tautology ---
    def test_validator_flags_private_create_command(self):
        bad = {"x.md": "```bash\ngh repo create owner/agy-remote --private --source=. --remote=origin\n```"}
        v = visibility_violations(bad)
        self.assertTrue(any("--private" in x for x in v))
        self.assertTrue(any("tanpa --public" in x for x in v))

    def test_validator_flags_wrong_repo_name(self):
        bad = {"x.md": "```bash\ngh repo create owner/other-repo --public --source=.\n```"}
        self.assertTrue(any("bukan agy-remote" in x for x in visibility_violations(bad)))

    def test_validator_flags_force_push(self):
        bad = {"x.md": "```bash\ngit push --force origin main\n```"}
        self.assertTrue(any("--force" in x for x in visibility_violations(bad)))

    def test_validator_flags_private_visibility_edit(self):
        bad = {"x.md": "gh repo edit owner/agy-remote --visibility private\n"}
        self.assertTrue(any("private" in x for x in visibility_violations(bad)))

    def test_validator_accepts_compliant_sample(self):
        good = {"x.md": (
            "```bash\n"
            "gh repo view owner/agy-remote --json name,visibility,url \\\n"
            "  || gh repo create owner/agy-remote --public --source=. --remote=origin\n"
            "gh repo edit owner/agy-remote --visibility public --accept-visibility-change-consequences\n"
            "git branch -M main && git push -u origin main\n"
            "```\n"
            "# Hindari git push --force\n"
        )}
        self.assertEqual(visibility_violations(good), [])


if __name__ == "__main__":
    unittest.main()
