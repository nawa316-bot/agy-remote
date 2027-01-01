# TRACEABILITY MATRIX — Release Publish v1.0.0 (`proj-0c5e8d5b`)

**Sumber scope:** `docs/PRD_RELEASE_PUBLISH_TAG_V1.md` + brief QA_VERIFICATION rilis v1.0.0.
**Catatan ID:** `grep_search('AC-|EC-|SCOPE_IDS')` pada PRD rilis = `NO_MATCHES` → PRD rilis tidak mendefinisikan ID `AC-*`/`EC-*`/`SCOPE_IDS`. Matriks ini memetakan seluruh fakta PRD (F-01..F-04) dan kriteria verifikasi wajib brief ke bukti konkret. File kanonis `docs/qa/TRACEABILITY_MATRIX.md` tidak ditimpa demi menjaga traceability fitur sebelumnya.
**SHA target:** `a9e469683e43f394edc63558834e05ee320689bf` (`origin/main`).

| ID Scope | Definisi / Kriteria | Test / Metode Verifikasi | Bukti Konkret (verbatim) | Status |
|---|---|---|---|---|
| F-01 | `main` = `a9e469683e43f394edc63558834e05ee320689bf` (target tag) | `git ls-remote origin refs/heads/main` via `run_command` | `LS_REMOTE_MAIN: a9e469683e43f394edc63558834e05ee320689bf\trefs/heads/main` (exit=0) | **VERIFIED_PASS** |
| F-02 | Run `53184497682` / job `164696585274` adalah `build.yml` (Android CI Build), bukan bukti release | Pemisahan tuple workflow pada verifikasi CI | Brief + PRD F-02; run `release.yml` dicek terpisah via endpoint `actions/workflows/release.yml/runs` | **VERIFIED_PASS (sebagai aturan bukti; bukan bukti rilis)** |
| F-03 | `release.yml` fail-closed membutuhkan `vars.AGY_RELEASE_CERT_SHA256` (64 hex) | Inspeksi kontrak workflow + status provisioning devops | `docs/PRD_RELEASE_PUBLISH_TAG_V1.md` F-03 (release.yml L178-L190); `docs/devops/DEPLOYMENT_LOG_RELEASE_V1_0_0.md` L4 `BLOCKED_SIGNING_NOT_PROVISIONED` | **BLOCKER_CONFIRMED (prasyarat belum terpenuhi)** |
| F-04 | `release.yml` membutuhkan secrets `AGY_KEYSTORE_BASE64`, `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD` | Inspeksi kontrak workflow + status provisioning devops | `docs/PRD_RELEASE_PUBLISH_TAG_V1.md` F-04 (release.yml L192-L197); `DEPLOYMENT_LOG_RELEASE_V1_0_0.md` L4 `BLOCKED_SIGNING_NOT_PROVISIONED` | **BLOCKER_CONFIRMED (prasyarat belum terpenuhi)** |
| REL-01 | Tag `v1.0.0` ada di remote dan menunjuk commit tervalidasi | `git ls-remote` tag + GitHub REST `git/refs/tags/v1.0.0` | `LS_REMOTE_TAG: ` (kosong); `TAG_REF: 404 {"message":"Not Found",...}` | **NOT_VERIFIED (ABSENT — 404)** |
| REL-02 | Workflow `Android Release` (`release.yml`) terpicu (push tag / workflow_dispatch) dan sukses | GitHub REST `actions/workflows/release.yml/runs` | `RELEASE_RUNS_COUNT: 0`; `RUNS: 200 []` | **NOT_VERIFIED (0 run)** |
| REL-03 | Tuple bukti `(workflow='Android Release', trigger, run id, job verdict)` lengkap | Pencocokan nama workflow, event trigger, run id, dan konklusi tiap job | `workflow='Android Release'` (release.yml L1); `trigger`=belum terjadi; `run id`=NONE; `job verdict`=NONE | **NOT_VERIFIED (tuple belum ada)** |
| REL-04 | GitHub Release untuk tag `v1.0.0` terbit | GitHub REST `releases/tags/v1.0.0` | `RELEASE: 404 {"message":"Not Found",...}` | **NOT_VERIFIED (ABSENT — 404)** |
| REL-05 | Aset `agy-remote-v1.0.0.apk` tersedia | Inspeksi daftar aset release | Release 404 → aset tidak ada | **NOT_VERIFIED (ABSENT)** |
| REL-06 | Aset file `.sha256` tersedia | Inspeksi daftar aset release | Release 404 → aset tidak ada | **NOT_VERIFIED (ABSENT)** |
| REL-07 | Aset `release-notes.md` tersedia | Inspeksi daftar aset release | Release 404 → aset tidak ada | **NOT_VERIFIED (ABSENT)** |
| REL-08 | `APK_SHA256` verbatim cocok dengan isi file `.sha256` | Unduh APK + `.sha256`, hitung SHA-256 lokal, bandingkan string | Tidak dapat dijalankan: APK & `.sha256` belum ada (release 404) | **NOT_VERIFIED (UNAVAILABLE)** |
| REL-09 | Metadata APK `applicationId=com.agy.remote`, `versionName=1.0.0`, `versionCode=1` | Verifikasi job `verify-metadata` + inspeksi manifest APK rilis | Kontrak statis `.github/release-versions.json` sesuai rencana (`com.agy.remote`, baseline 1), tetapi APK & job `verify-metadata` belum ada (0 run) | **NOT_VERIFIED pada biner (static contract only)** |

**Ringkasan gate:** 0 item rilis pasca-publish yang berstatus PASS tanpa bukti; seluruh item REL-01..REL-09 berstatus NOT_VERIFIED/ABSENT dengan bukti API 404 / 0 run. `approved=false` untuk verifikasi rilis, dengan kelas `RELEASE_NOT_PUBLISHED / PREREQUISITE_SIGNING_NOT_PROVISIONED` (bukan `CODE_FAILURE`).
