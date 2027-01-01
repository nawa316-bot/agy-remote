"""T-R3-04 static contract guards — F-01 / F-02 / F-03 + R-A6 (stdlib-only, dual-mode safe).

Proyek : agy-remote (proj-cbcfddd5)
Owner  : QA (hanya menulis di tests/ dan docs/qa/).
Scope  : docs/PRD_RELEASE_BY_TAG_REPLAN_R3.md §1 (F-01..F-03, R-A6)
         EC-R3-03, EC-R3-04, EC-R3-06, EC-R3-07, EC-R3-08, EC-R3-09
         ep-43c10823 (gate identitas artefak wajib fail-closed), ep-c5685add (flag parity).

Guard yang diuji:
  (a) cert SHA-256 pin FAIL-CLOSED (bukan opsional saat vars.* kosong)
  (b) release notes memuat field wajib (versionCode, source, SHA-256) + 400 char pertama objektif
  (c) cross-assertion metadata APK (apkanalyzer) vs needs.contracts.outputs.*
  (d) flag parity resolve_release.py lintas job
"""

from __future__ import annotations

import importlib.util
import re
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from workflow_dag_utils import (  # noqa: E402
    extract_resolve_release_invocations,
    load_workflow,
)

RELEASE_WF = ROOT / ".github" / "workflows" / "release.yml"
NOTES_SCRIPT = ROOT / ".github" / "scripts" / "generate_release_notes.py"

FAIL_OPEN_PIN_RE = re.compile(r'if\s+\[\s*-n\s+"\$\{?EXPECTED_CERT_SHA256\}?"\s*\]')
EMPTY_PIN_RE = re.compile(r'-z\s+"\$\{?EXPECTED_CERT_SHA256\}?"')


def _load_notes_module():
    spec = importlib.util.spec_from_file_location("generate_release_notes", NOTES_SCRIPT)
    assert spec is not None and spec.loader is not None
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def _step(name_fragment: str) -> dict:
    wf = load_workflow(RELEASE_WF)
    for job in (wf.get("jobs") or {}).values():
        for step in job.get("steps") or []:
            if isinstance(step, dict) and name_fragment in str(step.get("name", "")):
                return step
    raise AssertionError(f"step dengan nama mengandung '{name_fragment}' tidak ditemukan di release.yml")


def _step_text(name_fragment: str) -> str:
    return str(_step(name_fragment).get("run", ""))


def cert_pin_fail_open_violations(text: str) -> list[str]:
    """Kembalikan daftar pelanggaran fail-closed pada gate cert pin (murni, mudah diuji negatif)."""
    violations: list[str] = []
    if FAIL_OPEN_PIN_RE.search(text):
        violations.append(
            "fail-open: `if [ -n \"${EXPECTED_CERT_SHA256}\" ]` melewati gate saat var kosong"
        )
    if not EMPTY_PIN_RE.search(text):
        violations.append(
            "tidak ada penolakan eksplisit (`-z \"${EXPECTED_CERT_SHA256}\"` -> exit non-zero) saat pin kosong"
        )
    if "::error::" not in text:
        violations.append("tidak ada annotation ::error:: pada mismatch/kosong")
    if "exit 1" not in text:
        violations.append("tidak ada `exit 1` pada jalur mismatch")
    return violations


class CertPinFailClosedGuardTest(unittest.TestCase):
    """EC-R3-03 / EC-R3-04 / F-01: gate identitas signer wajib fail-closed."""

    def test_ec_r3_03_real_verify_step_is_fail_closed(self):
        violations = cert_pin_fail_open_violations(_step_text("Verify checksum"))
        self.assertEqual([], violations, "; ".join(violations))

    def test_ec_r3_03_negative_fail_open_fixture_rejected(self):
        fixture = (
            'CERT_OUTPUT=$(apksigner verify --print-certs "app.apk")\n'
            'echo "${CERT_OUTPUT}"\n'
            'if [ -n "${EXPECTED_CERT_SHA256}" ]; then\n'
            '  echo "${CERT_OUTPUT}" | grep -iF "${EXPECTED_CERT_SHA256}" >/dev/null\n'
            'fi\n'
        )
        violations = cert_pin_fail_open_violations(fixture)
        self.assertGreaterEqual(len(violations), 2, violations)
        self.assertTrue(any("fail-open" in v for v in violations), violations)

    def test_ec_r3_03_positive_fail_closed_fixture_accepted(self):
        fixture = (
            'if [ -z "${EXPECTED_CERT_SHA256}" ]; then\n'
            '  echo "::error::cert pin kosong" >&2\n'
            '  exit 1\n'
            'fi\n'
            'if ! echo "${CERT_OUTPUT}" | grep -iF "${EXPECTED_CERT_SHA256}" >/dev/null; then\n'
            '  echo "::error::cert mismatch" >&2\n'
            '  exit 1\n'
            'fi\n'
        )
        self.assertEqual([], cert_pin_fail_open_violations(fixture))

    def test_ec_r3_04_expected_cert_pin_is_declared_via_env(self):
        env = _step("Verify checksum").get("env") or {}
        self.assertIn("EXPECTED_CERT_SHA256", env)
        self.assertIn("vars.", str(env["EXPECTED_CERT_SHA256"]))


class MetadataCrossAssertionGuardTest(unittest.TestCase):
    """F-03 / EC-R3-08: metadata APK di-assert silang terhadap outputs job contracts."""

    def test_f03_apk_manifest_compared_to_contracts_outputs(self):
        text = _step_text("Verify checksum")
        for token in (
            "apkanalyzer",
            "manifest application-id",
            "manifest version-code",
            "manifest version-name",
        ):
            self.assertIn(token, text)
        self.assertRegex(text, r'ACTUAL_APP_ID[^\n]*EXPECTED_APP_ID')
        self.assertRegex(text, r'ACTUAL_VERSION_CODE[^\n]*EXPECTED_VERSION_CODE')
        self.assertRegex(text, r'ACTUAL_VERSION_NAME[^\n]*EXPECTED_VERSION_NAME')
        self.assertIn("::error::", text)
        self.assertIn("exit 1", text)

    def test_f03_expected_values_are_wired_from_contracts_job_outputs(self):
        wf = load_workflow(RELEASE_WF)
        self.assertIn("verify-metadata", wf["jobs"])
        needs = wf["jobs"]["verify-metadata"].get("needs") or []
        if isinstance(needs, str):
            needs = [needs]
        self.assertIn("contracts", list(needs))
        env = _step("Verify checksum").get("env") or {}
        self.assertIn("needs.contracts.outputs.application_id", str(env.get("EXPECTED_APP_ID", "")))
        self.assertIn("needs.contracts.outputs.version_code", str(env.get("EXPECTED_VERSION_CODE", "")))
        self.assertIn("needs.contracts.outputs.version_name", str(env.get("EXPECTED_VERSION_NAME", "")))

    def test_f03_negative_fixture_missing_cross_assertion_rejected(self):
        fixture = (
            'ACTUAL_APP_ID=$(apkanalyzer manifest application-id app.apk)\n'
            'ACTUAL_VERSION_NAME=$(apkanalyzer manifest version-name app.apk)\n'
            'echo "checked"\n'
        )
        self.assertNotRegex(fixture, r'ACTUAL_APP_ID[^\n]*EXPECTED_APP_ID')
        self.assertNotIn("exit 1", fixture)


class ReleaseNotesRequiredFieldsGuardTest(unittest.TestCase):
    """F-02 / EC-R3-06 / EC-R3-07: field wajib notes + 400 karakter pertama objektif."""

    SHA = "a" * 64
    ENTRIES = [
        {
            "type": "feat",
            "scope": "release",
            "breaking": "false",
            "subject": "build release apk from tag",
            "raw": "feat(release): build release apk from tag",
        },
        {
            "type": "fix",
            "scope": "",
            "breaking": "true",
            "subject": "drop legacy flag",
            "raw": "fix!: drop legacy flag",
        },
    ]

    def _render(self, **overrides):
        module = _load_notes_module()
        kwargs = {
            "tag": "v1.0.0",
            "version_name": "1.0.0",
            "version_code": 1,
            "version_code_source": "reserved",
            "apk_sha256": self.SHA,
            "entries": self.ENTRIES,
        }
        kwargs.update(overrides)
        return module.render_release_notes(**kwargs)

    def test_ec_r3_06_notes_contain_mandatory_fields(self):
        notes = self._render(version_code=7)
        self.assertIn("v1.0.0", notes)
        self.assertRegex(notes, r"versionCode:\s*`7`")
        self.assertIn("source: `reserved`", notes)
        self.assertIn(f"SHA-256: `{self.SHA}`", notes)
        self.assertIn("agy-remote-v1.0.0.apk.sha256", notes)

    def test_ec_r3_07_auto_allocated_source_flagged_in_first_400_chars(self):
        notes = self._render(version_code_source="auto-allocated", version_code=42)
        head = notes[:400]
        self.assertIn("WARNING", head)
        self.assertIn("auto-allocated", head)
        self.assertIn("source: `auto-allocated`", notes)
        self.assertRegex(notes, r"versionCode:\s*`42`")
        # Reserved: 400 karakter pertama tetap memuat identitas rilis.
        reserved_head = self._render()[:400]
        self.assertIn("AGY Remote v1.0.0", reserved_head)
        self.assertNotIn("WARNING", reserved_head)

    def test_ec_r3_06_missing_or_invalid_inputs_fail_closed(self):
        module = _load_notes_module()
        with self.assertRaises(module.ReleaseNotesError):
            self._render(apk_sha256="not-a-sha")
        with self.assertRaises(module.ReleaseNotesError):
            self._render(entries=[])
        with self.assertRaises(module.ReleaseNotesError):
            self._render(version_code=0)
        with self.assertRaises(module.ReleaseNotesError):
            self._render(version_name="1.0")

    def test_release_yml_passes_all_mandatory_note_inputs(self):
        text = RELEASE_WF.read_text(encoding="utf-8")
        for flag in (
            "--tag",
            "--version-name",
            "--version-code",
            "--version-code-source",
            "--apk-sha256",
            "--changelog-file",
            "--output",
        ):
            self.assertIn(flag, text, f"release.yml tidak meneruskan {flag} ke generate_release_notes.py")


class ResolveReleaseFlagParityR3Test(unittest.TestCase):
    """R-A6 / EC-R3-09: seluruh invokasi resolve_release.py berbagi flag wajib identik."""

    REQUIRED = {"--tag", "--auto-allocate"}
    ALLOWED_EXTRA = {"--verify-metadata"}

    def test_ec_r3_09_every_invocation_keeps_required_flags(self):
        wf = load_workflow(RELEASE_WF)
        invocations = extract_resolve_release_invocations(wf)
        self.assertGreaterEqual(len(invocations), 2, f"invokasi ditemukan: {invocations}")
        for inv in invocations:
            flags = set(inv["flags"])
            self.assertTrue(self.REQUIRED <= flags, f"flags {sorted(flags)} kurang {sorted(self.REQUIRED - flags)}")
            self.assertTrue(
                (flags - self.REQUIRED) <= self.ALLOWED_EXTRA,
                f"flag tak terduga pada invokasi: {sorted(flags - self.REQUIRED - self.ALLOWED_EXTRA)}",
            )

    def test_ec_r3_09_negative_fixture_missing_auto_allocate_detected(self):
        module_path = HERE / "workflow_dag_utils.py"
        self.assertTrue(module_path.is_file())
        from workflow_dag_utils import parse_workflow_text, resolve_release_flag_parity_violations

        fixture = parse_workflow_text(
            """name: Neg Parity
jobs:
  contracts:
    runs-on: ubuntu-latest
    steps:
      - name: A
        run: |
          python3 .github/scripts/resolve_release.py --tag "$TAG" --auto-allocate
  verify-metadata:
    runs-on: ubuntu-latest
    steps:
      - name: B
        run: |
          python3 .github/scripts/resolve_release.py --tag "$TAG"
"""
        )
        self.assertTrue(resolve_release_flag_parity_violations(fixture, required_flags=("--auto-allocate",), enforce_identical_set=False))


if __name__ == "__main__":
    unittest.main()
