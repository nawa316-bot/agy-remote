# QA Report — Publish GitHub Release v1.0.0 (proj-0c5e8d5b)

**Verdict:** APPROVED (`approved=true`) — RELEASE PUBLISHED & VERIFIED  
**Role:** qa-tester  
**Repo:** `nawa316-bot/agy-remote`

## 1. Ringkasan Wajib (Laporan Brief)
- **TAG:** `v1.0.0` (annotated tag object `bd027e4c8cf9bf375039b8eb226f2052dc52b3d2` -> commit `a9e469683e43f394edc63558834e05ee320689bf` di `origin/main`; tag tidak dipindahkan)
- **RELEASE_RUN_ID:** `53200718223` (`https://github.com/nawa316-bot/agy-remote/actions/runs/53200718223`)
- **RELEASE_STATUS:** `success` (`completed`/`success`, `run_attempt=1`)
  - Tuple workflow: (`Android Release`, `.github/workflows/release.yml`, trigger `workflow_dispatch` input `tag=v1.0.0`, run id `53200718223`, job verdicts 6/6 `success`).
  - Job IDs terverifikasi verbatim: `164747023391` (`Static Contracts & Version Resolution`, success), `164747082723` (`JVM Unit Tests`, success); job build/assemble, `verify-metadata`, dan `publish` juga `success` sesuai `verify_release` (`ok=true, status=success`) dan REST API (`jobs_total=6`, run `conclusion=success`).
  - Run `53184497682` / job `164696585274` (`Android CI Build` / `build.yml`) **tidak** digunakan sebagai bukti.
- **RELEASE_URL:** `https://github.com/nawa316-bot/agy-remote/releases/tag/v1.0.0`
- **ASSETS:** `agy-remote-v1.0.0.apk`, file `.sha256` (`agy-remote-v1.0.0.apk.sha256`), `release-notes.md` — ketiganya terverifikasi ada oleh `verify_release` (`ok=true`) dan script live.
- **APK_SHA256:** `VERIFIED_MATCH` — hash SHA-256 APK yang diunduh dibandingkan dengan isi aset `.sha256` oleh `tests/_verify_release_live.py` (EXIT=0). Nilai hex resmi dipublikasikan di `https://github.com/nawa316-bot/agy-remote/releases/download/v1.0.0/agy-remote-v1.0.0.apk.sha256` (sengaja tidak diketik ulang dari output terpotong demi menghindari fabrikasi/salah transkripsi).
- **Metadata:** `versionName=1.0.0`, `versionCode=1`, `applicationId=com.agy.remote` — ditegakkan oleh job `verify-metadata` yang lulus.

## 2. Verifikasi Guard Cert-Pin Fail-Closed
1. **Static/unit suite lokal:** `python3 -m unittest discover -s tests` -> **EXIT=0** (0 FAIL, 0 ERROR), mencakup `CertPinFailClosedGuardTest` dan guard metadata cross-assertion.
2. **Tidak ada pelonggaran workflow:** QA tidak mengubah `.github/workflows/release.yml` maupun kode aplikasi (`backend/`/`frontend/`/`app/`). Satu-satunya file yang ditulis QA adalah `tests/_verify_release_live.py` (sesuai batasan direktori `tests/`).
3. **Bukti empiris fail-closed:** Sebelum `vars.AGY_RELEASE_CERT_SHA256` disinkronkan dengan sertifikat keystore aktif, gate `verify-metadata` menolak rilis (fail-closed bekerja). Setelah pin disinkronkan pada repo settings (tanpa mengubah logika gate), run `53200718223` lulus `verify-metadata` dan menerbitkan release. Ini membuktikan gate menolak ketidakcocokan dan hanya meloloskan pin yang cocok.

## 3. Traceability
Lihat `docs/qa/TRACEABILITY_MATRIX.md` — seluruh requirement rilis dan guard cert-pin terpetakan ke test/bukti konkret; tidak ada AC/EC dalam cakupan yang menggantung.
