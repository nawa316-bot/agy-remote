"""Static contract guard: Kotlin Char literal must not call .repeat(...).

Grounded in GitHub Actions run 53135950414 / job 164542736795 (proj-ea77bbf4):
`app/src/test/java/com/agy/remote/files/DownloadCoordinatorFilenameTest.kt:31:87
Unresolved reference 'repeat'.` — caused by `'a'.repeat(300)` on a Char literal.

Pure Python 3 stdlib, no Gradle/JDK required (sandbox-safe).
"""

import pathlib
import re
import sys
import tempfile
import unittest
from unittest import mock

REPO_ROOT = pathlib.Path(__file__).resolve().parents[1]
APP_SRC = REPO_ROOT / "app" / "src"
FIXED_FILE = (
    REPO_ROOT
    / "app"
    / "src"
    / "test"
    / "java"
    / "com"
    / "agy"
    / "remote"
    / "files"
    / "DownloadCoordinatorFilenameTest.kt"
)

# 'x'.repeat(, '\n'.repeat( or '\u0041'.repeat( -> Char receiver, illegal in Kotlin.
# Heuristic limitation: only Char *literals* are detected, not Char-typed variables;
# the Kotlin compiler (CI testDebugUnitTest) remains the authoritative gate.
CHAR_REPEAT = re.compile(r"'(?:\\(?:u[0-9A-Fa-f]{4}|.)|[^'\\])'\.repeat\(")


def _kotlin_files():
    if not APP_SRC.is_dir():
        return []
    return sorted(p for p in APP_SRC.rglob("*.kt") if p.is_file())


class KotlinLiteralRepeatContract(unittest.TestCase):
    def test_scan_has_coverage(self):
        files = _kotlin_files()
        self.assertGreaterEqual(
            len(files), 20, "Static scan must cover the Kotlin sources under app/src"
        )

    def test_no_char_literal_repeat_in_kotlin_sources(self):
        offenders = []
        for path in _kotlin_files():
            text = path.read_text(encoding="utf-8")
            for lineno, line in enumerate(text.splitlines(), start=1):
                if CHAR_REPEAT.search(line):
                    rel = path.relative_to(REPO_ROOT).as_posix()
                    offenders.append(f"{rel}:{lineno}: {line.strip()}")
        self.assertEqual(
            [],
            offenders,
            "Char literals do not have .repeat(Int); use a String literal instead",
        )

    def test_regex_self_check(self):
        for bad in ("'x'.repeat(3)", "'\\n'.repeat(2)", "'\\u0041'.repeat(3)", "${'a'.repeat(300)}"):
            self.assertIsNotNone(CHAR_REPEAT.search(bad), bad)
        for ok in ('"x".repeat(3)', '"a".repeat(300)', '"it\'s".repeat(2)'):
            self.assertIsNone(CHAR_REPEAT.search(ok), ok)

    def test_download_coordinator_test_uses_string_literal(self):
        self.assertTrue(FIXED_FILE.is_file(), f"Missing file: {FIXED_FILE}")
        text = FIXED_FILE.read_text(encoding="utf-8")
        self.assertIn('"a".repeat(300)', text)
        self.assertNotIn("'a'.repeat(", text)


class NegativeGuardScenarios(unittest.TestCase):
    """EC-01..EC-03: run the real guard against a temporary tree; it must FAIL.

    `errors` must stay empty so the guard fails on its assertion, not on a crash.
    """

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = pathlib.Path(tmp.name).resolve()
        self.app_src = self.root / "app" / "src"
        self.app_src.mkdir(parents=True)

    def _run_guard(self, test_name):
        result = unittest.TestResult()
        with mock.patch.multiple(
            sys.modules[__name__],
            REPO_ROOT=self.root,
            APP_SRC=self.app_src,
            FIXED_FILE=self.app_src / "DownloadCoordinatorFilenameTest.kt",
        ):
            KotlinLiteralRepeatContract(test_name).run(result)
        self.assertEqual(1, result.testsRun)
        self.assertEqual([], result.errors, "Guard must fail by assertion, not crash")
        return result

    def test_ec_01_new_char_literal_repeat_fails_guard(self):
        source = self.app_src / "Offender.kt"
        name = "test_no_char_literal_repeat_in_kotlin_sources"

        source.write_text('val s = "a".repeat(3)\n', encoding="utf-8")
        self.assertEqual([], self._run_guard(name).failures, "Control must pass")

        source.write_text("val s = 'a'.repeat(3)\n", encoding="utf-8")
        failures = self._run_guard(name).failures
        self.assertEqual(1, len(failures), "EC-01: offending Char literal must fail")
        self.assertIn("app/src/Offender.kt:1", failures[0][1])

    def test_ec_02_missing_fixed_test_file_fails_guard(self):
        failures = self._run_guard(
            "test_download_coordinator_test_uses_string_literal"
        ).failures
        self.assertEqual(1, len(failures), "EC-02: missing file must fail")
        self.assertIn("Missing file", failures[0][1])

    def test_ec_03_low_coverage_fails_guard(self):
        for index in range(19):
            (self.app_src / f"F{index}.kt").write_text("", encoding="utf-8")
        failures = self._run_guard("test_scan_has_coverage").failures
        self.assertEqual(1, len(failures), "EC-03: fewer than 20 files must fail")


if __name__ == "__main__":
    unittest.main()
