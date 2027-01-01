"""Run full unittest discovery with PyYAML blocked (stdlib fallback parity mode).

Usage (no shell operators needed): python3 tests/run_stdlib_suite.py
"""
import sys
import unittest

for _name in list(sys.modules):
    if _name == "yaml" or _name.startswith("yaml."):
        del sys.modules[_name]
# In CPython, sys.modules['yaml'] = None makes `import yaml` raise ImportError,
# which triggers the stdlib fallback branch of workflow_dag_utils.
sys.modules["yaml"] = None


def main():
    suite = unittest.defaultTestLoader.discover("tests")
    result = unittest.TextTestRunner(verbosity=2).run(suite)
    ok = result.wasSuccessful() and result.testsRun > 0
    yaml_state = "None (blocked)" if sys.modules.get("yaml") is None else repr(sys.modules.get("yaml"))
    print("MODE=stdlib_fallback sys.modules['yaml']=%s" % yaml_state)
    print(
        "SUITE_TOTAL=%d PASS=%d FAIL=%d ERROR=%d SKIP=%d EXIT=%d"
        % (
            result.testsRun,
            result.testsRun - len(result.failures) - len(result.errors) - len(result.skipped),
            len(result.failures),
            len(result.errors),
            len(result.skipped),
            0 if ok else 1,
        )
    )
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
