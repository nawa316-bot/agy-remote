"""Compact, truncation-proof full-suite reporter (QA evidence, proj-cbcfddd5).

Menjalankan `unittest discover -s tests` secara programatik lalu mencetak ringkasan
padat (TOTAL/PASS/FAIL/ERROR/SKIP/EXIT + satu baris per failure) sehingga exit code
dan hitungan bisa dicatat verbatim di QA Report tanpa risiko stderr terpotong
(pelajaran ep-495ddf2b: DEPLOYMENT_LOG pernah klaim 36/36 PASS padahal full-suite exit=1).

Pemakaian:
    python3 tests/suite_report.py                     # full suite
    python3 tests/suite_report.py test_qa_contracts   # modul tertentu
"""

from __future__ import annotations

import io
import os
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)


def _pyyaml_state() -> str:
    try:
        import yaml  # noqa: F401
        return "available:" + str(getattr(yaml, "__version__", "?"))
    except Exception as exc:  # pragma: no cover - environment dependent
        return "absent:" + type(exc).__name__


def _module_names(suite) -> list:
    mods = set()

    def walk(s):
        for item in s:
            if isinstance(item, unittest.TestSuite):
                walk(item)
            else:
                mods.add(type(item).__module__)

    walk(suite)
    return sorted(mods)


def main(argv) -> int:
    for path in (ROOT, HERE):
        if path not in sys.path:
            sys.path.insert(0, path)
    os.chdir(ROOT)

    loader = unittest.TestLoader()
    if argv:
        suite = unittest.TestSuite()
        for name in argv:
            suite.addTests(loader.loadTestsFromName(name))
    else:
        suite = loader.discover(start_dir=HERE, pattern="test*.py", top_level_dir=HERE)

    stream = io.StringIO()
    result = unittest.TextTestRunner(stream=stream, verbosity=0).run(suite)

    total = result.testsRun
    skipped = len(getattr(result, "skipped", []) or [])
    bad = list(result.failures) + list(result.errors)
    passed = total - len(bad) - skipped

    print("PYTHON=" + sys.version.split()[0])
    print("PYYAML=" + _pyyaml_state())
    print("MODULES=%d" % len(_module_names(suite)))
    print("MODULE_LIST=" + ",".join(_module_names(suite)))
    print("SUITE_TOTAL=%d" % total)
    print("PASS=%d" % passed)
    print("FAIL=%d" % len(result.failures))
    print("ERROR=%d" % len(result.errors))
    print("SKIP=%d" % skipped)
    print("EXIT=%d" % (0 if result.wasSuccessful() else 1))
    print("--- FAILURE DETAILS (max 400 char/line) ---")
    if bad:
        for test, tb in bad:
            lines = [ln for ln in tb.strip().splitlines() if ln.strip()]
            msg = lines[-1] if lines else "<no message>"
            print("* %s :: %s" % (test.id(), msg[:400]))
    else:
        print("(none)")
    return 0 if result.wasSuccessful() else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
