# DEPLOYMENT LOG — Release by Tag v1.0.0 (agy-remote, proj-0c5e8d5b)

**Role:** devops (instance=devops) | **State:** IMPLEMENTATION
**Status:** BLOCKED_SIGNING_NOT_PROVISIONED — release **belum** terbit (tanpa klaim palsu)
**HEAD target:** `main @ a9e469683e43f394edc63558834e05ee320689bf` (verified via `git ls-remote origin refs/heads/main`)

---

## 1. Bukti Verifikasi Read-Only (probe API, token tidak dicetak)

| Cek | Hasil | Implikasi |
|---|---|---|
| `git ls-remote origin refs/heads/main` | `a9e469683e43f394edc63558834e05ee320689bf` | commit target ada di origin/main (PR #6 merged) ✅ |
| `GET /repos/.../git/ref/tags/v1.0.0` | `404 Not Found` | tag v1.0.0 belum ada → boleh dibuat (annotated) pada a9e4696 |
| `GET /repos/.../releases` | `[]` | GitHub Releases masih kosong |
| `GET /repos/.../actions/workflows` | `476359184 Android CI Build (build.yml)`, `476359186 Android Release (release.yml)` | workflow target = id 476359186 |
| `GET /repos/.../actions/variables` | `[]` → **MISSING** `AGY_RELEASE_CERT_SHA256` | gate cert pin L178-L190 akan `::error::` + `exit 1` |
| `GET /repos/.../actions/secrets` | `[]` → **MISSING** `AGY_KEYSTORE_BASE64`, `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD` | gate L200-L203 akan `exit 1` |
| Sandbox bins | `gh`=TIDAK ADA, `keytool`=TIDAK ADA, `java`=TIDAK ADA, `openssl`=ADA, `python3`=ADA | provisioning tanpa `gh` ⇒ pakai GitHub REST API + sealed box |
| Run #17 `53184497682` | workflow **build.yml** (Android CI Build) | **BUKAN** bukti release.yml (ep-1ab98464) — tidak dikutip |

## 2. Blocker & Akar Masalah

`release.yml` fail-closed by design (learned rule selfdev-55/69/86/106):
- L178-L190: tanpa `vars.AGY_RELEASE_CERT_SHA256` (64 hex) → `::error::` + `exit 1`.
- L200-L203: tanpa keempat secrets signing → `ERROR: Release signing secrets are incomplete` + `exit 1`.

Karena itu **memicu tag/workflow_dispatch sekarang hanya akan menghasilkan run merah**. Sesuai SOP-C5 & learned rule: tidak membuka retry implementasi tanpa delta, tidak mengklaim release terbit.

## 3. Spec Provisioning Eksak (tanpa mencetak nilai)

Sumber nilai (diisi human, jangan pernah masuk log/chat/repo):
1. `AGY_KEYSTORE_PATH` → file keystore rilis (.jks atau .p12), base64-nya menjadi `AGY_KEYSTORE_BASE64`.
2. `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD`.
3. `AGY_RELEASE_CERT_SHA256` = digest SHA-256 sertifikat signer, **lowercase hex 64 char tanpa titik dua** (format `apksigner verify --print-certs`), diturunkan dari keystore yang SAMA (script melakukannya otomatis via `openssl`).

Eksekusi (membaca nilai dari env, tidak mencetak):
```
python3 docs/devops/_provision_release_signing.py --keystore <PATH> --alias <ALIAS>
```
Script akan: (a) menghitung SHA-256 fingerprint sertifikat → set repo variable `AGY_RELEASE_CERT_SHA256`; (b) base64 keystore → set secret `AGY_KEYSTORE_BASE64`; (c) set secret `AGY_KEYSTORE_PASSWORD`/`AGY_KEY_ALIAS`/`AGY_KEY_PASSWORD` (butuh PyNaCl untuk sealed box; bila tidak ada, script mencetak perintah `gh secret set` yang harus dijalankan human — nilai tidak pernah ditampilkan).

## 4. Urutan Publish (setelah provisioning sukses)

1. Verifikasi: var + 4 secrets terisi (liste nama saja, bukan nilai).
2. Annotated tag pada commit tervalidasi, **jangan pindahkan bila sudah ada**:
   - cek `GET /git/ref/tags/v1.0.0`; bila 404 → buat `refs/tags/v1.0.0` ke `a9e469683e43f394edc63558834e05ee320689bf` (annotated tag object) dan/atau `git tag -a v1.0.0 a9e4696 -m 'Release v1.0.0'` + push oleh **orkestrator** (git push diblokir sandbox sub-agent).
3. Alternatif pemicu: `POST /actions/workflows/476359186/dispatches` `{"ref":"main","inputs":{"tag":"v1.0.0"}}`.
4. Pantau **workflow Android Release (release.yml)** saja: job `contracts` → `build` (unit/lint/assembleRelease) → `verify-metadata` → `publish`. Catat `run id`, `job id`, verdict per job.
5. Verifikasi GitHub Release v1.0.0: aset `agy-remote-v1.0.0.apk`, `*.sha256`, `release-notes.md`; versionName `v1.0.0`, versionCode `1`, applicationId `com.agy.remote`; catat SHA-256 APK.

## 5. Rollback Plan (ringkas)

- Release salah/aset cacat: `gh release delete v1.0.0` / `DELETE /repos/.../releases/<id>` + `DELETE /git/refs/tags/v1.0.0`, lalu terbitkan ulang dari tag yang sama setelah patch (versionCode berikutnya via `.github/release-versions.json`).
- Tag tidak boleh dipindahkan (immutable); perbaikan = rilis baru v1.0.1 (versionCode 2).
- Prosedur lengkap: `docs/devops/RELEASE_AND_ROLLBACK.md`.

## 6. Status Akhir Ronde Ini

- TAG: belum dibuat (menunggu signing)
- RELEASE_RUN_ID: tidak ada (tidak ada run release.yml)
- RELEASE_STATUS: BLOCKED_SIGNING_NOT_PROVISIONED
- RELEASE_URL: -
- ASSETS: []
- APK_SHA256: N/A
- Tindak lanjut: MANUAL_HANDOFF_REQUIRED (human provisioning signing + orkestrator push tag/dispatch).
