"""Static DevOps / SRE contract tests for AGY Remote (proj-41e685d5).

Validates ADR-006 contracts deterministically using Python 3 stdlib only:
  - Shared tests/workflow_dag_utils.py parser & DAG/permissions semantics
  - .github/workflows/build.yml (triggers, concurrency, least-privilege, 4-job DAG)
  - .github/workflows/release.yml (tag trigger, concurrency, 6-job DAG, version parity,
    fail-closed metadata/signature verification, Gate #2 protected publish, R8 isolation)
  - .github/scripts/resolve_release.py & .github/release-versions.json
  - app/proguard-rules.pro R8 keep-rule discipline
"""

from __future__ import annotations

import importlib.util
import json
import re
import tempfile
import unittest
from pathlib import Path

try:
    from tests.workflow_dag_utils import (
        WorkflowParseError,
        effective_permissions,
        has_dependency_path,
        job_needs,
        load_workflow,
        parse_workflow_text,
        validate_needs_dag,
    )
except ImportError:  # pragma: no cover - direct invocation from tests/
    from workflow_dag_utils import (
        WorkflowParseError,
        effective_permissions,
        has_dependency_path,
        job_needs,
        load_workflow,
        parse_workflow_text,
        validate_needs_dag,
    )

ROOT = Path(__file__).resolve().parent.parent
BUILD_WF = ROOT / ".github/workflows/build.yml"
RELEASE_WF = ROOT / ".github/workflows/release.yml"
PROGUARD_PRO = ROOT / "app/proguard-rules.pro"
VERSION_MANIFEST = ROOT / ".github/release-versions.json"
RESOLVE_SCRIPT = ROOT / ".github/scripts/resolve_release.py"


def _load_resolve_module():
    spec = importlib.util.spec_from_file_location("resolve_release", RESOLVE_SCRIPT)
    assert spec is not None and spec.loader is not None
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class WorkflowDagUtilsTest(unittest.TestCase):
    """Positive and negative tests for the shared workflow parser & DAG helper."""

    def test_job_permissions_replace_workflow_default(self):
        wf = parse_workflow_text(
            """
name: Test
permissions:
  contents: read
  issues: read
jobs:
  a:
    runs-on: ubuntu-latest
  b:
    needs: a
    permissions:
      contents: write
    runs-on: ubuntu-latest
"""
        )
        self.assertEqual(effective_permissions(wf, "a"), {"contents": "read", "issues": "read"})
        # Job-level permissions replaces workflow-level default rather than merging
        self.assertEqual(effective_permissions(wf, "b"), {"contents": "write"})
        self.assertTrue(has_dependency_path(wf, "a", "b"))
        self.assertFalse(has_dependency_path(wf, "b", "a"))

    def test_cycle_detection_fails_closed(self):
        wf = parse_workflow_text(
            """
name: Cycle
jobs:
  a:
    needs: b
    runs-on: ubuntu-latest
  b:
    needs: a
    runs-on: ubuntu-latest
"""
        )
        with self.assertRaises(WorkflowParseError):
            validate_needs_dag(wf)

    def test_unknown_upstream_job_fails_closed(self):
        wf = parse_workflow_text(
            """
name: Missing
jobs:
  a:
    needs: ghost
    runs-on: ubuntu-latest
"""
        )
        with self.assertRaises(WorkflowParseError):
            validate_needs_dag(wf)

    def test_unsupported_yaml_anchor_rejected(self):
        with self.assertRaises(WorkflowParseError):
            parse_workflow_text(
                """
name: Anchor
defaults: &def
  runs-on: ubuntu-latest
jobs:
  a:
    <<: *def
"""
            )


def validate_main_only_triggers(wf):
    """D-CI-01 contract: build.yml hanya boleh terpicu push/pull_request ke branch 'main'.

    Parser-agnostic: menerima nilai hasil PyYAML (list) maupun fallback stdlib
    (flow list berupa string seperti "[main]").
    """

    def _as_list(value):
        if value is None:
            return []
        if isinstance(value, (list, tuple)):
            return [str(v).strip() for v in value]
        return [p.strip() for p in str(value).strip("[]").split(",") if p.strip()]

    triggers = wf.get("on", {})
    assert isinstance(triggers, dict), "on: harus berupa mapping"
    assert "push" in triggers, "on.push wajib ada"
    assert "pull_request" in triggers, "on.pull_request wajib ada"
    assert "pull_request_target" not in triggers, "pull_request_target dilarang"

    push_branches = _as_list((triggers.get("push") or {}).get("branches"))
    assert push_branches == ["main"], f"on.push.branches harus tepat ['main'], dapat {push_branches}"

    pr_cfg = triggers.get("pull_request") or {}
    pr_branches = _as_list(pr_cfg.get("branches"))
    assert pr_branches == ["main"], f"on.pull_request.branches harus tepat ['main'], dapat {pr_branches}"
    pr_types = _as_list(pr_cfg.get("types"))
    assert pr_types == [
        "opened",
        "synchronize",
        "reopened",
    ], f"on.pull_request.types tidak sesuai D-CI-01: {pr_types}"
    assert "closed" not in pr_types, "closed sengaja tidak dipakai (anti double-build)"

    for forbidden in ("develop", "feat", "fix", "master"):
        assert all(
            forbidden not in branch for branch in push_branches + pr_branches
        ), f"branch terlarang masih terdaftar di trigger: {forbidden}"
    return True


NODE24_ACTION_VERSIONS = {
    "actions/checkout": "v7",
    "actions/setup-java": "v6",
    "android-actions/setup-android": "v4",
    "gradle/actions/setup-gradle": "v6",
    "gradle/actions/wrapper-validation": "v6",
}

LEGACY_ACTION_REFS = {
    "actions/checkout@v4",
    "actions/setup-java@v4",
    "android-actions/setup-android@v3",
    "gradle/actions/setup-gradle@v4",
    "gradle/actions/wrapper-validation@v4",
}

def assert_no_legacy_actions(raw: str) -> None:
    for legacy in sorted(LEGACY_ACTION_REFS):
        if legacy in raw:
            raise AssertionError(f"Legacy Node 20 action still referenced: {legacy}")

def duplicate_step_keys(workflow):
    duplicates = []
    for jid, job in workflow["jobs"].items():
        seen_uses = set()
        seen_names = set()
        for step in job.get("steps", []):
            if not isinstance(step, dict):
                continue
            uses = step.get("uses")
            # actions/upload-artifact@v4 sah dipakai >1x dalam satu job untuk artefak
            # BERBEDA (agy-remote-r8-mapping internal vs agy-remote-release-candidate).
            # Kesamaan nama artifact upload dijaga terpisah di kontrak upload.
            if uses and not str(uses).startswith("actions/upload-artifact@"):
                if uses in seen_uses:
                    duplicates.append(f"{jid}: duplicate uses {uses}")
                seen_uses.add(uses)
            name = step.get("name")
            if name:
                if name in seen_names:
                    duplicates.append(f"{jid}: duplicate step name {name}")
                seen_names.add(name)
    return duplicates


class BuildWorkflowContractTest(unittest.TestCase):
    """ADR-006 §1-§3 contracts for .github/workflows/build.yml."""

    def setUp(self):
        self.wf = load_workflow(BUILD_WF)
        self.raw = BUILD_WF.read_text(encoding="utf-8")

    def test_build_workflow_valid_dag_and_order(self):
        order = validate_needs_dag(self.wf)
        self.assertEqual(order, ["contracts", "unit", "lint", "assemble-debug"])
        self.assertEqual(job_needs(self.wf, "contracts"), [])
        self.assertEqual(job_needs(self.wf, "unit"), ["contracts"])
        self.assertEqual(job_needs(self.wf, "lint"), ["unit"])
        self.assertEqual(job_needs(self.wf, "assemble-debug"), ["lint"])
        self.assertTrue(has_dependency_path(self.wf, "contracts", "assemble-debug"))

    def test_build_triggers_concurrency_and_least_privilege(self):
        # D-CI-01 / AC-CI-02..AC-CI-05: kontrak trigger exact-list (bukan substring)
        self.assertTrue(validate_main_only_triggers(self.wf))

        triggers = self.wf.get("on", {})
        self.assertIn("push", triggers)
        self.assertIn("pull_request", triggers)
        self.assertNotIn("pull_request_target", triggers)

        concurrency = self.wf.get("concurrency", {})
        self.assertEqual(concurrency.get("group"), "build-${{ github.workflow }}-${{ github.ref }}")
        self.assertIs(concurrency.get("cancel-in-progress"), True)

        self.assertEqual(self.wf.get("permissions"), {"contents": "read"})
        for jid in self.wf["jobs"]:
            self.assertEqual(effective_permissions(self.wf, jid), {"contents": "read"})

        self.assertNotIn("write-all", self.raw)
        self.assertNotIn("continue-on-error", self.raw)
        self.assertNotIn("secrets.", self.raw)

    def test_build_runs_mandatory_gates(self):
        self.assertIn("python3 -m unittest discover -s tests -v", self.raw)
        self.assertIn("testDebugUnitTest", self.raw)
        self.assertIn("lintDebug", self.raw)
        self.assertIn("assembleDebug", self.raw)
        self.assertIn("java-version: \"17\"", self.raw)

    def test_ec_ci_02_legacy_branch_triggers_rejected(self):
        """EC-CI-02 / EC-CI-03: trigger branch lama + 'closed' wajib gagal (fail-closed)."""
        legacy_wf = parse_workflow_text(
            """
name: Legacy CI
on:
  push:
    branches: [main, develop, "feat/**", "fix/**"]
  pull_request:
    branches: [main, develop]
    types: [opened, synchronize, reopened, closed]
jobs:
  contracts:
    runs-on: ubuntu-latest
"""
        )
        with self.assertRaises(AssertionError):
            validate_main_only_triggers(legacy_wf)

        # Pull request tanpa tipe 'reopened' juga harus ditolak
        partial_wf = parse_workflow_text(
            """
name: Partial CI
on:
  push:
    branches: [main]
  pull_request:
    branches: [main]
    types: [opened, synchronize]
jobs:
  contracts:
    runs-on: ubuntu-latest
"""
        )
        with self.assertRaises(AssertionError):
            validate_main_only_triggers(partial_wf)

    def test_ec_ci_01_ci_workflow_has_no_repo_bootstrap_or_push(self):
        """EC-CI-01 / EC-CI-05: bootstrap publish repo = handoff manual, bukan job workflow."""
        for forbidden in (
            "git push",
            "gh repo create",
            "gh auth login",
            "git remote add",
            "git remote set-url",
            "GH_TOKEN",
            "GITHUB_TOKEN",
            "write-all",
        ):
            self.assertNotIn(
                forbidden,
                self.raw,
                f"build.yml tidak boleh memuat '{forbidden}'",
            )

        deploy_log = (
            Path(__file__).resolve().parents[1] / "docs" / "devops" / "DEPLOYMENT_LOG.md"
        )
        self.assertTrue(
            deploy_log.is_file(),
            "DEPLOYMENT_LOG.md wajib memuat langkah publish manual ke GitHub",
        )
        log_text = deploy_log.read_text(encoding="utf-8")
        self.assertTrue(
            any(
                token in log_text
                for token in ("gh repo create", "git remote", "git push", "origin")
            ),
            "DEPLOYMENT_LOG.md harus memuat langkah publish manual (bootstrap repository)",
        )


class ReleaseWorkflowContractTest(unittest.TestCase):
    """ADR-006 §1-§5 contracts for .github/workflows/release.yml."""

    def setUp(self):
        self.wf = load_workflow(RELEASE_WF)
        self.raw = RELEASE_WF.read_text(encoding="utf-8")

    def test_release_workflow_valid_dag_and_gates(self):
        validate_needs_dag(self.wf)
        expected_jobs = [
            "contracts",
            "unit",
            "lint",
            "assemble-release",
            "verify-metadata",
            "publish",
        ]
        self.assertEqual(set(self.wf["jobs"].keys()), set(expected_jobs))
        self.assertTrue(has_dependency_path(self.wf, "contracts", "unit"))
        self.assertTrue(has_dependency_path(self.wf, "unit", "lint"))
        self.assertTrue(has_dependency_path(self.wf, "lint", "assemble-release"))
        self.assertTrue(has_dependency_path(self.wf, "assemble-release", "verify-metadata"))
        self.assertTrue(has_dependency_path(self.wf, "verify-metadata", "publish"))

    def test_release_triggers_concurrency_and_least_privilege(self):
        triggers = self.wf.get("on", {})
        self.assertIn("push", triggers)
        self.assertIn("tags", triggers["push"])
        self.assertNotIn("pull_request_target", triggers)

        concurrency = self.wf.get("concurrency", {})
        self.assertEqual(concurrency.get("group"), "release-${{ github.workflow }}-${{ github.ref }}")
        self.assertIs(concurrency.get("cancel-in-progress"), False)

        self.assertEqual(self.wf.get("permissions"), {"contents": "read"})
        for jid in ("contracts", "unit", "lint", "assemble-release", "verify-metadata"):
            self.assertEqual(
                effective_permissions(self.wf, jid),
                {"contents": "read"},
                f"Job '{jid}' must remain read-only",
            )
        self.assertEqual(effective_permissions(self.wf, "publish"), {"contents": "write"})
        self.assertNotIn("write-all", self.raw)
        self.assertNotIn("continue-on-error", self.raw)

    def test_release_version_parity_and_fail_closed_verification(self):
        self.assertIn("-Pagy.versionName=", self.raw)
        self.assertIn("-Pagy.versionCode=", self.raw)
        self.assertIn("resolve_release.py", self.raw)
        self.assertIn("--verify-metadata", self.raw)
        self.assertIn("output-metadata.json", self.raw)
        self.assertIn("apkanalyzer", self.raw)
        self.assertIn("apksigner", self.raw)
        self.assertIn("sha256sum", self.raw)
        # Protected environment for Gate #2 before publish
        publish_job = self.wf["jobs"]["publish"]
        self.assertEqual(publish_job.get("environment"), "production-release")
        # R8 mapping diarsipkan sebagai internal-only artifact terpisah (agy-remote-r8-mapping),
        # TIDAK digabung ke release-candidate dan TIDAK pernah di-publish (R8 isolation).
        assemble_steps = self.wf["jobs"]["assemble-release"]["steps"]
        uploads = [s for s in assemble_steps if str(s.get("uses", "")).startswith("actions/upload-artifact@")]
        self.assertEqual(len(uploads), 2, "harus tepat 2 upload step: R8 mapping internal + release candidate")
        by_name = {u["with"]["name"]: u["with"] for u in uploads}
        self.assertEqual(
            set(by_name),
            {"agy-remote-r8-mapping", "agy-remote-release-candidate"},
        )
        self.assertEqual(by_name["agy-remote-r8-mapping"]["path"], "${{ runner.temp }}/r8-mapping/mapping.txt")
        self.assertEqual(by_name["agy-remote-r8-mapping"]["if-no-files-found"], "error")
        self.assertEqual(by_name["agy-remote-release-candidate"]["path"], "${{ runner.temp }}/release-candidate/*")
        self.assertEqual(by_name["agy-remote-release-candidate"]["if-no-files-found"], "error")
        self.assertIn("Archive R8 mapping as internal-only artifact", self.raw)
        self.assertIn("app/build/outputs/mapping/release/mapping.txt", self.raw)
        self.assertNotIn("release-candidate/mapping.txt", self.raw)
        publish_steps_text = json.dumps(publish_job.get("steps", []))
        self.assertNotIn("mapping.txt", publish_steps_text)
        self.assertNotIn("assembleRelease", publish_steps_text)


class Node24ActionContractTest(unittest.TestCase):
    """AC-01/AC-02/EC-01/EC-02: Node 24 action parity & anti-duplication."""

    def setUp(self):
        self.build_raw = BUILD_WF.read_text(encoding="utf-8")
        self.release_raw = RELEASE_WF.read_text(encoding="utf-8")
        self.build_wf = load_workflow(BUILD_WF)
        self.release_wf = load_workflow(RELEASE_WF)

    def test_build_node24_action_parity(self):
        assert_no_legacy_actions(self.build_raw)
        expected = {
            "actions/checkout@v7": 4,
            "actions/setup-java@v6": 3,
            "android-actions/setup-android@v4": 3,
            "gradle/actions/wrapper-validation@v6": 1,
            "gradle/actions/setup-gradle@v6": 3,
        }
        for action, count in expected.items():
            self.assertEqual(
                self.build_raw.count(action),
                count,
                f"{action} expected {count} occurrences in build.yml",
            )

    def test_release_node24_action_parity(self):
        assert_no_legacy_actions(self.release_raw)
        expected = {
            "actions/checkout@v7": 6,
            "actions/setup-java@v6": 4,
            "android-actions/setup-android@v4": 4,
            "gradle/actions/wrapper-validation@v6": 1,
            "gradle/actions/setup-gradle@v6": 3,
        }
        for action, count in expected.items():
            self.assertEqual(
                self.release_raw.count(action),
                count,
                f"{action} expected {count} occurrences in release.yml",
            )

    def test_no_duplicate_steps_in_any_job(self):
        self.assertEqual(duplicate_step_keys(self.build_wf), [])
        self.assertEqual(duplicate_step_keys(self.release_wf), [])

    def test_legacy_action_negative_fails_closed(self):
        with self.assertRaises(AssertionError):
            assert_no_legacy_actions("uses: actions/checkout@v4")

    def test_duplicate_step_detection_negative(self):
        wf = parse_workflow_text(
            """
name: DuplicateStep
jobs:
  a:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout
        uses: actions/checkout@v7
      - name: Checkout
        uses: actions/checkout@v7
"""
        )
        self.assertTrue(duplicate_step_keys(wf))


class ResolveReleaseAndProguardContractTest(unittest.TestCase):
    """ADR-006 §4-§5 tests for resolve_release.py, release-versions.json, and proguard-rules.pro."""

    def test_manifest_matches_gradle_baseline(self):
        manifest = json.loads(VERSION_MANIFEST.read_text(encoding="utf-8"))
        self.assertEqual(manifest["applicationId"], "com.agy.remote")
        self.assertEqual(manifest["baselineVersionCode"], 1)
        self.assertEqual(manifest["releases"]["v1.0.0"], 1)

        mod = _load_resolve_module()
        resolved = mod.resolve_release("v1.0.0", VERSION_MANIFEST)
        self.assertEqual(resolved["version_name"], "1.0.0")
        self.assertEqual(resolved["version_code"], 1)
        self.assertEqual(resolved["application_id"], "com.agy.remote")

    def test_resolve_release_rejects_invalid_tags_and_unreserved_or_non_monotonic(self):
        mod = _load_resolve_module()
        for bad_tag in ("1.0.0", "v01.0.0", "v1.0.0-rc1", "v1.0", "v1.0.0+build1"):
            with self.assertRaises(mod.ReleaseResolutionError, msg=bad_tag):
                mod.resolve_release(bad_tag, VERSION_MANIFEST)

        # Unreserved tag fails closed
        with self.assertRaises(mod.ReleaseResolutionError):
            mod.resolve_release("v9.9.9", VERSION_MANIFEST)

        # Non-monotonic versionCode (<= lastDistributedVersionCode) fails closed
        with tempfile.TemporaryDirectory() as tmp:
            bad_manifest = Path(tmp) / "versions.json"
            bad_manifest.write_text(
                json.dumps(
                    {
                        "applicationId": "com.agy.remote",
                        "baselineVersionCode": 1,
                        "lastDistributedVersionCode": 5,
                        "releases": {"v1.0.1": 5},
                    }
                ),
                encoding="utf-8",
            )
            with self.assertRaises(mod.ReleaseResolutionError):
                mod.resolve_release("v1.0.1", bad_manifest)

    def test_verify_output_metadata_fail_closed(self):
        mod = _load_resolve_module()
        with tempfile.TemporaryDirectory() as tmp:
            missing = Path(tmp) / "output-metadata.json"
            with self.assertRaises(mod.ReleaseResolutionError):
                mod.verify_output_metadata(missing, "com.agy.remote", "1.0.0", 1)

            valid = Path(tmp) / "output-metadata.json"
            valid.write_text(
                json.dumps(
                    {
                        "applicationId": "com.agy.remote",
                        "elements": [
                            {
                                "versionCode": 1,
                                "versionName": "1.0.0",
                                "outputFile": "app-release.apk",
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )
            ok = mod.verify_output_metadata(valid, "com.agy.remote", "1.0.0", 1)
            self.assertEqual(ok["output_file"], "app-release.apk")

            # Mismatched versionCode fails closed
            with self.assertRaises(mod.ReleaseResolutionError):
                mod.verify_output_metadata(valid, "com.agy.remote", "1.0.0", 2)

    def test_proguard_rules_policy(self):
        self.assertTrue(PROGUARD_PRO.is_file(), "app/proguard-rules.pro must exist")
        rules = PROGUARD_PRO.read_text(encoding="utf-8")
        self.assertIn("com.agy.remote.MainActivity", rules)
        self.assertIn("com.agy.remote.core.RemoteWebView", rules)
        # Forbidden overly broad / unsafe rules (ADR-006 §5)
        self.assertNotRegex(rules, r"(?m)^\s*-keep\s+class\s+\*\*\s*\{\s*\*\s*;\s*\}")
        self.assertNotRegex(rules, r"(?m)^\s*-dontwarn\s+\*\*\s*$")
        self.assertNotRegex(rules, r"(?m)^\s*-dontoptimize\b")
        self.assertNotRegex(rules, r"(?m)^\s*-keep.*JavascriptInterface")

    def test_all_workflows_pass_dag_validation(self):
        workflows = sorted((ROOT / ".github/workflows").glob("*.yml"))
        self.assertGreaterEqual(len(workflows), 2)
        for wf_path in workflows:
            wf = load_workflow(wf_path)
            order = validate_needs_dag(wf)
            self.assertTrue(order, f"Empty DAG for {wf_path.name}")


if __name__ == "__main__":
    unittest.main()
