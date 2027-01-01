#!/usr/bin/env python3
"""Diagnostic devops (proj-0c5e8d5b, 1 langkah).

- Ekstrak signer cert SHA-256 dari APK artifact run 53194642675 (dan run 53200718223).
- Konfirmasi keystore yang dipakai job build (H1: keystore AGY terprovisi cocok var pin;
  H2: keystore lain/debug) lewat log job build/verify.
Tanpa perubahan kode app/workflow dan tanpa melonggarkan gate cert-pin.
"""
import hashlib
import io
import json
import struct
import urllib.error
import urllib.request
import zipfile

ENV = "/home/nawa316/ai-dev-team/.env"
REPO = "nawa316-bot/agy-remote"
RUN_FAIL = 53194642675
RUN_OK = 53200718223
BUILD_JOB_FAILRUN = 164728814679
PINNED = "130d2495468dfa8e54997b3b7a6deaec81e9c1a6f06322e0dc8251f4fe5ac852"
KEYS = ("keystore", "apksigner", "signer", "signing", "key alias", "key_alias",
        "agy_key", "certificate", "jarsigner")


def _load_token():
    try:
        for line in open(ENV):
            if line.startswith("GITHUB_TOKEN="):
                return line.split("=", 1)[1].strip()
    except OSError:
        pass
    return ""


TOK = _load_token()


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


_OP = urllib.request.build_opener(_NoRedirect)


def _open(url, auth=True, accept="application/vnd.github+json"):
    h = {"Accept": accept, "User-Agent": "agy-devops-diag"}
    if auth and TOK:
        h["Authorization"] = "Bearer " + TOK
    r = urllib.request.Request(url, headers=h)
    try:
        resp = _OP.open(r)
        return resp.status, dict(resp.headers), resp.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()


def _follow(url, auth=True, accept="application/vnd.github+json"):
    st, hd, body = _open(url, auth=auth, accept=accept)
    if st in (301, 302, 303, 307, 308):
        loc = hd.get("Location") or hd.get("location")
        if loc:
            st2, _, body2 = _open(loc, auth=False, accept="*/*")
            return st2, body2
    return st, body


def api_get(path):
    return _open("https://api.github.com" + path)


def run_artifacts(run_id):
    st, _, body = api_get("/repos/%s/actions/runs/%d/artifacts" % (REPO, run_id))
    print("ARTIFACTS_HTTP run=%d status=%s" % (run_id, st))
    if st != 200:
        print("ARTIFACTS_BODY", body[:300])
        return []
    arts = json.loads(body).get("artifacts", [])
    for a in arts:
        print("ART", a["id"], a["name"], a["size_in_bytes"],
              "expired=%s" % a["expired"])
    return arts


def fetch_apk(art):
    st, body = _follow(art["archive_download_url"], auth=True, accept="*/*")
    print("DOWNLOAD", art["name"], "status=%s" % st, "bytes=%d" % len(body))
    if st != 200:
        print("DOWNLOAD_BODY", body[:200])
        return None, None
    zf = zipfile.ZipFile(io.BytesIO(body))
    for n in zf.namelist():
        print("ZIP", n, zf.getinfo(n).file_size)
        if n.lower().endswith(".apk"):
            return n, zf.read(n)
    return None, None


def signer_certs(apk):
    """Parse APK Signing Block v2 -> daftar SHA-256 cert signer."""
    d = apk
    eocd = d.rfind(b"PK\x05\x06")
    if eocd == -1:
        return []
    cd_off = struct.unpack_from("<I", d, eocd + 16)[0]
    if cd_off < 24 or d[cd_off - 16: cd_off] != b"APK Sig Block 42":
        return []
    size_footer = struct.unpack_from("<Q", d, cd_off - 24)[0]
    start = cd_off - size_footer - 8
    p = start + 8
    end = cd_off - 24
    pairs = {}
    while p + 12 <= end:
        ln = struct.unpack_from("<Q", d, p)[0]
        pid = struct.unpack_from("<I", d, p + 8)[0]
        pairs[pid] = d[p + 12: p + 8 + ln]
        p += 8 + ln
    v2 = pairs.get(0x7109871A)
    if v2 is None:
        return []

    def lp(buf, i):
        n = struct.unpack_from("<I", buf, i)[0]
        return buf[i + 4: i + 4 + n], i + 4 + n

    out = []
    signers, _ = lp(v2, 0)
    i = 0
    while i + 4 <= len(signers):
        signer, i = lp(signers, i)
        signed_data, _ = lp(signer, 0)
        _digests, j = lp(signed_data, 0)
        certs, _ = lp(signed_data, j)
        c, _k = lp(certs, 0)
        out.append((hashlib.sha256(c).hexdigest(), len(c)))
    return out


def job_log(job_id, label):
    st, body = _follow(
        "https://api.github.com/repos/%s/actions/jobs/%d/logs" % (REPO, job_id))
    txt = body.decode("utf-8", "replace")
    print("LOG %s job=%d status=%s bytes=%d" % (label, job_id, st, len(txt)))
    hits = 0
    for line in txt.splitlines():
        low = line.lower()
        if any(k in low for k in KEYS):
            print("  LOG|", line.strip()[:280])
            hits += 1
            if hits >= 40:
                break
    if hits == 0:
        print("  LOG| (no keystore/signer lines)", txt[:160].replace("\n", " "))
    return hits


def jobs_of(run_id):
    st, _, body = api_get("/repos/%s/actions/runs/%d/jobs" % (REPO, run_id))
    if st != 200:
        print("JOBS_HTTP", run_id, st)
        return []
    js = json.loads(body).get("jobs", [])
    for j in js:
        print("JOB", j["id"], j["conclusion"], j["name"])
    return js


def main():
    print("PINNED_CERT_SHA256", PINNED)
    print("TOKEN_PRESENT", bool(TOK))
    for rid in (RUN_FAIL, RUN_OK):
        print("=RUN=", rid)
        arts = run_artifacts(rid)
        art = None
        for a in arts:
            if "candidate" in a["name"]:
                art = a
        if art is None and arts:
            art = arts[0]
        if art is not None:
            name, apk = fetch_apk(art)
            if apk:
                print("APK_NAME", name, "bytes=%d" % len(apk))
                print("APK_SHA256", hashlib.sha256(apk).hexdigest())
                certs = signer_certs(apk)
                if not certs:
                    print("SIGNER_CERTS", "NONE_V2")
                for digest, size in certs:
                    print("SIGNER_CERT_SHA256", digest, "der_bytes=%d" % size,
                          "MATCH_PINNED=%s" % (digest == PINNED))
        js = jobs_of(rid)
        for j in js:
            nm = j["name"].lower()
            if "assemble" in nm or "verify" in nm:
                job_log(j["id"], "%d:%s" % (rid, j["name"][:28]))
    print("=EXTRA= build job run %d" % RUN_FAIL)
    job_log(BUILD_JOB_FAILRUN, "%d:build" % RUN_FAIL)


if __name__ == "__main__":
    main()
