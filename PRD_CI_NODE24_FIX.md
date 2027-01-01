# PRD — Perbaikan GitHub Actions Kompatibilitas Node 24 (`agy-remote`)

**ID Proyek:** `proj-bb10f596`  
**Repositori:** `/mnt/data/agy-remote`  
**Branch Target:** `feat/agy-remote-1add1ead` (PR #1)  
**Tipe Proyek:** CI/CD Maintenance & Static Contract Hardening (Murni DevOps/Workflow — Zero Perubahan Kode Android/UI)  
**Owner:** Project Manager (PM)  
**Referensi Arsitektur:** `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`, `PRD_CI_PUBLISH.md`

---

## 1. Latar Belakang & Akar Masalah

Pada eksekusi GitHub Actions workflow run **`53107372401`**, job **`JVM Unit Tests`** (`164453512300`), step **`Set Up Android SDK 35`** berakhir **FAILED**:
- Step tersebut masih menggunakan `android-actions/setup-android@v3` (berbasis Node 20 yang dipaksa berjalan di runtime Node 24).
- Muncul peringatan deprecasi GitHub Actions pada `actions/setup-java@v4` serta action lama lain berbasis Node 20 (`actions/checkout@v4`, `gradle/actions/setup-gradle@v4`, `gradle/actions/wrapper-validation@v4`).

Diperlukan pembaruan terarah pada `.github/workflows/build.yml` dan `.github/workflows/release.yml` ke versi major yang kompatibel Node 24 tanpa merusak DAG, permissions least-privilege, concurrency, maupun fail-closed release guards yang sudah terkunci oleh ADR-006.

---

## 2. Scope & Non-Goals

### 2.1 In-Scope
1. **Upgrade versi major GitHub Actions (Node 24 compatible)** di `.github/workflows/build.yml` dan `.github/workflows/release.yml`:
   - `actions/checkout@v4` -> `actions/checkout@v7`
   - `actions/setup-java@v4` -> `actions/setup-java@v6` (tetap `distribution: temurin`, `java-version: "17"`)
   - `android-actions/setup-android@v3` -> `android-actions/setup-android@v4`
   - `gradle/actions/setup-gradle@v4` -> `gradle/actions/setup-gradle@v6` (tetap `gradle-version: "8.9"`)
   - `gradle/actions/wrapper-validation@v4` -> `gradle/actions/wrapper-validation@v6`
2. **Preservasi struktur workflow**: pertahankan seluruh struktur job, `needs`/DAG (`build.yml` 4-job; `release.yml` 6-job), `permissions` least-privilege, `on` triggers (`D-CI-01`), `concurrency`, langkah `sdkmanager`, serta seluruh guard fail-closed signing/verifikasi/Gate #2.
3. **Pembaruan Static Contract Tests (`tests/test_devops_contracts.py`)**:
   - Memastikan tidak ada test yang mengunci versi action lama.
   - Menambahkan assertion positif & negatif berbasis parser bersama `tests/workflow_dag_utils.py` untuk mengunci versi Node 24 kelima action target, memverifikasi trigger, DAG, permissions least-privilege, serta mencegah duplikasi step dalam satu job.
4. **Verifikasi Lokal**:
   - `python3 -m unittest discover -s tests -v` -> wajib `exit=0`.
   - Validasi sintaks YAML untuk `.github/workflows/build.yml` dan `.github/workflows/release.yml` -> wajib valid (`exit=0`).
5. **Dokumentasi & Commit Lokal**:
   - Menambahkan bagian **CI Fix (Node 24 Action Upgrade — proj-bb10f596)** di `docs/devops/DEPLOYMENT_LOG.md` (ringkasan perubahan, hasil test, validasi YAML, commit hash, status `MANUAL_HANDOFF_REQUIRED` untuk push/PR).
   - Commit lokal pada branch `feat/agy-remote-1add1ead` (tanpa `git push` / `git push --force`).

### 2.2 Non-Goals
- Tidak mengubah kode produksi Android (`app/src/**`), konfigurasi Gradle (`app/build.gradle.kts`, `gradle/wrapper/*`), maupun `proguard-rules.pro`.
- Tidak mengubah logika signing, `resolve_release.py`, `release-versions.json`, `environment: release-signing`, `environment: production-release`, atau guard fail-closed di `release.yml`.
- Tidak mengubah `on` triggers (`D-CI-01`), nama job/status check `Android CI Build`, atau mengubah `permissions` job mana pun.
- Tidak menjalankan `git push`, `git push --force`, atau `gh pr` di sandbox (ditangani orkestrator setelah konfirmasi human).

---

## 3. User Stories

- **US-01 (CI Maintainer):** Sebagai maintainer repo, saya ingin seluruh action Android, Java, Checkout, dan Gradle pada `build.yml` dan `release.yml` menggunakan versi major kompatibel Node 24 agar job `JVM Unit Tests` (step `Set Up Android SDK 35`) dan seluruh pipeline CI/Release berjalan tanpa kegagalan runtime Node 24 atau peringatan deprecasi.
- **US-02 (Security / Release Owner):** Sebagai release owner, saya ingin pembaruan versi action tidak mengubah sedikit pun struktur DAG, trigger `main`-only, permissions least-privilege, maupun fail-closed signing & metadata verification di `release.yml`.
- **US-03 (QA / Automation Engineer):** Sebagai QA, saya ingin static contract test secara otomatis menolak versi action lama yang tidak kompatibel Node 24 dan mencegah duplikasi step agar regresi tertangkap sebelum push.

---

## 4. Acceptance Criteria (Terukur & Objektif)

- **AC-01 (Build Workflow Action Parity):** Seluruh kemunculan 5 action target di `.github/workflows/build.yml` telah diperbarui tepat menjadi:
  - `actions/checkout@v7` (4 job: `contracts`, `unit`, `lint`, `assemble-debug`)
  - `actions/setup-java@v6` dengan `distribution: temurin` dan `java-version: "17"` (3 job: `unit`, `lint`, `assemble-debug`)
  - `android-actions/setup-android@v4` (3 job: `unit`, `lint`, `assemble-debug`)
  - `gradle/actions/wrapper-validation@v6` (1 job: `unit`)
  - `gradle/actions/setup-gradle@v6` dengan `gradle-version: "8.9"` (3 job: `unit`, `lint`, `assemble-debug`)
- **AC-02 (Release Workflow Action Parity):** Seluruh kemunculan 5 action target di `.github/workflows/release.yml` telah diperbarui tepat menjadi:
  - `actions/checkout@v7` (5 job: `contracts`, `unit`, `lint`, `assemble-release`, `verify-metadata`)
  - `actions/setup-java@v6` dengan `distribution: temurin` dan `java-version: "17"` (4 job: `unit`, `lint`, `assemble-release`, `verify-metadata`)
  - `android-actions/setup-android@v4` (4 job: `unit`, `lint`, `assemble-release`, `verify-metadata`)
  - `gradle/actions/wrapper-validation@v6` (1 job: `unit`)
  - `gradle/actions/setup-gradle@v6` dengan `gradle-version: "8.9"` (3 job: `unit`, `lint`, `assemble-release`)
- **AC-03 (Zero Structural & Security Regression):**
  - `build.yml` mempertahankan 4-job DAG (`contracts -> unit -> lint -> assemble-debug`), trigger `D-CI-01` (`push.branches: [main]`, `pull_request.branches: [main]`, `types: [opened, synchronize, reopened]`), `concurrency.cancel-in-progress: true`, `permissions: {contents: read}`, dan perintah `sdkmanager "platforms;android-35" "build-tools;35.0.0"`.
  - `release.yml` mempertahankan 6-job DAG (`contracts -> unit -> lint -> assemble-release -> verify-metadata -> publish`), tag trigger `v[0-9]+.[0-9]+.[0-9]+`, `concurrency.cancel-in-progress: false`, `permissions: {contents: read}` pada 5 job awal dan `contents: write` hanya pada `publish`, `environment: release-signing` & `environment: production-release`, serta seluruh guard fail-closed (`set -euo pipefail`, keystore check, `output-metadata.json`, `apkanalyzer`, `apksigner`, `sha256sum`, isolasi `mapping.txt`).
- **AC-04 (Static Contract Tests & Negative Tests):** `tests/test_devops_contracts.py` memverifikasi versi Node 24 untuk kelima action target, trigger, DAG, permissions least-privilege, dan tidak ada duplikasi step dalam satu job, serta menyertakan negative test yang gagal jika versi lama muncul atau step terduplikasi.
- **AC-05 (Local Verification Exit 0):**
  - `python3 -m unittest discover -s tests -v` lulus 100% (`exit=0`) termasuk `test_devops_contracts.py`, `test_qa_contracts.py`, `test_security_contracts.py`, `test_public_visibility_contracts.py`, dan `test_security_publish_hygiene.py`.
  - Validasi sintaks YAML `.github/workflows/build.yml` dan `.github/workflows/release.yml` (via `load_workflow` / PyYAML bila tersedia) lulus (`exit=0`).
- **AC-06 (Deployment Log & Local Commit):**
  - `docs/devops/DEPLOYMENT_LOG.md` memuat bagian CI Fix berisi ringkasan perubahan, bukti hasil test + validasi YAML, commit hash lokal pada branch `feat/agy-remote-1add1ead`, serta status `MANUAL_HANDOFF_REQUIRED` (patuh kontrak `test_public_visibility_contracts.py`: tanpa flag `--private` atau `--force` tanpa larangan).
  - Perubahan di-commit secara lokal di branch `feat/agy-remote-1add1ead` tanpa menjalankan `git push` atau `git push --force`.

---

## 5. Skenario Negatif & Edge Cases (EC-01 .. EC-05)

- **EC-01 (Sisa Action Versi Lama / Partial Upgrade):** Jika masih ada satu saja job di `build.yml` atau `release.yml` yang tertinggal memakai `actions/checkout@v4`, `actions/setup-java@v4`, `android-actions/setup-android@v3`, `gradle/actions/setup-gradle@v4`, atau `gradle/actions/wrapper-validation@v4`, static contract test WAJIB gagal (fail-closed).
- **EC-02 (Duplikasi Step pada Job):** Jika sebuah job secara tidak sengaja memiliki dua step `uses:` yang sama (misal dua kali `actions/checkout@v7` atau dua kali `android-actions/setup-android@v4` atau dua kali nama step identik dalam job yang sama), static contract test WAJIB mendeteksi dan menolak.
- **EC-03 (Regresi Parameter JDK/Gradle/SDK):** Jika upgrade `actions/setup-java@v6` atau `gradle/actions/setup-gradle@v6` menghilangkan `distribution: temurin`, `java-version: "17"`, `gradle-version: "8.9"`, atau langkah `sdkmanager`, verifikasi contract test WAJIB gagal.
- **EC-04 (Regresi Fail-Closed Guard atau Permissions):** Jika editing `release.yml` secara tidak sengaja mengubah `permissions` non-publish menjadi `write`, menghapus `environment: release-signing` / `production-release`, atau merusak DAG `needs`, test `ReleaseWorkflowContractTest` WAJIB gagal.
- **EC-05 (Pelanggaran Hygiene `DEPLOYMENT_LOG.md` & Sandbox Push Boundary):** Jika pembaruan `docs/devops/DEPLOYMENT_LOG.md` menyelipkan teks `--private` atau perintah `--force` di dalam code fence (melanggar `test_public_visibility_contracts.py`), atau jika agen mencoba menjalankan `git push`/`gh` di sandbox (diblokir `exit=126`), verifikasi harus menandainya sebagai pelanggaran; push/PR ke remote tetap berstatus `MANUAL_HANDOFF_REQUIRED` untuk orkestrator + konfirmasi human.

---

## 6. Backlog Task Teknis (Terurut Berdasarkan Dependensi)

1. **T-01 [Architect — Design Review]:** Review `PRD_CI_NODE24_FIX.md`, `.github/workflows/build.yml`, `.github/workflows/release.yml`, dan `tests/test_devops_contracts.py`; konfirmasi kontrak versi Node 24, integritas DAG/permissions/fail-closed guards, serta desain negative tests EC-01..EC-05 (tanpa dependensi sirkular).
2. **T-02 [DevOps — Workflow & Contract Implementation]** *(depends on T-01)*:
   - Perbarui 5 action target pada `.github/workflows/build.yml` dan `.github/workflows/release.yml`.
   - Tambahkan/perbarui static contract tests di `tests/test_devops_contracts.py` (positif + negatif untuk versi action Node 24 & anti-duplikasi step) menggunakan `tests/workflow_dag_utils.py`.
   - Jalankan `python3 -m unittest discover -s tests -v` dan validasi sintaks YAML kedua workflow.
   - Tambahkan catatan CI Fix ke `docs/devops/DEPLOYMENT_LOG.md` dan lakukan commit lokal pada branch `feat/agy-remote-1add1ead` (tanpa `git push`).
3. **T-03 [QA-Tester — Independent Verification]** *(depends on T-02)*:
   - Verifikasi independen seluruh AC-01..AC-06 dan EC-01..EC-05.
   - Jalankan ulang `python3 -m unittest discover -s tests -v` dan validasi sintaks YAML.
   - Terbitkan laporan QA di `docs/qa/QA_REPORT_CI_NODE24_FIX.md`.
4. **T-04 [PM — Final Sign-Off & Orchestrator Handoff]** *(depends on T-03)*:
   - Verifikasi seluruh bukti PASS + commit hash lokal + status `MANUAL_HANDOFF_REQUIRED` untuk push & update PR #1 oleh orkestrator setelah konfirmasi human.

---

## 7. Komposisi Tim (`team_plan`) — Right-Sizing CI/CD Murni

Proyek ini murni perbaikan workflow CI/CD dan static contract test (zero perubahan kode Android, UI/UX, Backend, Data, atau Mobile). Sesuai praktik right-sizing (`proj-3afe50ff`), hanya **3 role relevan** yang diaktifkan; seluruh role lain (`ui-ux`, `backend`, `frontend`, `data-engineer`, `mobile`, `security-engineer`) bernilai `0`.

| Role | Count | Provider & Model | Effort | Fokus Tugas |
|---|---:|---|---|---|
| `architect` | 1 | `9router` / `ds/deepseek-v4-pro` | `high` | Review desain upgrade Node 24, kepatuhan ADR-006 (DAG, permissions, fail-closed guards), dan desain contract test EC-01..EC-05 |
| `devops` | 1 | `9router` / `ds/deepseek-v4-pro` | `medium` | Update `build.yml` & `release.yml`, tambah contract test Node 24 & anti-duplikasi step, validasi YAML + unittest, update `DEPLOYMENT_LOG.md`, commit lokal di `feat/agy-remote-1add1ead` |
| `qa-tester` | 1 | `9router` / `ds/deepseek-flash` | `low` | Verifikasi independen AC-01..AC-06 & EC-01..EC-05, eksekusi `unittest` + validasi YAML, dan laporan `docs/qa/QA_REPORT_CI_NODE24_FIX.md` |

> **Pertimbangan Kuota:** Kuota mingguan Antigravity Gemini saat ini 0%, sementara saldo `9router` (DeepSeek Paid 4.41 USD, OpenRouter 5.28 USD) sehat. Seluruh workload sub-agent dialihkan ke `9router` (`ds/deepseek-v4-pro` untuk reasoning/implementasi presisi dan `ds/deepseek-flash` untuk verifikasi cepat & hemat token).

---

## 8. Budget Token & Risiko per Fase

| Fase | Role Utama | Estimasi Token | Risiko Utama | Mitigasi |
|---|---|---:|---|---|
| **Planning** | `pm` | ~6,000 | Scope creep mengubah action di luar daftar atau mengubah logika release | Scope & Non-Goals terkunci eksplisit pada 5 action target; baca hanya file workflow & test relevan |
| **Design / Review** | `architect` | ~8,000 | Terlewatnya salah satu job di `release.yml` (6 job) atau regresi `D-CI-01` | Checklist per-job untuk `build.yml` (4 job) & `release.yml` (6 job) + verifikasi ADR-006 |
| **Implementation** | `devops` | ~12,000 | Kesalahan indentasi YAML, pelanggaran `test_public_visibility_contracts.py` saat edit `DEPLOYMENT_LOG.md`, atau mencoba `git push` di sandbox | Gunakan `edit_file` terarah, validasi YAML + full `unittest` (`exit=0`), commit lokal saja & catat `MANUAL_HANDOFF_REQUIRED` |
| **QA Verification** | `qa-tester` | ~8,000 | False-positive contract test (tautologi tanpa negative test) | Wajib verifikasi negative test EC-01..EC-05 dan jalankan full suite `python3 -m unittest discover -s tests -v` |
| **Final Sign-off** | `pm` | ~4,000 | Handoff push/PR tidak jelas bagi orkestrator/human | Verifikasi commit hash lokal di `feat/agy-remote-1add1ead` + status `MANUAL_HANDOFF_REQUIRED` (tanpa meminta human mengetik manual bila orkestrator menangani push) |
| **Total Estimasi** | — | **~38,000** | — | Hemat kuota dengan `9router` & pembacaan file parsial |

### Catatan Risiko Lingkungan Sandbox (Wajib Diketahui Sejak Planning)
- **Blokir `git push` / `gh`:** Sandbox memblokir `git push`, `git push --force`, dan CLI `gh` (`exit=126`). DevOps hanya melakukan commit lokal di branch `feat/agy-remote-1add1ead` dan menuliskan status `MANUAL_HANDOFF_REQUIRED` di `docs/devops/DEPLOYMENT_LOG.md`. Orkestrator akan menjalankan pre-push check dan melakukan push/update PR #1 secara otomatis setelah konfirmasi human.
- **Tidak ada Android SDK / Gradle lokal:** Validasi runtime nyata untuk `android-actions/setup-android@v4` dan Gradle hanya terjadi saat GitHub Actions berjalan di runner `ubuntu-latest` setelah push ke PR #1; verifikasi lokal di sandbox dilakukan secara deterministik melalui validasi sintaks YAML dan full static contract test suite (`python3 -m unittest discover -s tests -v`).
