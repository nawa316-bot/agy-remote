#!/usr/bin/env python3
"""R2 atomic fix (T-R2-03 + T-R2-04) untuk .github/workflows/release.yml."""
import re
import sys
import pathlib

path = pathlib.Path(".github/workflows/release.yml")
lines = path.read_text(encoding="utf-8").splitlines()
n = len(lines)

job_re = re.compile(r"^  ([A-Za-z0-9_-]+):\s*$")
job_starts = []
for idx, ln in enumerate(lines):
    m = job_re.match(ln)
    if m:
        job_starts.append((m.group(1), idx))

jobs = []
for k, (name, start) in enumerate(job_starts):
    end = job_starts[k + 1][1] if k + 1 < len(job_starts) else n
    jobs.append((name, start, end))


def job_for(idx):
    for name, s, e in jobs:
        if s <= idx < e:
            return name, s, e
    return None, 0, 0


step_re = re.compile(r"^(\s*)- ")
out = []
changed = []
i = 0
while i < n:
    m = step_re.match(lines[i])
    if not m:
        out.append(lines[i])
        i += 1
        continue
    indent = m.group(1)
    j = i + 1
    while j < n:
        ln = lines[j]
        if ln.strip() == "":
            j += 1
            continue
        if len(ln) - len(ln.lstrip()) <= len(indent):
            break
        j += 1
    block = lines[i:j]
    text = "\n".join(block)
    has_env = any(re.match(r"^\s*env:\s*$", b) for b in block)
    job_name, js, je = job_for(i)
    job_text = "\n".join(lines[js:je])
    needs_contracts = "contracts" in job_text
    if "RELEASE_SHA" in text and not has_env and needs_contracts:
        key = indent + "  "
        out.append(block[0])
        out.append(key + "env:")
        out.append(key + "  RELEASE_TAG: ${{ needs.contracts.outputs.tag }}")
        out.append(key + "  RELEASE_SHA: ${{ needs.contracts.outputs.release_sha }}")
        out.extend(block[1:])
        changed.append(block[0].strip())
    else:
        out.extend(block)
    i = j

path.write_text("\n".join(out) + "\n", encoding="utf-8")
print("PATCHED_STEPS:", changed)

errors = []
for name, s, e in jobs:
    body = lines[s:e]
    ids = set()
    for ln in body:
        mm = re.match(r"^\s+id:\s*([A-Za-z0-9_-]+)\s*$", ln)
        if mm:
            ids.add(mm.group(1))
    for ln in body:
        for ref in re.findall(r"steps\.([A-Za-z0-9_-]+)\.outputs", ln):
            if ref not in ids:
                errors.append("job %s: steps.%s.outputs tanpa id yang cocok" % (name, ref))
if errors:
    print("STEP_ID_ERRORS:", errors)
    sys.exit(1)
print("STEP_ID_OUTPUTS_OK")
