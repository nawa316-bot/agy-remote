"""Static contract tests for the Gradle wrapper-validation guard (proj-5a5e2827).

Konteks insiden: workflow run 53127594129 (job "JVM Unit Tests") gagal pada step
`gradle/actions/wrapper-validation@v6` karena repo tidak menyertakan
`gradle/wrapper/gradle-wrapper.jar` (workflow memang memakai fallback `gradle` global
dari `gradle/actions/setup-gradle@v6`).

Kontrak yang dikunci di sini (fail-closed):
- Step wrapper-validation WAJIB ada (count == 1 per workflow) dan WAJIB ber-guard `if:`
  yang bergantung pada `hashFiles('gradle/wrapper/gradle-wrapper.jar')` sehingga
  repo tanpa wrapper jar tidak diblokir, namun repo yang menambahkan wrapper tetap tervalidasi.
- Versi action Node 24 tetap terkunci (wrapper-validation@v6) dan tidak boleh ada versi legacy.
- Fallback `gradle` global (`if [ -x ./gradlew ]` ... else `gradle ...`) tetap ada.
"""

import os
import sys
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TESTS_DIR = os.path.join(ROOT, "tests")
if TESTS_DIR not in sys.path:
    sys.path.insert(0, TESTS_DIR)

# Parser bersama berbasis stdlib (ADR-006 §3): job CI `contracts` tidak memasang PyYAML.
from workflow_dag_utils import parse_workflow_text  # noqa: E402

BUILD = os.path.join(ROOT, ".github", "workflows", "build.yml")
RELEASE = os.path.join(ROOT, ".github", "workflows", "release.yml")

WRAPPER_VALIDATION = "gradle/actions/wrapper-validation@v6"
JAR_PATH = "gradle/wrapper/gradle-wrapper.jar"

# Versi legacy berbasis Node 20 / deprecated yang tidak boleh muncul kembali.
FORBIDDEN_LEGACY = (
    "actions/checkout@v3",
    "actions/checkout@v4",
    "actions/setup-java@v3",
    "actions/setup-java@v4",
    "android-actions/setup-android@v3",
    "gradle/actions/setup-gradle@v3",
    "gradle/actions/setup-gradle@v4",
    "gradle/actions/wrapper-validation@v3",
    "gradle/actions/wrapper-validation@v4",
    "actions/upload-artifact@v3",
)


def assert_wrapper_validation_guarded(workflow_doc):
    """Fail-closed helper: validasi presence + guard step wrapper-validation.

    Menerima dict hasil `parse_workflow_text` atau teks YAML mentah.
    Menghasilkan AssertionError pada setiap pelanggaran (tidak pernah skip diam-diam).
    Mengembalikan step yang tervalidasi untuk inspeksi lanjutan.
    """
    if isinstance(workflow_doc, str):
        workflow_doc = parse_workflow_text(workflow_doc)
    assert isinstance(workflow_doc, dict), "workflow harus berupa YAML mapping"
    jobs = workflow_doc.get("jobs")
    assert isinstance(jobs, dict) and jobs, "workflow tidak memiliki `jobs`"

    found = []
    for job_id, job in jobs.items():
        steps = (job or {}).get("steps") or []
        for idx, step in enumerate(steps):
            if not isinstance(step, dict):
                continue
            uses = str(step.get("uses") or "")
            if uses.startswith("gradle/actions/wrapper-validation"):
                found.append((job_id, idx, uses, step))

    assert len(found) == 1, (
        "harus ada tepat 1 step wrapper-validation per workflow, ditemukan %d: %r"
        % (len(found), [(j, i, u) for j, i, u, _ in found])
    )

    job_id, idx, uses, step = found[0]
    assert uses == WRAPPER_VALIDATION, (
        "versi wrapper-validation harus %s, ditemukan %s" % (WRAPPER_VALIDATION, uses)
    )

    cond = step.get("if")
    assert cond, (
        "step wrapper-validation di job %s (index %d) tidak ber-guard `if:` -> akan gagal pada repo tanpa wrapper jar"
        % (job_id, idx)
    )
    cond_norm = str(cond).replace('"', "'")
    assert "hashFiles" in cond_norm, (
        "guard wrapper-validation harus memakai hashFiles, ditemukan: %r" % (cond,)
    )
    assert JAR_PATH in cond_norm, (
        "guard wrapper-validation harus memeriksa %s, ditemukan: %r" % (JAR_PATH, cond)
    )
    assert "!=" in cond_norm and "''" in cond_norm, (
        "guard wrapper-validation harus berbentuk != '' (fail-closed pada file tidak ada), ditemukan: %r"
        % (cond,)
    )
    # EC-07: short-circuit status function membatalkan guard (step tetap jalan saat jar absen).
    for shortcircuit in ("always(", "cancelled(", "success(", "failure("):
        assert shortcircuit not in cond_norm, (
            "guard wrapper-validation tidak boleh memakai %s (membatalkan guard hashFiles), ditemukan: %r"
            % (shortcircuit, cond)
        )
    # EC-08: continue-on-error membuat kegagalan wrapper-validation tidak memblokir rilis.
    assert step.get("continue-on-error") in (None, False), (
        "step wrapper-validation di job %s (index %d) tidak boleh memakai continue-on-error"
        % (job_id, idx)
    )
    return step


def assert_gradle_fallback_present(workflow_text):
    """Memastikan desain fallback `gradle` global tidak hilang dari workflow."""
    assert "if [ -x ./gradlew ]" in workflow_text, (
        "fallback Gradle hilang: tidak ditemukan `if [ -x ./gradlew ]`"
    )
    assert "gradle " in workflow_text, (
        "fallback Gradle hilang: tidak ditemukan pemanggilan `gradle` global"
    )


class WrapperValidationGuardContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with open(BUILD, "r", encoding="utf-8") as fh:
            cls.build_text = fh.read()
        with open(RELEASE, "r", encoding="utf-8") as fh:
            cls.release_text = fh.read()
        cls.build_doc = parse_workflow_text(cls.build_text)
        cls.release_doc = parse_workflow_text(cls.release_text)

    # --- Positive contract (real workflows) ---
    def test_wrapper_validation_guarded_in_build_yml(self):
        step = assert_wrapper_validation_guarded(self.build_doc)
        self.assertEqual(step.get("uses"), WRAPPER_VALIDATION)

    def test_wrapper_validation_guarded_in_release_yml(self):
        step = assert_wrapper_validation_guarded(self.release_doc)
        self.assertEqual(step.get("uses"), WRAPPER_VALIDATION)

    def test_wrapper_validation_count_exactly_one_per_workflow(self):
        for name, text in (("build.yml", self.build_text), ("release.yml", self.release_text)):
            with self.subTest(workflow=name):
                self.assertEqual(text.count("gradle/actions/wrapper-validation"), 1)

    def test_gradle_global_fallback_retained(self):
        for name, text in (("build.yml", self.build_text), ("release.yml", self.release_text)):
            with self.subTest(workflow=name):
                assert_gradle_fallback_present(text)

    def test_no_legacy_node20_actions_remaining(self):
        for name, text in (("build.yml", self.build_text), ("release.yml", self.release_text)):
            for legacy in FORBIDDEN_LEGACY:
                with self.subTest(workflow=name, action=legacy):
                    self.assertNotIn(legacy, text)

    def test_workflows_parse_as_yaml_mapping_with_jobs(self):
        for name, doc in (("build.yml", self.build_doc), ("release.yml", self.release_doc)):
            with self.subTest(workflow=name):
                self.assertIsInstance(doc, dict)
                self.assertIsInstance(doc.get("jobs"), dict)

    # --- Negative tests (EC-*) ---
    def _synthetic(self, steps):
        return {"jobs": {"unit": {"steps": steps}}}

    def test_ec01_unguarded_wrapper_validation_fails(self):
        doc = self._synthetic([
            {"name": "Checkout repository", "uses": "actions/checkout@v7"},
            {"name": "Validate Gradle wrapper", "uses": WRAPPER_VALIDATION},
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec02_guard_on_wrong_path_fails(self):
        doc = self._synthetic([
            {
                "name": "Validate Gradle wrapper",
                "if": "${{ hashFiles('gradlew') != '' }}",
                "uses": WRAPPER_VALIDATION,
            },
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec03_duplicate_wrapper_validation_steps_fail(self):
        guarded = {
            "name": "Validate Gradle wrapper",
            "if": "${{ hashFiles('${JAR}') != '' }}".replace("${JAR}", JAR_PATH),
            "uses": WRAPPER_VALIDATION,
        }
        doc = self._synthetic([guarded, dict(guarded)])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec04_legacy_wrapper_validation_version_fails(self):
        doc = self._synthetic([
            {
                "name": "Validate Gradle wrapper",
                "if": "${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}",
                "uses": "gradle/actions/wrapper-validation@v4",
            },
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec05_missing_wrapper_validation_step_fails_closed(self):
        doc = self._synthetic([
            {"name": "Checkout repository", "uses": "actions/checkout@v7"},
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec06_empty_hashfiles_guard_fails(self):
        doc = self._synthetic([
            {
                "name": "Validate Gradle wrapper",
                "if": "${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') == '' }}",
                "uses": WRAPPER_VALIDATION,
            },
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec07_guard_with_always_shortcircuit_fails(self):
        doc = self._synthetic([
            {
                "name": "Validate Gradle wrapper",
                "if": "${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' || always() }}",
                "uses": WRAPPER_VALIDATION,
            },
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)

    def test_ec08_continue_on_error_on_wrapper_validation_fails(self):
        doc = self._synthetic([
            {
                "name": "Validate Gradle wrapper",
                "if": "${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}",
                "continue-on-error": True,
                "uses": WRAPPER_VALIDATION,
            },
        ])
        with self.assertRaises(AssertionError):
            assert_wrapper_validation_guarded(doc)


if __name__ == "__main__":
    unittest.main()
