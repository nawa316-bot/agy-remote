# DEPLOYMENT LOG — Publish GitHub Release v1.0.0 (agy-remote, proj-0c5e8d5b)

**Status akhir sesi ini:** RELEASE_BLOCKED_PREREQUISITE (belum terbit)
**Role:** devops | **Commit target:** `a9e469683e43f394edc63558834e05ee320689bf` (origin/main)
**Tag:** `v1.0.0` (annotated, target a9e4696) — sudah di-push ke origin

---

## 1. Bukti Tuple CI (wajib, SOP-C3/SOP-C4)

| Field | Nilai |
|---|---|
| Workflow | **Android Release** (`.github/workflows/release.yml`) |
| Trigger | push tag `v1.0.0` |
| Run id | **53194642675** (Run #1) |
| Head SHA | `a9e469683e43f394edc63558834e05ee320689bf` |
| Verdict run | **completed / failure** |
| Job sukses | `Static Contracts & Version Resolution` (164727722597), `JVM Unit Tests` (164727822729), `Android Lint (NewApi Guard)`, `Assemble Release APK` |
| Job GAGAL | **`Verify APK Metadata & Signature (Fail-Closed)` — job id 164729654982** |

Run URL: https://github.com/nawa316-bot/agy-remote/actions/runs/53194642675
Job URL: https://github.com/nawa316-bot/agy-remote/actions/runs/53194642675/job/164729654982

> Catatan: run #17 `53184497682` = workflow **Android CI Build** (build.yml) — **BUKAN** bukti release.yml dan tidak dipakai di sini.

---

## 2. Annotation & Log Verbatim Job Gagal

- Step gagal: `Verify checksum, output-metadata.json, apkanalyzer, and apksigner` (step 8) -> **failure**
- Annotation verbatim:
  - `[failure] Signer certificate SHA-256 tidak cocok dengan EXPECTED_CERT_SHA256.`
  - `[failure] Process completed with exit code 1.`
- Step sebelum/sesudah: 1–7 success (setup, checkout, python, JDK 17, Android SDK 35, verification tools, download release candidate artifact), step 14–17 success/skipped (post actions).

---

## 3. Root Cause (dari annotation, tanpa asumsi)

Gate fail-closed membandingkan SHA-256 sertifikat penanda tangan APK release dengan Actions variable `vars.AGY_RELEASE_CERT_SHA256`. Annotation menyatakan keduanya **tidak cocok**, sehingga publish (`gh release create`) tidak dijalankan dan **tidak ada GitHub Release maupun aset** yang terbit.

Implikasi: variabel cert yang terprovisi tidak sinkron dengan keystore yang benar-benar dipakai saat signing (salah keystore/alias atau nilai var salah/terlalu lama).

---

## 4. Status Prasyarat (SOP-C15)

| Prasyarat | Status | Pemilik |
|---|---|---|
| `vars.AGY_RELEASE_CERT_SHA256` | ADA tetapi **TIDAK COCOK** dengan cert keystore | human |
| secrets `AGY_KEYSTORE_BASE64`, `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD` | ADA (signing berjalan -> APK terbangun & ditandatangani) | human |
| Tag `v1.0.0` @ a9e4696 | OK (sudah di-push) | devops |
| Trigger `workflow_dispatch tag=v1.0.0` tersedia untuk re-run | OK | devops |

**Keputusan:** `RELEASE_BLOCKED_PREREQUISITE` — dilarang mengklaim release terbit sebelum gate verifikasi hijau dan aset ada.

---

## 5. Langkah Perbaikan (setelah human_action)

1. Human memverifikasi SHA-256 sertifikat keystore signing dan mengoreksi `AGY_RELEASE_CERT_SHA256` (64 hex lowercase) — atau menjalankan ulang provisioning sesuai `team-brain/playbooks/release-signing-flow.md`. Nilai secret/keystore TIDAK ditulis ke chat/log.
2. devops memicu ulang: `workflow_dispatch` pada `release.yml` dengan input `tag=v1.0.0` (tag tidak dipindahkan).
3. Verifikasi tuple CI baru (workflow Android Release, trigger workflow_dispatch, run id baru) hingga seluruh job success.
4. Verifikasi aset release: `agy-remote-v1.0.0.apk`, file `.sha256`, `release-notes.md`; versionName/versionCode = v1.0.0 / 1; applicationId `com.agy.remote`; catat SHA APK.

---

## 6. Rollback

Lihat `docs/devops/RELEASE_AND_ROLLBACK.md`. Karena release belum terbit, tidak ada artefak publik yang perlu ditarik; tag v1.0.0 dipertahankan pada a9e4696 (tidak dipindahkan).
