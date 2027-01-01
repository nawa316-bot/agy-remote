"""T-R2-05 static contract guards — dual-mode (PyYAML + stdlib fallback).

Proyek : agy-remote (proj-cbcfddd5)
Owner  : QA (hanya menulis di tests/ dan docs/qa/).
Scope  : docs/PRD_RELEASE_BY_TAG_REPLAN_R2.md T-R2-05 + D-08 (R-A6) + ep-e20f5fc7
         + ep-c5685add + ep-495ddf2b (Dual-Mode YAML Parser Parity).

Empat guard yang diuji (semua helper terstruktur di tests/workflow_dag_utils.py,
stdlib-only, tanpa ketergantungan wajib PyYAML):
  (a) duplicate YAML key per mapping (V-01: dua blok `outputs:` di job contracts)
  (b) duplicate `needs` entries (V-02: `- contracts` dua kali di job publish)
  (c) run-step env parity (V-03: ${RELEASE_TAG}/${RELEASE_SHA} tanpa env step)
  (d) flag parity R-A6 (`--auto-allocate` & himpunan flag resolve_release.py)

Setiap skenario dijalankan pada mode 'stdlib' (selalu) dan 'pyyaml' (bila PyYAML
terpasang), plus subprocess test yang memblokir `yaml` untuk membuktikan fallback
stdlib tetap hijau di job CI `contracts` yang tanpa PyYAML.
"""

from __future__ import annotations

import os
import subprocess
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
if HERE not in sys.path:
    sys.path.insert(0, HERE)

try:  # PyYAML opsional — tidak pernah hard-require
    import yaml as _yaml  # type: ignore
except Exception:  # pragma: no cover - tergantung environment
    _yaml = None

from workflow_dag_utils import (  # noqa: E402
    duplicate_needs_violations,
    extract_resolve_release_invocations,
    find_duplicate_keys,
    parse_workflow_text,
    resolve_release_flag_parity_violations,
    run_step_env_parity_violations,
    shell_vars_in_script,
    step_env_allowed_vars,
)

RELEASE_YML = os.path.join(ROOT, ".github", "workflows", "release.yml")
BUILD_YML = os.path.join(ROOT, ".github", "workflows", "build.yml")


def _normalize_bool_keys(node):
    if isinstance(node, dict):
        out = {}
        for key, value in node.items():
            if key is True and "on" not in node:
                key = "on"
            elif key is False and "off" not in node:
                key = "off"
            out[key] = _normalize_bool_keys(value)
        return out
    if isinstance(node, list):
        return [_normalize_bool_keys(item) for item in node]
    return node


def parse_both_modes(text: str) -> list[tuple[str, dict]]:
    """Selalu sertakan stdlib; sertakan pyyaml bila tersedia."""
    out: list[tuple[str, dict]] = []
    if _yaml is not None:
        out.append(("pyyaml", _normalize_bool_keys(_yaml.safe_load(text))))
    out.append(("stdlib", parse_workflow_text(text)))
    return out


def _read(path: str) -> str:
    with open(path, "r", encoding="utf-8") as fh:
        return fh.read()


VALID_WORKFLOW = """name: R2 Positive Fixture
on:
  push:
    tags:
      - v[0-9]+.[0-9]+.[0-9]+
env:
  GLOBAL_FLAG: "1"
jobs:
  contracts:
    runs-on: ubuntu-latest
    env:
      JOB_TOKEN: ${{ github.token }}
    outputs:
      release_sha: ${{ steps.resolve.outputs.release_sha }}
    steps:
      - name: Resolve release
        id: resolve
        env:
          RELEASE_TAG: ${{ github.ref_name }}
        run: |
          echo "release_sha=$(git rev-parse HEAD)" >> "$GITHUB_OUTPUT"
          python3 .github/scripts/resolve_release.py --tag "$RELEASE_TAG" --auto-allocate
      - name: Propagate keystore
        run: |
          echo "AGY_KEYSTORE_PATH=/tmp/ks.jks" >> "$GITHUB_ENV"
      - name: Consume propagated
        run: |
          echo "$AGY_KEYSTORE_PATH $GLOBAL_FLAG $JOB_TOKEN"
  publish:
    runs-on: ubuntu-latest
    needs: [contracts]
    steps:
      - name: Use env
        env:
          LOCAL_VAR: "abc"
        run: |
          echo "$GLOBAL_FLAG $LOCAL_VAR ${{ github.sha }}"
          echo 'literal $NOT_A_VAR and awk {print $1}'
          CUSTOM_INLINE=hello
          echo "$CUSTOM_INLINE"
          python3 .github/scripts/resolve_release.py --tag "$GLOBAL_FLAG" --auto-allocate
"""

NEG_DUPLICATE_OUTPUTS = """name: Neg Dup Outputs
jobs:
  contracts:
    runs-on: ubuntu-latest
    outputs:
      tag: ${{ steps.resolve.outputs.tag }}
    outputs:
      release_sha: ${{ steps.resolve.outputs.release_sha }}
    steps:
      - name: Resolve
        id: resolve
        run: echo "tag=v1.0.0" >> "$GITHUB_OUTPUT"
"""

NEG_DUPLICATE_NEEDS_KEY = """name: Neg Dup Needs Key
jobs:
  contracts:
    runs-on: ubuntu-latest
    steps:
      - name: C
        run: echo ok
  publish:
    runs-on: ubuntu-latest
    needs: [contracts]
    needs: [contracts]
    steps:
      - name: P
        run: echo ok
"""

NEG_DUPLICATE_NEEDS_LIST = """name: Neg Dup Needs List
jobs:
  contracts:
    runs-on: ubuntu-latest
    steps:
      - name: C
        run: echo ok
  verify-metadata:
    runs-on: ubuntu-latest
    steps:
      - name: V
        run: echo ok
  publish:
    runs-on: ubuntu-latest
    needs:
      - contracts
      - contracts
      - verify-metadata
    steps:
      - name: P
        run: echo ok
  publish_flow:
    runs-on: ubuntu-latest
    needs: [contracts, contracts]
    steps:
      - name: PF
        run: echo ok
"""

NEG_ENV_PARITY = """name: Neg Env Parity
jobs:
  publish:
    runs-on: ubuntu-latest
    steps:
      - name: Generate notes
        env:
          RELEASE_SHA: ${{ needs.contracts.outputs.release_sha }}
        run: |
          python3 .github/scripts/generate_release_notes.py --tag "$RELEASE_TAG" --output notes.md
      - name: Verify release SHA matches tag
        run: |
          test "$RELEASE_SHA" = "$(git rev-parse HEAD)"
"""

POS_ENV_PARITY_FIXED = """name: Pos Env Parity Fixed
env:
  RELEASE_TAG: ${{ github.ref_name }}
jobs:
  publish:
    runs-on: ubuntu-latest
    steps:
      - name: Generate notes
        run: |
          python3 .github/scripts/generate_release_notes.py --tag "$RELEASE_TAG" --output notes.md
      - name: Verify release SHA matches tag
        env:
          RELEASE_SHA: ${{ needs.contracts.outputs.release_sha }}
        run: |
          test "$RELEASE_SHA" = "$(git rev-parse HEAD)"
"""

NEG_FLAG_PARITY = """name: Neg Flag Parity
jobs:
  contracts:
    runs-on: ubuntu-latest
    steps:
      - name: Resolve A
        run: |
          python3 .github/scripts/resolve_release.py --tag "$TAG" --auto-allocate
  verify-metadata:
    runs-on: ubuntu-latest
    steps:
      - name: Resolve B
        run: |
          python3 .github/scripts/resolve_release.py --tag "$TAG"
"""

NEG_FLAG_SET_MISMATCH = """name: Neg Flag Set Mismatch
jobs:
  contracts:
    runs-on: ubuntu-latest
    steps:
      - name: Resolve A
        run: |
          python3 .github/scripts/resolve_release.py --tag "$TAG" --auto-allocate
  verify-metadata:
    runs-on: ubuntu-latest
    steps:
      - name: Resolve B
        run: |
          python3 .github/scripts/resolve_release.py --tag "$TAG" --auto-allocate --manifest custom.json
"""


class DuplicateYamlKeyGuardTest(unittest.TestCase):
    def test_real_workflows_have_no_duplicate_keys_dual_mode(self):
        for path in (RELEASE_YML, BUILD_YML):
            text = _read(path)
            self.assertEqual([], find_duplicate_keys(text), f"duplicate key di {path}")
            for mode, wf in parse_both_modes(text):
                self.assertIsInstance(wf.get("jobs"), dict, f"{mode}: jobs harus mapping di {path}")
                self.assertTrue(wf["jobs"], f"{mode}: jobs kosong di {path}")

    def test_negative_duplicate_outputs_block_rejected_and_parser_blind_spot(self):
        findings = find_duplicate_keys(NEG_DUPLICATE_OUTPUTS)
        self.assertEqual(1, len(findings), findings)
        self.assertIn("outputs", findings[0])
        self.assertIn("jobs.contracts", findings[0])
        # Kedua parser terstruktur last-wins -> membuktikan guard raw-text wajib ada di kedua mode.
        for mode, wf in parse_both_modes(NEG_DUPLICATE_OUTPUTS):
            outputs = wf["jobs"]["contracts"]["outputs"]
            self.assertNotIn("tag", outputs, f"{mode}: diharapkan last-wins menghapus key pertama")
            self.assertIn("release_sha", outputs)

    def test_negative_duplicate_needs_key_vs_list_entries(self):
        # Kunci `needs:` ganda tertangkap guard (a), bukan guard (b) karena parser last-wins.
        self.assertEqual(1, len(find_duplicate_keys(NEG_DUPLICATE_NEEDS_KEY)))
        for _mode, wf in parse_both_modes(NEG_DUPLICATE_NEEDS_KEY):
            self.assertEqual([], duplicate_needs_violations(wf))

    def test_positive_fixture_clean_dual_mode(self):
        self.assertEqual([], find_duplicate_keys(VALID_WORKFLOW))
        for _mode, wf in parse_both_modes(VALID_WORKFLOW):
            self.assertEqual([], duplicate_needs_violations(wf))


class DuplicateNeedsGuardTest(unittest.TestCase):
    def test_real_workflows_have_no_duplicate_needs_entries_dual_mode(self):
        for path in (RELEASE_YML, BUILD_YML):
            text = _read(path)
            for mode, wf in parse_both_modes(text):
                self.assertEqual(
                    [], duplicate_needs_violations(wf),
                    f"{mode}: duplicate needs di {path}",
                )

    def test_negative_duplicate_needs_block_and_flow_list_rejected_dual_mode(self):
        for mode, wf in parse_both_modes(NEG_DUPLICATE_NEEDS_LIST):
            violations = duplicate_needs_violations(wf)
            self.assertEqual(2, len(violations), f"{mode}: {violations}")
            self.assertTrue(any("'publish'" in v and "'contracts'" in v for v in violations), violations)
            self.assertTrue(any("'publish_flow'" in v for v in violations), violations)

    def test_string_needs_and_invalid_type_handling(self):
        wf_str = {"jobs": {"a": {"needs": "contracts"}}}
        self.assertEqual([], duplicate_needs_violations(wf_str))
        wf_bad = {"jobs": {"a": {"needs": 123}}}
        self.assertEqual(1, len(duplicate_needs_violations(wf_bad)))


class RunStepEnvParityGuardTest(unittest.TestCase):
    def test_positive_fixture_env_chain_and_shell_rules_dual_mode(self):
        for mode, wf in parse_both_modes(VALID_WORKFLOW):
            self.assertEqual([], run_step_env_parity_violations(wf), f"mode={mode}")

    def test_negative_env_only_on_other_step_rejected_dual_mode(self):
        # Kasus persis V-03 / ep-e20f5fc7: RELEASE_SHA hanya ada di env step lain.
        for mode, wf in parse_both_modes(NEG_ENV_PARITY):
            violations = run_step_env_parity_violations(wf)
            self.assertEqual(2, len(violations), f"{mode}: {violations}")
            self.assertTrue(any("$RELEASE_TAG" in v and "Generate notes" in v for v in violations), violations)
            self.assertTrue(any("$RELEASE_SHA" in v and "Verify release SHA" in v for v in violations), violations)

    def test_positive_t_r2_04_env_fix_passes_dual_mode(self):
        for mode, wf in parse_both_modes(POS_ENV_PARITY_FIXED):
            self.assertEqual([], run_step_env_parity_violations(wf), f"mode={mode}")

    def test_real_release_yml_release_tag_and_sha_env_parity_dual_mode(self):
        # Verifikasi T-R2-04 pada workflow nyata untuk variabel kritis rilis.
        text = _read(RELEASE_YML)
        for mode, wf in parse_both_modes(text):
            jobs = wf.get("jobs") or {}
            checked = 0
            for job_id, job in jobs.items():
                propagated: set[str] = set()
                for step in job.get("steps") or []:
                    if not isinstance(step, dict):
                        continue
                    run = step.get("run") or ""
                    if not isinstance(run, str) or not run:
                        continue
                    used = shell_vars_in_script(run) & {"RELEASE_TAG", "RELEASE_SHA"}
                    if used:
                        allowed = step_env_allowed_vars(wf, job, step, propagated)
                        self.assertTrue(
                            used <= allowed,
                            f"{mode}: job {job_id} step {step.get('name')} kurang env untuk {sorted(used - allowed)}",
                        )
                        checked += 1
                    from workflow_dag_utils import github_env_exports
                    propagated.update(github_env_exports(run))
            self.assertGreater(checked, 0, f"{mode}: tidak ada step yang memakai RELEASE_TAG/RELEASE_SHA")


class FlagParityRA6GuardTest(unittest.TestCase):
    def test_real_release_yml_auto_allocate_on_every_invocation_dual_mode(self):
        text = _read(RELEASE_YML)
        for mode, wf in parse_both_modes(text):
            invocations = extract_resolve_release_invocations(wf)
            self.assertGreaterEqual(len(invocations), 1, f"{mode}: resolve_release.py tidak ditemukan")
            violations = resolve_release_flag_parity_violations(
                wf, required_flags=("--auto-allocate",), enforce_identical_set=False
            )
            self.assertEqual([], violations, f"{mode}: {violations}")

    def test_positive_identical_flag_sets_pass_dual_mode(self):
        for mode, wf in parse_both_modes(VALID_WORKFLOW):
            violations = resolve_release_flag_parity_violations(wf, enforce_identical_set=True)
            self.assertEqual([], violations, f"{mode}: {violations}")

    def test_negative_missing_auto_allocate_rejected_dual_mode(self):
        # Kasus persis ep-c5685add: --auto-allocate hanya di job pertama.
        for mode, wf in parse_both_modes(NEG_FLAG_PARITY):
            violations = resolve_release_flag_parity_violations(wf, enforce_identical_set=True)
            self.assertTrue(violations, f"{mode}: harus gagal fail-closed")
            self.assertTrue(any("--auto-allocate" in v and "verify-metadata" in v for v in violations), violations)

    def test_negative_non_identical_flag_set_rejected_dual_mode(self):
        for mode, wf in parse_both_modes(NEG_FLAG_SET_MISMATCH):
            violations = resolve_release_flag_parity_violations(wf, enforce_identical_set=True)
            self.assertTrue(any("flag set tidak identik" in v for v in violations), f"{mode}: {violations}")

    def test_multiline_continuation_and_multiple_invocations_per_line(self):
        text = (
            "jobs:\n"
            "  j:\n"
            "    steps:\n"
            "      - name: Multi\n"
            "        run: |\n"
            "          python3 .github/scripts/resolve_release.py \\\n"
            "            --tag \"$TAG\" \\\n"
            "            --auto-allocate >> \"$GITHUB_OUTPUT\"\n"
        )
        for mode, wf in parse_both_modes(text):
            invs = extract_resolve_release_invocations(wf)
            self.assertEqual(1, len(invs), f"{mode}: {invs}")
            self.assertEqual(["--auto-allocate", "--tag"], invs[0]["flags"])


class DualModeParserParityAndStdlibFallbackTest(unittest.TestCase):
    def test_structured_facts_parity_pyyaml_vs_stdlib_on_real_workflows(self):
        for path in (RELEASE_YML, BUILD_YML):
            text = _read(path)
            parsed = dict(parse_both_modes(text))
            std = parsed["stdlib"]
            self.assertIn("jobs", std)
            if "pyyaml" in parsed:
                py = parsed["pyyaml"]
                self.assertEqual(set(py["jobs"].keys()), set(std["jobs"].keys()))
                for job_id in std["jobs"]:
                    j_py, j_std = py["jobs"][job_id], std["jobs"][job_id]
                    self.assertEqual(j_py.get("permissions"), j_std.get("permissions"))
                    n_py = j_py.get("needs") or []
                    n_std = j_std.get("needs") or []
                    if isinstance(n_py, str):
                        n_py = [n_py]
                    if isinstance(n_std, str):
                        n_std = [n_std]
                    self.assertEqual(list(n_py), list(n_std))
                    steps_py = j_py.get("steps") or []
                    steps_std = j_std.get("steps") or []
                    self.assertEqual(len(steps_py), len(steps_std))
                    self.assertEqual(
                        [s.get("id") for s in steps_py],
                        [s.get("id") for s in steps_std],
                    )
                    # Flag parity harus identik terlepas dari parser yang dipakai.
                    self.assertEqual(
                        extract_resolve_release_invocations(py),
                        extract_resolve_release_invocations(std),
                    )

    def test_workflow_dag_utils_has_no_pyyaml_dependency(self):
        src = _read(os.path.join(HERE, "workflow_dag_utils.py"))
        self.assertNotIn("import yaml", src)
        self.assertNotIn("from yaml", src)

    def test_subprocess_stdlib_fallback_with_yaml_blocked(self):
        code = (
            "import sys; sys.modules['yaml'] = None; "
            "sys.path.insert(0, 'tests'); "
            "import workflow_dag_utils as w; "
            "p = '.github/workflows/release.yml'; "
            "wf = w.load_workflow(p); "
            "assert isinstance(wf.get('jobs'), dict) and wf['jobs']; "
            "assert w.find_duplicate_keys(open(p, encoding='utf-8').read()) == []; "
            "assert w.duplicate_needs_violations(wf) == []; "
            "assert w.resolve_release_flag_parity_violations(wf, enforce_identical_set=False) == []; "
            "print('STDLIB_FALLBACK_OK')"
        )
        proc = subprocess.run(
            [sys.executable, "-c", code],
            cwd=ROOT,
            capture_output=True,
            text=True,
            timeout=60,
        )
        self.assertEqual(0, proc.returncode, proc.stderr)
        self.assertIn("STDLIB_FALLBACK_OK", proc.stdout)


if __name__ == "__main__":
    unittest.main()
