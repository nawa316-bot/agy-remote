# QA Report — CI Node 24 Action Upgrade (proj-bb10f596)

**Proyek:** agy-remote (`proj-bb10f596`)  
**Branch:** feat/agy-remote-1add1ead (PR #1)  
**Tanggal:** (auto)  
**Role:** qa-tester  
**Status:** **REJECT** (approved=false)

## 1. Ringkasan Eksekusi

- Perintah: `python3 -m unittest discover -s tests -v`
- Hasil: **FAIL** (exit=1)
- Penyebab: `test_no_duplicate_steps_in_any_job` (tests/test_devops_contracts.py) mendeteksi duplikasi step pada job `assemble-release`:
  ```
  ['assemble-release: duplicate uses actions/upload-artifact@v4']
  ```
- Validasi sintaks YAML: tidak dieksekusi ulang pada iterasi QA terakhir; perlu dijalankan setelah perbaikan duplicate step.

## 2. Hasil per Acceptance Criteria

### AC-01 (Build Workflow Action Parity)
- **PASS** (berdasarkan grep terakhir: build.yml sudah memakai `actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, `gradle/actions/wrapper-validation@v6`, `gradle/actions/setup-gradle@v6`).

### AC-02 (Release Workflow Action Parity)
- **SEBAGIAN**: versi action target sudah tidak ada legacy, tetapi ditemukan duplikasi step `actions/upload-artifact@v4` di job `assemble-release`; action yang menjadi target OK, namun EC-02 anti-duplikasi gagal.

### AC-03 (Zero Structural & Security Regression)
- **BELUM VERIFIKASI LENGKAP**: structural tests relevan (trigger, DAG, permissions) tidak tereksekusi karena suite gagal lebih awal; perlu rerun setelah fix.

### AC-04 (Static Contract Tests & Negative Tests)
- **FAIL**: negative test anti-duplikasi (`test_duplicate_step_detection_negative`) lulus, tetapi test positif anti-duplikasi gagal pada release.yml.

### AC-05 (Local Verification Exit 0)
- **FAIL**: full suite exit=1.

### AC-06 (Deployment Log & Local Commit)
- **BELUM DIVERIFIKASI**: commit lokal tidak dapat dilaporkan sah sampai suite exit 0.

## 3. Bug Report

| ID | Severity | Location | Description | Evidence |
|---|---|---|---|---|
| BUG-01 | Major | `.github/workflows/release.yml` job `assemble-release` | Duplicate step `uses: actions/upload-artifact@v4` (sekitar baris 199 & 206). Melanggar EC-02. | `test_no_duplicate_steps_in_any_job` FAIL: `['assemble-release: duplicate uses actions/upload-artifact@v4']`; grep step 8 menunjukkan L199 & L206 keduanya `uses: actions/upload-artifact@v4`. |

## 4. Rekomendasi

1. Perbaiki duplikasi di `assemble-release`: pertahankan satu `actions/upload-artifact@v4` untuk APK release, dan gunakan nama artifact serta `path` yang sesuai; hapus step duplikat atau gabungkan.
2. Jalankan ulang:
   - `python3 -m unittest discover -s tests -v` (wajib exit=0)
   - Validasi YAML kedua workflow via parser (`load_workflow`/PyYAML).
3. Setelah hijau, lakukan commit lokal pada branch `feat/agy-remote-1add1ead` dan catat commit hash di `docs/devops/DEPLOYMENT_LOG.md` dengan status `MANUAL_HANDOFF_REQUIRED`.
4. QA akan melakukan verifikasi ulang penuh AC-01..AC-06 dan EC-01..EC-05.

## 5. Sign-off

**Release sign-off DITOLAK** karena masih ada bug Major (EC-02) dan exit=1 pada full unittest suite.
