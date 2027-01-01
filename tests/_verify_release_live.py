import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request

REPO = "nawa316-bot/agy-remote"
BASE = "https://api.github.com/repos/" + REPO
EXPECTED_MAIN = "a9e469683e43f394edc63558834e05ee320689bf"
RUN_ID = "53200718223"
TAG = "v1.0.0"

tok = ""
with open("/home/nawa316/ai-dev-team/.env") as f:
    for line in f:
        if line.startswith("GITHUB_TOKEN="):
            tok = line.strip().split("=", 1)[1].strip().strip('"').strip("'")

class NoAuthRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new_req = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new_req is not None and "github.com" not in newurl:
            new_req.remove_header("Authorization")
        return new_req

opener = urllib.request.build_opener(NoAuthRedirect)

def get(url, accept="application/vnd.github+json", auth=True):
    headers = {"Accept": accept, "User-Agent": "qa-verify"}
    if auth and tok:
        headers["Authorization"] = "Bearer " + tok
    req = urllib.request.Request(url, headers=headers)
    with opener.open(req, timeout=60) as r:
        return r.read()

def jget(path):
    return json.loads(get(BASE + path).decode("utf-8"))

out = {}
out["main_ref"] = jget("/git/ref/heads/main")["object"]["sha"]
tref = jget("/git/ref/tags/" + TAG)
out["tag_ref"] = {"ref": tref["ref"], "obj_sha": tref["object"]["sha"], "obj_type": tref["object"]["type"]}
if tref["object"]["type"] == "tag":
    tobj = jget("/git/tags/" + tref["object"]["sha"])
    out["tag_ref"]["target_sha"] = tobj["object"]["sha"]
    out["tag_ref"]["tag_message"] = tobj.get("message", "")[:200]
else:
    out["tag_ref"]["target_sha"] = tref["object"]["sha"]

run = jget("/actions/runs/" + RUN_ID)
out["run"] = {k: run.get(k) for k in ["id", "name", "path", "event", "head_branch", "head_sha", "status", "conclusion", "html_url", "run_attempt"]}
wf = jget("/actions/workflows/" + str(run["workflow_id"]))
out["workflow"] = {"id": wf.get("id"), "name": wf.get("name"), "path": wf.get("path"), "state": wf.get("state")}

jobs = jget("/actions/runs/" + RUN_ID + "/jobs?per_page=100")
out["jobs_total"] = jobs.get("total_count")
out["jobs"] = [{"id": j["id"], "name": j["name"], "status": j["status"], "conclusion": j["conclusion"], "url": j["html_url"]} for j in jobs["jobs"]]

rel = jget("/releases/tags/" + TAG)
out["release"] = {k: rel.get(k) for k in ["id", "tag_name", "target_commitish", "name", "draft", "prerelease", "html_url"]}
out["release"]["body_len"] = len(rel.get("body") or "")
out["release"]["body_head"] = (rel.get("body") or "")[:400]
out["release"]["assets"] = [{"id": a["id"], "name": a["name"], "size": a["size"], "digest": a.get("digest"), "url": a["browser_download_url"]} for a in rel.get("assets", [])]

asset_data = {}
for a in rel.get("assets", []):
    data = None
    try:
        data = get(a["browser_download_url"], accept="application/octet-stream", auth=False)
    except Exception:
        data = get(BASE + "/releases/assets/" + str(a["id"]), accept="application/octet-stream", auth=True)
    asset_data[a["name"]] = data

apk_name = "agy-remote-v1.0.0.apk"
if apk_name in asset_data:
    apk_sha = hashlib.sha256(asset_data[apk_name]).hexdigest()
    out["apk_sha256_computed"] = apk_sha
    out["apk_size"] = len(asset_data[apk_name])
    for k in asset_data:
        if k.endswith(".sha256"):
            txt = asset_data[k].decode("utf-8", "replace").strip()
            out["sha256_file_name"] = k
            out["sha256_file_content"] = txt
            out["sha256_matches"] = apk_sha in txt
        if k.endswith("release-notes.md"):
            out["notes_asset_head"] = asset_data[k].decode("utf-8", "replace")[:500]

# Compare with release asset digest if provided
for a in out["release"]["assets"]:
    if a["name"] == apk_name and a.get("digest"):
        out["apk_digest_field_match"] = (a["digest"] == "sha256:" + out.get("apk_sha256_computed", ""))

try:
    var = jget("/actions/variables/AGY_RELEASE_CERT_SHA256")
    out["cert_pin_var"] = var.get("value")
except Exception as e:
    out["cert_pin_var_error"] = str(e)

# Verify-metadata job log excerpt
vm_jobs = [j for j in out["jobs"] if "Verify APK Metadata" in j["name"]]
if vm_jobs:
    try:
        log_bytes = get(BASE + "/actions/jobs/" + str(vm_jobs[0]["id"]) + "/logs", accept="text/plain")
        log_txt = log_bytes.decode("utf-8", "replace")
        interesting = []
        for ln in log_txt.splitlines():
            low = ln.lower()
            if any(w in low for w in ["cert", "sha256", "versioncode", "versionname", "applicationid", "fail-closed", "verified", "ok"]) and "token" not in low:
                interesting.append(ln[-220:])
        out["verify_metadata_log_excerpt"] = interesting[-35:]
    except Exception as e:
        out["verify_metadata_log_error"] = str(e)

# Static guard inspection on release.yml
with open(".github/workflows/release.yml") as f:
    rel_yml = f.read()
out["release_yml_continue_on_error"] = re.findall(r"continue-on-error[^\n]*", rel_yml)
cert_lines = []
lines = rel_yml.splitlines()
for i, ln in enumerate(lines):
    if "AGY_RELEASE_CERT_SHA256" in ln or "EXPECTED_CERT_SHA256" in ln or "CERT_SHA256" in ln:
        for j in range(max(0, i - 2), min(len(lines), i + 6)):
            cert_lines.append(str(j + 1) + ": " + lines[j])
        cert_lines.append("---")
out["cert_guard_snippets"] = cert_lines[:80]

# PRD AC/EC extraction
for p in ["docs/PRD_RELEASE_PUBLISH_TAG_V1.md", "docs/PRD_RELEASE_PUBLISH_TAG_V1_REPLAN_R1.md"]:
    if os.path.exists(p):
        with open(p) as f:
            txt = f.read()
        ac_ec = sorted(set(re.findall(r"(?:AC|EC)(?:-[A-Z0-9]+)+\d*", txt)))
        out["ac_ec_" + os.path.basename(p)] = ac_ec
        # print table rows containing AC- or EC-
        rows = [ln for ln in txt.splitlines() if ("AC-" in ln or "EC-" in ln) and ln.strip().startswith("|")]
        out["ac_ec_rows_" + os.path.basename(p)] = rows[:40]

# Run full unittest suite (stdlib + default)
proc = subprocess.run([sys.executable, "-m", "unittest", "discover", "-s", "tests"], capture_output=True, text=True, timeout=180)
out["unittest_exit"] = proc.returncode
out["unittest_tail"] = (proc.stderr or proc.stdout)[-1500:]

print(json.dumps(out, indent=2))
