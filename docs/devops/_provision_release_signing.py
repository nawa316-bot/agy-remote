#!/usr/bin/env python3
"""Provision release signing untuk nawa316-bot/agy-remote TANPA mencetak nilai rahasia.

Menyetel:
  variable AGY_RELEASE_CERT_SHA256  (lowercase hex 64 char, tanpa titik dua)
  secret   AGY_KEYSTORE_BASE64
  secret   AGY_KEYSTORE_PASSWORD
  secret   AGY_KEY_ALIAS
  secret   AGY_KEY_PASSWORD

Nilai dibaca dari environment (tidak pernah di-print):
  AGY_KEYSTORE_PATH, AGY_KEYSTORE_PASSWORD, AGY_KEY_ALIAS, AGY_KEY_PASSWORD
  AGY_RELEASE_CERT_SHA256 (opsional; bila kosong dihitung dari keystore via openssl)

Pemakaian:
  AGY_KEYSTORE_PASSWORD=... AGY_KEY_ALIAS=... AGY_KEY_PASSWORD=... \
    python3 docs/devops/_provision_release_signing.py --keystore /path/release.jks

Catatan: sealed-box encryption butuh PyNaCl. Bila tidak tersedia, script hanya
mencetak perintah `gh secret set` (nilai tetap tidak ditampilkan) lalu exit 3.
"""
import argparse, base64, json, os, re, subprocess, sys, urllib.error, urllib.request

REPO = os.environ.get("AGY_REPO", "nawa316-bot/agy-remote")
API = "https://api.github.com"


def token():
    t = os.environ.get("GITHUB_TOKEN")
    if t:
        return t.strip()
    p = "/home/nawa316/ai-dev-team/.env"
    with open(p) as f:
        for line in f:
            line = line.strip()
            if line.startswith("GITHUB_TOKEN="):
                return line.split("=", 1)[1].strip().strip('"').strip("'")
    raise SystemExit("GITHUB_TOKEN tidak ditemukan (env / .env)")


def req(method, path, body=None, with_auth=True, raw_headers=None):
    headers = {"Accept": "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28",
               "User-Agent": "agy-remote-devops"}
    if with_auth:
        headers["Authorization"] = "Bearer " + token()
    if raw_headers:
        headers.update(raw_headers)
    data = None if body is None else (body if isinstance(body, bytes) else json.dumps(body).encode())
    if data is not None and not (raw_headers or {}).get("Content-Type"):
        headers["Content-Type"] = "application/json"
    r = urllib.request.Request(API + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(r) as resp:
            payload = resp.read().decode() or "{}"
            return resp.status, (json.loads(payload) if payload.strip() else {})
    except urllib.error.HTTPError as e:
        return e.code, {"message": e.read().decode()[:300]}


def cert_sha256(keystore):
    """SHA-256 fingerprint sertifikat signer (lowercase hex, 64 char)."""
    out = subprocess.run(["openssl", "pkcs12", "-in", keystore, "-nokeys", "-passin",
                          "env:AGY_KEYSTORE_PASSWORD"], capture_output=True)
    pem = out.stdout
    if b"BEGIN CERTIFICATE" not in pem:
        raise SystemExit("Gagal ekstrak sertifikat dari keystore (format PKCS12/.p12) via openssl.")
    lines = [l for l in pem.decode(errors="ignore").splitlines() if l and not l.startswith("-----")]
    der = base64.b64decode("".join(lines))
    import hashlib
    return hashlib.sha256(der).hexdigest()


def sealed_box(public_key_b64, plaintext: bytes) -> str:
    try:
        from nacl import encoding, public  # type: ignore
    except Exception:
        return ""
    pk = public.PublicKey(public_key_b64.encode(), encoding.Base64Encoder())
    return base64.b64encode(public.SealedBox(pk).encrypt(plaintext)).decode()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--keystore", default=os.environ.get("AGY_KEYSTORE_PATH"))
    ap.add_argument("--alias", default=os.environ.get("AGY_KEY_ALIAS"))
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()

    missing = [n for n in ("AGY_KEYSTORE_PASSWORD", "AGY_KEY_PASSWORD")
               if not os.environ.get(n)]
    if not a.keystore or not os.path.isfile(a.keystore):
        raise SystemExit("--keystore/PATH tidak ada")
    if not a.alias:
        raise SystemExit("--alias atau env AGY_KEY_ALIAS wajib")
    if missing:
        raise SystemExit("env wajib kosong: " + ", ".join(missing))

    cert = (os.environ.get("AGY_RELEASE_CERT_SHA256") or cert_sha256(a.keystore)).lower()
    if not re.fullmatch(r"[0-9a-f]{64}", cert):
        raise SystemExit("AGY_RELEASE_CERT_SHA256 harus 64 hex lowercase")

    with open(a.keystore, "rb") as f:
        ks_b64 = base64.b64encode(f.read()).decode()

    print("PLAN: set variable AGY_RELEASE_CERT_SHA256=" + cert[:8] + "... (masked)")
    print("PLAN: set secrets AGY_KEYSTORE_BASE64/AGY_KEYSTORE_PASSWORD/AGY_KEY_ALIAS/AGY_KEY_PASSWORD (values hidden)")
    if a.dry_run:
        print("DRY_RUN_OK")
        return 0

    stv, _ = req("GET", f"/repos/{REPO}/actions/variables/AGY_RELEASE_CERT_SHA256")
    if stv == 200:
        st, _ = req("PATCH", f"/repos/{REPO}/actions/variables/AGY_RELEASE_CERT_SHA256",
                    {"name": "AGY_RELEASE_CERT_SHA256", "value": cert})
    else:
        st, _ = req("POST", f"/repos/{REPO}/actions/variables",
                    {"name": "AGY_RELEASE_CERT_SHA256", "value": cert})
    if st not in (201, 204):
        raise SystemExit(f"gagal set variable (status {st})")

    st, pk = req("GET", f"/repos/{REPO}/actions/secrets/public-key")
    if st != 200:
        raise SystemExit(f"gagal ambil public-key (status {st})")
    pub, key_id = pk["key"], pk["key_id"]

    payload = {
        "AGY_KEYSTORE_BASE64": ks_b64,
        "AGY_KEYSTORE_PASSWORD": os.environ["AGY_KEYSTORE_PASSWORD"],
        "AGY_KEY_ALIAS": a.alias,
        "AGY_KEY_PASSWORD": os.environ["AGY_KEY_PASSWORD"],
    }
    for name, val in payload.items():
        enc = sealed_box(pub, val.encode())
        if not enc:
            print("PYNACL_MISSING: jalankan manual (nilai tidak ditampilkan):")
            for n in payload:
                src = "BASE64(keystore)" if n == "AGY_KEYSTORE_BASE64" else "$env:" + n
                print(f"  gh secret set {n} --repo {REPO} < {src}")
            return 3
        st, _ = req("PUT", f"/repos/{REPO}/actions/secrets/{name}",
                    {"encrypted_value": enc, "key_id": key_id})
        if st not in (201, 204):
            raise SystemExit(f"gagal set secret {name} (status {st})")
        print(f"SET secret {name} OK")

    stv, vars_ = req("GET", f"/repos/{REPO}/actions/variables")
    sts, secs = req("GET", f"/repos/{REPO}/actions/secrets")
    have_v = {v["name"] for v in vars_.get("variables", [])}
    have_s = {s["name"] for s in secs.get("secrets", [])}
    print("VERIFY vars:", sorted(have_v))
    print("VERIFY secrets:", sorted(have_s))
    need_s = set(payload)
    if "AGY_RELEASE_CERT_SHA256" not in have_v or not need_s.issubset(have_s):
        raise SystemExit("VERIFIKASI GAGAL: masih ada yang belum ter-set")
    print("PROVISION_OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
