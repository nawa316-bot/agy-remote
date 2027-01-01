"""Static guards G-01 / G-02 / G-03 + Dual-Mode YAML parser parity.

Proyek : agy-remote (proj-cbcfddd5)
Owner  : QA — hanya menulis di tests/ (boundary QA: tidak menyentuh backend/frontend).
Mode   : fail-closed, stdlib-only. PyYAML bersifat OPSIONAL (bila import gagal,
         fallback ke parser stdlib tests/workflow_dag_utils.py). Job CI 'contracts'
         tidak boleh bergantung pada PyYAML.

Guard yang ditegakkan:
  G-01  Menolak kunci YAML ganda (duplicate key) dalam satu mapping.
        Kasus nyata ep-e20f5fc7: DUA blok `outputs:` pada job `contracts`.
        Implementasi raw-text (line-based, mode-independent) karena parser
        terstruktur — PyYAML SafeLoader maupun fallback stdlib — sama-sama
        last-wins dan tidak melaporkan duplikasi (blind spot teruji di bawah).
  G-02  Step-id <-> outputs parity: setiap referensi `steps.<id>.outputs.<X>`
        wajib punya step `id: <id>` di job yang sama. Tambahan: bila step sumber
        menulis ke GITHUB_OUTPUT, nama output yang direferensikan wajib benar-benar
        ditulis oleh step tsb (mencegah output hantu yang selalu kosong).
  G-03  Menolak step `run:` yang memakai variabel shell yang tidak dideklarasikan
        pada rantai env GitHub Actions (workflow -> job -> step) maupun yang
        dipropagasikan dari step sebelumnya via GITHUB_ENV, dan bukan variabel
        yang di-assign di dalam script itu sendiri.
        Catatan deviasi (dokumentasi eksplisit untuk architect): aturan literal
        "hanya step-level env:" akan false-positive pada (a) step 'Resolve release
        SHA from tag' yang sah memakai RELEASE_TAG dari workflow env (L21-22) dan
        (b) AGY_KEYSTORE_PATH yang dipropagasikan via GITHUB_ENV (L193). Kasus
        ep-e20f5fc7 (variabel hanya ada di env step LAIN) tetap tertangkap dan
        diuji dengan fixture negatif terisolasi.

Referensi: ep-e20f5fc7, ep-495ddf2b (Dual-Mode YAML Parser Parity),
           docs/PRD_RELEASE_BY_TAG_REPLAN_R2.md V-01..V-04.
"""

from __future__ import annotations

import os
import re
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
if HERE not in sys.path:
    sys.path.insert(0, HERE)

RELEASE_YML = os.path.join(ROOT, ".github", "workflows", "release.yml")
BUILD_YML = os.path.join(ROOT, ".github", "workflows", "build.yml")

try:  # opsional — jangan pernah hard-require (lihat docstring)
    import yaml as _yaml  # type: ignore
except Exception:  # pragma: no cover - environment dependent
    _yaml = None

from workflow_dag_utils import parse_workflow_text  # noqa: E402


# --------------------------------------------------------------------------
# G-01: duplicate YAML key (raw-text, mode-independent)
# --------------------------------------------------------------------------

_MAP_KEY_RE = re.compile(
    r"^(?:\"(?P<dq>[^\"]+)\"|'(?P<sq>[^']+)'|(?P<bare>[A-Za-z0-9_.\-/]+))"
    r"\s*:(?:\s+(?P<rest>.*))?$"
)
_BLOCK_SCALAR_RE = re.compile(r":\s*[|>][+-]?\s*(?:#.*)?$")


def find_duplicate_keys(text: str) -> list:
    """Kembalikan daftar temuan kunci ganda; kosong = bersih.

    Mendeteksi per-mapping (bukan per-file) sehingga kunci `name:` yang berulang
    antar step/list-item yang BERBEDA tidak dianggap duplikat.
    """
    findings = []
    contexts = []  # tiap ctx: indent, keys, first_lines, label, last_key
    in_block = False
    block_indent = -1

    for line_no, raw in enumerate(text.splitlines(), start=1):
        if not raw.strip():
            continue
        indent = len(raw) - len(raw.lstrip(" "))
        stripped = raw.strip()

        if in_block:
            if indent > block_indent:
                continue
            in_block = False
            block_indent = -1
        if stripped.startswith("#"):
            continue

        force_new = False
        content = stripped
        if content == "-" or content.startswith("- "):
            rest = content[2:].strip() if content.startswith("- ") else ""
            if not _MAP_KEY_RE.match(rest):
                continue  # list item skalar (mis. `- contracts`)
            content = rest
            force_new = True  # tiap list-item mapping = mapping baru
        eff_indent = indent + 2 if force_new else indent

        while contexts and contexts[-1]["indent"] > eff_indent:
            contexts.pop()
        if contexts and contexts[-1]["indent"] == eff_indent and not force_new:
            ctx = contexts[-1]
        else:
            parent = None
            for cand in reversed(contexts):
                if cand["indent"] < eff_indent and cand.get("last_key"):
                    parent = cand
                    break
            if parent is None:
                label = ""
            elif parent["label"]:
                label = parent["label"] + "." + parent["last_key"]
            else:
                label = parent["last_key"]
            ctx = {"indent": eff_indent, "keys": set(), "first_lines": {}, "label": label, "last_key": None}
            contexts.append(ctx)

        match = _MAP_KEY_RE.match(content)
        if not match:
            continue
        key = match.group("dq") or match.group("sq") or match.group("bare")
        rest = match.group("rest")

        if key in ctx["keys"]:
            findings.append(
                "duplicate key '%s' pada mapping '%s' (baris %d; pertama kali baris %s)"
                % (key, ctx["label"] or "<root>", line_no, ctx["first_lines"].get(key))
            )
        else:
            ctx["keys"].add(key)
            ctx["first_lines"][key] = line_no
        ctx["last_key"] = key

        if rest is not None and _BLOCK_SCALAR_RE.search(content):
            in_block = True
            block_indent = indent

    return findings


# --------------------------------------------------------------------------
# Loader dual-mode + ekstraksi facts terstruktur
# --------------------------------------------------------------------------


def _normalize_bool_keys(node):
    """PyYAML (YAML 1.1) mengubah key `on:` menjadi bool True; normalkan kembali."""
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


def load_structured(text: str, mode: str = "auto"):
    """Kembalikan (data, mode_dipakai). mode: auto | pyyaml | stdlib."""
    if mode == "pyyaml" or (mode == "auto" and _yaml is not None):
        if _yaml is None:
            raise AssertionError("PyYAML tidak tersedia di interpreter ini; mode 'pyyaml' tidak dapat diuji")
        return _normalize_bool_keys(_yaml.safe_load(text)), "pyyaml"
    return parse_workflow_text(text), "stdlib"


def _as_list(value):
    if value is None:
        return []
    if isinstance(value, (list, tuple)):
        return list(value)
    return [value]


def extract_facts(workflow) -> dict:
    """Field TERSTRUKTUR per job: needs / permissions / steps (id, env_keys, run)."""
    jobs = workflow.get("jobs") or {}
    facts = {}
    for job_id, job in jobs.items():
        if not isinstance(job, dict):
            continue
        steps = []
        for step in _as_list(job.get("steps")):
            if not isinstance(step, dict):
                continue
            env = step.get("env")
            outputs = step.get("outputs")
            steps.append(
                {
                    "id": step.get("id"),
                    "name": step.get("name"),
                    "env_keys": sorted(env.keys()) if isinstance(env, dict) else [],
                    "has_run": isinstance(step.get("run"), str),
                    "outputs_keys": sorted(outputs.keys()) if isinstance(outputs, dict) else [],
                }
            )
        perms = job.get("permissions")
        facts[str(job_id)] = {
            "needs": [str(n) for n in _as_list(job.get("needs"))],
            "permissions": dict(perms) if isinstance(perms, dict) else {},
            "steps": steps,
        }
    return facts


# --------------------------------------------------------------------------
# G-02: step-id <-> outputs parity
# --------------------------------------------------------------------------

_STEP_REF_RE = re.compile(r"\$\{\{\s*steps\.([A-Za-z0-9_-]+)\.outputs\.([A-Za-z0-9_-]+)\s*\}\}")
_ENV_WRITE_RE = re.compile(r"echo\s+\"?([A-Za-z0-9_]+)=")


def _walk_strings(node):
    if isinstance(node, str):
        yield node
    elif isinstance(node, dict):
        for value in node.values():
            for found in _walk_strings(value):
                yield found
    elif isinstance(node, list):
        for value in node:
            for found in _walk_strings(value):
                yield found


def step_output_parity_violations(workflow) -> list:
    violations = []
    jobs = workflow.get("jobs") or {}
    for job_id, job in jobs.items():
        if not isinstance(job, dict):
            continue
        steps = [s for s in _as_list(job.get("steps")) if isinstance(s, dict)]
        ids = {str(s["id"]) for s in steps if isinstance(s.get("id"), str)}
        refs = []

        job_outputs = job.get("outputs")
        if isinstance(job_outputs, dict):
            for name, expr in job_outputs.items():
                for chunk in _walk_strings(expr):
                    for m in _STEP_REF_RE.finditer(chunk):
                        refs.append(("jobs.%s.outputs.%s" % (job_id, name), m.group(1), m.group(2)))

        for step in steps:
            label = step.get("id") or step.get("name") or "<unnamed>"
            for chunk in _walk_strings(step):
                for m in _STEP_REF_RE.finditer(chunk):
                    refs.append(("jobs.%s.steps[%s]" % (job_id, label), m.group(1), m.group(2)))

        for loc, step_id, out_name in refs:
            if step_id not in ids:
                violations.append(
                    "%s: referensi steps.%s.outputs.%s tanpa step 'id: %s' di job '%s' (id tersedia: %s)"
                    % (loc, step_id, out_name, step_id, job_id, sorted(ids) or "<tidak ada>")
                )
                continue
            target = next(s for s in steps if str(s.get("id")) == step_id)
            run = target.get("run")
            if isinstance(run, str) and "GITHUB_OUTPUT" in run:
                written = set(_ENV_WRITE_RE.findall(run))
                if out_name not in written:
                    violations.append(
                        "%s: output '%s' direferensikan dari steps.%s tetapi step tsb hanya menulis %s ke GITHUB_OUTPUT"
                        % (loc, out_name, step_id, sorted(written) or "<tidak ada>")
                    )
    return violations


# --------------------------------------------------------------------------
# G-03: shell variable tanpa deklarasi env
# --------------------------------------------------------------------------

_SHELL_BUILTINS = {
    "HOME", "PATH", "PWD", "OLDPWD", "SHELL", "USER", "LOGNAME", "HOSTNAME",
    "CI", "TMPDIR", "LANG", "LC_ALL", "TZ", "DISPLAY", "INVOCATION_ID", "JOURNAL_STREAM",
    "RUNNER_TEMP", "RUNNER_OS", "RUNNER_ARCH", "RUNNER_TOOL_CACHE", "RUNNER_DEBUG",
    "GITHUB_ENV", "GITHUB_OUTPUT", "GITHUB_PATH", "GITHUB_WORKSPACE",
    "GITHUB_REPOSITORY", "GITHUB_REF", "GITHUB_REF_NAME", "GITHUB_SHA", "GITHUB_ACTOR",
    "GITHUB_TOKEN", "GITHUB_STEP_SUMMARY", "GITHUB_API_URL", "GITHUB_SERVER_URL",
    "GITHUB_RUN_ID", "GITHUB_HEAD_REF", "GITHUB_BASE_REF", "GH_TOKEN",
    "JAVA_HOME", "JAVA_TOOL_OPTIONS", "GRADLE_HOME", "GRADLE_USER_HOME",
    "ANDROID_HOME", "ANDROID_SDK_ROOT", "DEBIAN_FRONTEND",
    "XDG_CACHE_HOME", "XDG_CONFIG_HOME",
}


def _assigned_vars(script: str) -> set:
    names = set()
    names.update(re.findall(r"(?m)^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=", script))
    names.update(re.findall(r"\bfor\s+([A-Za-z_][A-Za-z0-9_]*)\s+in\b", script))
    names.update(re.findall(r"\blocal\s+([A-Za-z_][A-Za-z0-9_]*)", script))
    names.update(re.findall(r"\bread\s+(?:-[A-Za-z]+\s+)*([A-Za-z_][A-Za-z0-9_]*)", script))
    return names


def _referenced_vars(script: str) -> set:
    cleaned = re.sub(r"\$\{\{.*?\}\}", " ", script, flags=re.S)
    names = set(re.findall(r"\$\{([A-Za-z_][A-Za-z0-9_]*)\}", cleaned))
    names.update(re.findall(r"\$([A-Za-z_][A-Za-z0-9_]*)", cleaned))
    return names


def undeclared_shell_var_violations(workflow) -> list:
    violations = []
    jobs = workflow.get("jobs") or {}
    wf_env = workflow.get("env") if isinstance(workflow.get("env"), dict) else {}
    for job_id, job in jobs.items():
        if not isinstance(job, dict):
            continue
        job_env = job.get("env") if isinstance(job.get("env"), dict) else {}
        propagated = set()
        for step in _as_list(job.get("steps")):
            if not isinstance(step, dict):
                continue
            run = step.get("run")
            if not isinstance(run, str):
                continue
            step_env = step.get("env") if isinstance(step.get("env"), dict) else {}
            declared = (
                set(wf_env)
                | set(job_env)
                | set(step_env)
                | propagated
                | _assigned_vars(run)
                | _SHELL_BUILTINS
            )
            label = step.get("id") or step.get("name") or "<unnamed>"
            for name in sorted(_referenced_vars(run) - declared):
                violations.append(
                    "jobs.%s.steps[%s]: variabel shell '${%s}' dipakai di run: tanpa deklarasi env "
                    "(workflow/job/step), tanpa propagasi GITHUB_ENV, dan tidak di-assign di script"
                    % (job_id, label, name)
                )
            propagated.update(_ENV_WRITE_RE.findall(run))
    return violations


# --------------------------------------------------------------------------
# G-04 (meta): larangan assertion substring pada str(dict)
# --------------------------------------------------------------------------

_STRUCT_NAME = r"(?:job_body|job_text|job|step|workflow|wf|body|node|data)"
_DANGEROUS_ASSERT_RE = re.compile(
    r"assert\w*\([^\n]*\bstr\(\s*" + _STRUCT_NAME + r"\b", re.IGNORECASE
)
_DANGEROUS_RETURN_RE = re.compile(
    r"\breturn\s+str\(\s*" + _STRUCT_NAME + r"\b", re.IGNORECASE
)


def scan_str_dict_antipattern(tests_dir: str) -> list:
    findings = []
    for entry in sorted(os.listdir(tests_dir)):
        if not entry.endswith(".py"):
            continue
        path = os.path.join(tests_dir, entry)
        with open(path, "r", encoding="utf-8") as handle:
            for line_no, line in enumerate(handle.read().splitlines(), start=1):
                if _DANGEROUS_ASSERT_RE.search(line) or _DANGEROUS_RETURN_RE.search(line):
                    findings.append("%s:%d: %s" % (entry, line_no, line.strip()[:160]))
    return findings


# --------------------------------------------------------------------------
# Fixture negatif (terisolasi, membuktikan sifat fail-closed)
# --------------------------------------------------------------------------

NEG_G01_DUPLICATE_OUTPUTS = """name: Negative G01
on: workflow_dispatch
permissions:
  contents: read
jobs:
  contracts:
    runs-on: ubuntu-latest
    outputs:
      tag: ${{ steps.resolve.outputs.tag }}
    steps:
      - name: Resolve
        id: resolve
        run: echo "tag=1" >> "$GITHUB_OUTPUT"
    outputs:
      release_sha: ${{ steps.release_sha.outputs.release_sha }}
"""

NEG_G02_MISSING_STEP_ID = """name: Negative G02
on: workflow_dispatch
jobs:
  demo:
    runs-on: ubuntu-latest
    outputs:
      apk_sha256: ${{ steps.verify.outputs.apk_sha256 }}
    steps:
      - name: Build
        run: echo "nope=1" >> "$GITHUB_OUTPUT"
      - name: Consume
        env:
          X: ${{ steps.missing.outputs.x }}
        run: echo "${X}"
"""

NEG_G03_VAR_ONLY_IN_OTHER_STEP = """name: Negative G03
on: workflow_dispatch
jobs:
  demo:
    runs-on: ubuntu-latest
    steps:
      - name: Producer
        id: producer
        env:
          RELEASE_SHA: ${{ github.sha }}
        run: echo "sha=${RELEASE_SHA}" >> "$GITHUB_OUTPUT"
      - name: Consumer
        run: |
          set -euo pipefail
          if [ "${RELEASE_SHA}" = "x" ]; then
            echo "leak"
          fi
"""

POS_G03_WORKFLOW_ENV_INHERITANCE = """name: Positive G03
on: workflow_dispatch
env:
  RELEASE_TAG: v1.0.0
jobs:
  demo:
    runs-on: ubuntu-latest
    steps:
      - name: Uses workflow env
        run: echo "${RELEASE_TAG}"
"""

POS_G03_GITHUB_ENV_PROPAGATION = """name: Positive G03 propagation
on: workflow_dispatch
jobs:
  demo:
    runs-on: ubuntu-latest
    steps:
      - name: Export
        run: echo "AGY_KEYSTORE_PATH=/tmp/x" >> "$GITHUB_ENV"
      - name: Consume
        run: rm -f "${AGY_KEYSTORE_PATH}"
"""


def _read(path: str) -> str:
    if not os.path.isfile(path):
        raise AssertionError("File workflow tidak ditemukan: %s" % path)
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


# --------------------------------------------------------------------------
# Test cases
# --------------------------------------------------------------------------


class G01DuplicateKeyGuardTest(unittest.TestCase):
    """G-01: kunci YAML ganda dalam satu mapping wajib ditolak (fail-closed)."""

    def test_release_yml_has_no_duplicate_keys(self):
        findings = find_duplicate_keys(_read(RELEASE_YML))
        self.assertEqual([], findings, "G-01 violation di release.yml: %s" % findings)

    def test_build_yml_has_no_duplicate_keys(self):
        findings = find_duplicate_keys(_read(BUILD_YML))
        self.assertEqual([], findings, "G-01 violation di build.yml: %s" % findings)

    def test_negative_duplicate_outputs_block_is_rejected(self):
        findings = find_duplicate_keys(NEG_G01_DUPLICATE_OUTPUTS)
        self.assertEqual(1, len(findings), "harus tepat 1 temuan duplikasi, dapat: %s" % findings)
        self.assertIn("outputs", findings[0])
        self.assertIn("jobs.contracts", findings[0])

    def test_negative_duplicate_needs_key_is_rejected(self):
        fixture = (
            "name: Neg\non: workflow_dispatch\njobs:\n  a:\n    runs-on: ubuntu-latest\n"
            "    needs:\n      - b\n    needs:\n      - c\n    steps:\n      - run: echo ok\n"
        )
        findings = find_duplicate_keys(fixture)
        self.assertEqual(1, len(findings))
        self.assertIn("needs", findings[0])

    def test_repeated_keys_across_distinct_list_items_are_not_flagged(self):
        fixture = (
            "name: Pos\non: workflow_dispatch\njobs:\n  a:\n    runs-on: ubuntu-latest\n"
            "    steps:\n      - name: one\n        run: echo 1\n      - name: two\n        run: echo 2\n"
        )
        self.assertEqual([], find_duplicate_keys(fixture))

    def test_structured_parser_blind_spot_is_real(self):
        """Bukti mengapa G-01 harus raw-text: parser terstruktur last-wins."""
        for mode in ("stdlib", "pyyaml"):
            if mode == "pyyaml" and _yaml is None:
                continue
            data, used = load_structured(NEG_G01_DUPLICATE_OUTPUTS, mode)
            outputs = data["jobs"]["contracts"]["outputs"]
            self.assertNotIn(
                "tag",
                outputs,
                "mode %s: kunci pertama hilang (last-wins) — inilah blind spot yang wajib ditutup G-01" % used,
            )
            self.assertIn("release_sha", outputs)


class G02StepOutputParityTest(unittest.TestCase):
    """G-02: setiap steps.<id>.outputs.X harus punya step id:<id> di job sama."""

    def test_release_yml_step_id_outputs_parity(self):
        text = _read(RELEASE_YML)
        data, _used = load_structured(text, "auto")
        violations = step_output_parity_violations(data)
        self.assertEqual([], violations, "G-02 violation di release.yml: %s" % violations)

    def test_release_yml_expected_step_ids_present(self):
        data, _used = load_structured(_read(RELEASE_YML), "auto")
        facts = extract_facts(data)
        for job_id, expected in (
            ("contracts", {"resolve", "release_sha"}),
            ("verify-metadata", {"verify"}),
        ):
            self.assertIn(job_id, facts, "job %s tidak ditemukan" % job_id)
            actual = {s["id"] for s in facts[job_id]["steps"] if s["id"]}
            self.assertTrue(
                expected.issubset(actual),
                "job %s wajib punya id %s, dapat %s" % (job_id, sorted(expected), sorted(actual)),
            )

    def test_negative_missing_step_id_is_rejected(self):
        data, _used = load_structured(NEG_G02_MISSING_STEP_ID, "auto")
        violations = step_output_parity_violations(data)
        self.assertEqual(2, len(violations), "harus 2 violation (job outputs + step env), dapat: %s" % violations)
        self.assertTrue(any("steps.verify" in v for v in violations))
        self.assertTrue(any("steps.missing" in v for v in violations))

    def test_negative_ghost_output_name_is_rejected(self):
        fixture = (
            "name: Neg ghost\non: workflow_dispatch\njobs:\n  demo:\n    runs-on: ubuntu-latest\n"
            "    outputs:\n      apk_sha256: ${{ steps.verify.outputs.apk_sha256 }}\n"
            "    steps:\n      - name: Verify\n        id: verify\n"
            "        run: echo \"other=1\" >> \"$GITHUB_OUTPUT\"\n"
        )
        data, _used = load_structured(fixture, "auto")
        violations = step_output_parity_violations(data)
        self.assertEqual(1, len(violations), "dapat: %s" % violations)
        self.assertIn("apk_sha256", violations[0])


class G03UndeclaredShellVarTest(unittest.TestCase):
    """G-03: variabel shell di run: wajib punya deklarasi env/propagasi."""

    def test_release_yml_has_no_undeclared_shell_vars(self):
        data, _used = load_structured(_read(RELEASE_YML), "auto")
        violations = undeclared_shell_var_violations(data)
        self.assertEqual([], violations, "G-03 violation di release.yml: %s" % violations)

    def test_publish_guard_steps_declare_release_tag_and_sha(self):
        """Permintaan literal architect: 2 step guard publish (L400-L427)."""
        data, _used = load_structured(_read(RELEASE_YML), "auto")
        steps = data["jobs"]["publish"]["steps"]
        wanted = ("Verify release SHA matches tag", "Verify tag exists on origin")
        guards = [
            s for s in steps
            if isinstance(s.get("name"), str) and any(s["name"].startswith(w) for w in wanted)
        ]
        self.assertGreaterEqual(len(guards), 2, "step guard publish tidak ditemukan")
        for step in guards:
            env_keys = set(step.get("env") or {})
            self.assertIn("RELEASE_TAG", env_keys, "step '%s' wajib mendeklarasikan RELEASE_TAG" % step["name"])
            self.assertIn("RELEASE_SHA", env_keys, "step '%s' wajib mendeklarasikan RELEASE_SHA" % step["name"])

    def test_negative_var_only_in_other_step_env_is_rejected(self):
        data, _used = load_structured(NEG_G03_VAR_ONLY_IN_OTHER_STEP, "auto")
        violations = undeclared_shell_var_violations(data)
        self.assertEqual(1, len(violations), "harus tepat 1 violation, dapat: %s" % violations)
        self.assertIn("RELEASE_SHA", violations[0])
        self.assertIn("Consumer", violations[0])

    def test_workflow_env_inheritance_is_honored(self):
        data, _used = load_structured(POS_G03_WORKFLOW_ENV_INHERITANCE, "auto")
        self.assertEqual([], undeclared_shell_var_violations(data))

    def test_github_env_propagation_is_honored(self):
        data, _used = load_structured(POS_G03_GITHUB_ENV_PROPAGATION, "auto")
        self.assertEqual([], undeclared_shell_var_violations(data))


class DualModeParserParityTest(unittest.TestCase):
    """ep-495ddf2b: guard wajib berperilaku identik di mode PyYAML & stdlib."""

    def _modes(self):
        modes = ["stdlib"]
        if _yaml is not None:
            modes.insert(0, "pyyaml")
        return modes

    def test_guards_identical_in_both_modes(self):
        text = _read(RELEASE_YML)
        signatures = {}
        for mode in self._modes():
            data, used = load_structured(text, mode)
            signatures[used] = (
                tuple(step_output_parity_violations(data)),
                tuple(undeclared_shell_var_violations(data)),
                tuple(find_duplicate_keys(text)),
            )
        self.assertEqual(1, len(set(signatures.values())), "hasil guard berbeda antar mode: %s" % signatures)

    def test_structured_fields_permissions_needs_steps(self):
        """Architect item (4): parser mengembalikan field terstruktur, bukan str."""
        for mode in self._modes():
            data, used = load_structured(_read(RELEASE_YML), mode)
            self.assertIsInstance(data, dict, "mode %s: root harus dict" % used)
            facts = extract_facts(data)
            self.assertIn("publish", facts)
            publish = facts["publish"]
            self.assertEqual(["contracts", "verify-metadata"], publish["needs"], "mode %s" % used)
            self.assertEqual({"contents": "write"}, publish["permissions"], "mode %s" % used)
            self.assertGreaterEqual(len(publish["steps"]), 5, "mode %s" % used)
            for job_id, job in facts.items():
                self.assertIn("needs", job)
                self.assertIn("permissions", job)
                self.assertIn("steps", job)
                self.assertNotIsInstance(job["steps"], str, "mode %s: steps job %s bukan list terstruktur" % (used, job_id))

    def test_no_substring_assertion_on_str_dict(self):
        """G-04 meta: larangan assertion substring pada representasi str() dari dict."""
        findings = scan_str_dict_antipattern(HERE)
        self.assertEqual(
            [],
            findings,
            "pola ep-495ddf2b masih ada (substring pada str(dict)) — pindah ke parser terstruktur: %s" % findings,
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
