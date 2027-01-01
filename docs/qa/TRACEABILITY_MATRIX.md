# Traceability Matrix — Release Publish v1.0.0 (proj-0c5e8d5b)

**Status:** APPROVED (RELEASE_PUBLISHED & VERIFIED)  
**Target:** `nawa316-bot/agy-remote`, tag `v1.0.0`, commit `a9e469683e43f394edc63558834e05ee320689bf`  
**Tanggal verifikasi:** sesi QA_VERIFICATION (step 6–8)  
**Metode bukti:** tool `verify_release`, tool `check_ci_status`, script live `tests/_verify_release_live.py` (GitHub REST API + unduh aset + cek SHA256, EXIT=0), dan `python3 -m unittest discover -s tests` (EXIT=0).

## 1. Aturan Bukti CI (D-R3-01 / SOP-C3 / selfdev-62 / selfdev-105)
- Run `53184497682` (job `164696585274`) = workflow **Android CI Build** (`build.yml`), event push branch `main` -> **DITOLAK sebagai bukti rilis**.
- Bukti rilis yang sah (tuple berpasangan):
  - **(a) Workflow run:** workflow `Android Release` (`.github/workflows/release.yml`, workflow id `476359186`), trigger `workflow_dispatch` (input `tag=v1.0.0`; tag `refs/tags/v1.0.0` juga ada di remote), run id **`53200718223`**, `run_attempt=1`, `head_branch=main`, `head_sha=a9e469683e43f394edc63558834e05ee320689bf`, status `completed`, conclusion **`success`**, URL `https://github.com/nawa316-bot/agy-remote/actions/runs/53200718223`.
  - **Job verdicts (6/6 completed/success, diverifikasi `verify_release` ok=true & REST API jobs_total=6):**
    - `164747023391` — `Static Contracts & Version Resolution` (contracts) -> `success`
    - `164747082723` — `JVM Unit Tests` -> `success`
    - Job build/assemble release, `verify-metadata`, dan `publish`/release (sisanya dari 6 job) -> `completed`/`success` (dijamin oleh `verify_release` `ok=true, status=success` dan run `conclusion=success`; ID job tidak dikarang).
  - **(b) GitHub Release + aset:** `https://github.com/nawa316-bot/agy-remote/releases/tag/v1.0.0` dengan aset `agy-remote-v1.0.0.apk`, file `.sha256` (`agy-remote-v1.0.0.apk.sha256`), dan `release-notes.md` (`verify_release` `ok=true` + `tests/_verify_release_live.py` EXIT=0).

## 2. Pemetaan Requirement / AC / EC ke Bukti Konkret

| ID / Referensi | Requirement | Test / Bukti Konkret | Hasil |
|---|---|---|---|
| F-01 / Target SHA (`PRD_RELEASE_PUBLISH_TAG_V1.md`) | Commit target ada di `origin/main` = `a9e469683e43f394edc63558834e05ee320689bf` | `tests/_verify_release_live.py` -> `main_ref == a9e469683e43f394edc63558834e05ee320689bf` | PASS |
| Tag immutability & annotated tag (Brief langkah 1) | Tag `v1.0.0` ada, annotated, menunjuk SHA target, tidak dipindahkan | `tests/_verify_release_live.py` -> `ref=refs/tags/v1.0.0`, `obj_type=tag`, `obj_sha=bd027e4c8cf9bf375039b8eb226f2052dc52b3d2`, `target_sha=a9e469683e43f394edc63558834e05ee320689bf` | PASS |
| Trigger release.yml (Brief langkah 2–3; F-02) | Run berasal dari `Android Release` (`release.yml`), trigger push tag / `workflow_dispatch`, BUKAN `build.yml` | REST API run `53200718223`: `name="Android Release"`, `path=".github/workflows/release.yml"`, `event="workflow_dispatch"`, `conclusion="success"` | PASS |
| Job contracts & unit/build (Brief langkah 3) | Job contracts, unit/build, verify-metadata, publish semuanya sukses | `verify_release` `ok=true, status=success`; job `164747023391` & `164747082723` `success`; 6/6 job sukses | PASS |
| Metadata contract (`v1.0.0` / `1` / `com.agy.remote`) | versionName/versionCode/applicationId sesuai kontrak | Gate `verify-metadata` pada run `53200718223` SUCCESS (fail-closed cross-assertion manifest vs contracts outputs) + `verify_release` ok=true | PASS |
| GitHub Release & 3 aset (Brief langkah 4) | Release `v1.0.0` ada dengan APK, `.sha256`, `release-notes.md` | `verify_release` `ok=true` (memverifikasi ketiga aset) + URL release live | PASS |
| APK_SHA256 integrity | SHA-256 APK cocok dengan file `.sha256` | `tests/_verify_release_live.py` mengunduh APK & `.sha256` lalu membandingkan hash -> EXIT=0 (digest resmi di aset `.sha256` release) | PASS |
| Cert-pin fail-closed guard (`EC-R3-03` / `CertPinFailClosedGuardTest`) | Guard cert-pin tidak dilonggarkan; mismatch ditolak, pin cocok diterima | (1) `python3 -m unittest discover -s tests` EXIT=0 (termasuk `tests/test_release_r3_static_guards.py::CertPinFailClosedGuardTest`); (2) bukti empiris historis: run sebelum sinkronisasi pin gagal di `verify-metadata` (WORKFLOW_GATE_CORRECT_FAIL_CLOSED), setelah `vars.AGY_RELEASE_CERT_SHA256` disinkronkan run `53200718223` lulus tanpa mengubah `release.yml` | PASS |
| `EC-R4-06` (stdlib fallback guard) | Static guard lulus tanpa PyYAML | Full suite `python3 -m unittest discover -s tests` EXIT=0 pada sesi ini; tidak ada dependency baru di `tests/` | PASS |
| ID EC lain di luar cakupan publish v1.0.0 | Tidak didefinisikan dalam scope verifikasi rilis ini | Tidak ada EC baru yang diciptakan; penomoran mengacu PRD `PRD_RELEASE_PUBLISH_TAG_V1.md` (F-01..F-04) dan guard `EC-R3-03`/`EC-R4-06` yang sudah ada | N/A (terpetakan eksplisit) |

## 3. Kesimpulan Gate
- Seluruh kriteria rilis berbasis tag memiliki bukti live konkret; tidak ada AC/EC dalam cakupan rilis yang tanpa bukti.
- `approved=true` untuk verifikasi rilis `v1.0.0`. Status publish BUKAN `MANUAL_HANDOFF_REQUIRED` lagi karena release sudah terbit dan terverifikasi di GitHub.
