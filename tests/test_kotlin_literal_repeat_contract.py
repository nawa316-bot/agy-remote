"""Static contract guard: Kotlin Char literal must not call .repeat(...).

Grounded in GitHub Actions run 53135950414 / job 164542736795 (proj-ea77bbf4):
`app/src/test/java/com/agy/remote/files/DownloadCoordinatorFilenameTest.kt:31:87
Unresolved reference 'repeat'.` — caused by `'a'.repeat(300)` on a Char literal.

Pure Python 3 stdlib, no Gradle/JDK required (sandbox-safe).
"""

import pathlib
import re
import unittest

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

# 'x'.repeat(  or  '\n'.repeat(  -> Char receiver, illegal in Kotlin
CHAR_REPEAT = re.compile(r"'(?:\\.|[^'\\])'\.repeat\(")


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

    def test_download_coordinator_test_uses_string_literal(self):
        self.assertTrue(FIXED_FILE.is_file(), f"Missing file: {FIXED_FILE}")
        text = FIXED_FILE.read_text(encoding="utf-8")
        self.assertIn('"a".repeat(300)', text)
        self.assertNotIn("'a'.repeat(", text)


if __name__ == "__main__":
    unittest.main()
