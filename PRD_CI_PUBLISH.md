# PRD Addendum — GitHub Repository Publish & CI Trigger Refinement

**Proyek:** agy-remote (`proj-80a20403`)  
**Versi:** 1.0.0  
**Status:** Approved — Final PM Sign-off (QA PASS; siap commit, push, dan Pull Request)  
**Ruang Lingkup:** DevOps / CI/CD (bukan perubahan fitur aplikasi)

---

## 1. Ringkasan Eksekutif

Repository `agy-remote` sudah memiliki `.github/workflows/build.yml` dan `.github/workflows/release.yml` beserta static contract test suite (`tests/test_devops_contracts.py`, `tests/test_qa_contracts.py`, `tests/test_security_contracts.py`). Tugas ini bertujuan untuk:

1. **Mempublikasikan repository lokal ke GitHub** (remote repository) agar workflow CI/CD dapat berjalan di GitHub Actions.
2. **Menyempurnakan trigger workflow build** agar hanya berjalan pada:
   - `push` ke branch `main`
   - `pull_request` ke `main` dengan `types: [opened, synchronize, reopened]` untuk validasi pra-merge. Merge PR dicakup oleh event `push` ke `main`, sehingga `pull_request.closed` tidak digunakan (menghindari double-build).

Catatan penting: lingkungan sandbox eksekusi **tidak mengizinkan** operasi `git push` ke remote maupun CLI `gh` (exit code 126). Oleh karena itu, langkah publish repository harus didokumentasikan sebagai **handoff manual** oleh human/devops dengan akses GitHub.

---

## 2. Scope & Non-Goals

### In-Scope
- Menyiapkan remote GitHub (`origin`) dan mendorong seluruh commit/tag/branch `main` yang ada.
- Memodifikasi `.github/workflows/build.yml`:
  - `on.push.branches`: hanya `main` (hapus `develop`, `feat/**`, `fix/**` agar fokus sesuai brief).
  - `on.pull_request.branches`: hanya `main`.
  - `on.pull_request.types`: `[opened, synchronize, reopened]`; event `closed` tidak digunakan karena merge PR sudah memicu `push` ke `main` (menghindari double-build).
  - `permissions.contents: read` di level workflow/job.
  - `concurrency.cancel-in-progress: true`.
- Memperbarui `tests/test_devops_contracts.py` (dan bila perlu `tests/test_qa_contracts.py`) untuk memvalidasi trigger baru:
  - `push` hanya berisi `main` (tidak ada `develop`/`feat/**`/`fix/**`).
  - `pull_request` hanya berisi `main` dengan `types` yang diharapkan.
  - Tidak ada `pull_request_target`.
- Menyediakan minimal 5 skenario negatif/edge case terukur (EC-CI-01 s/d EC-CI-05).
- Dokumentasi manual handoff publish di `docs/devops/DEPLOYMENT_LOG.md`.

### Non-Goals
- Tidak mengubah `.github/workflows/release.yml` (tetap sesuai ADR-006).
- Tidak mengubah `app/build.gradle.kts`, kode aplikasi, atau resource Android.
- Tidak membuat/mengelola GitHub Secrets di dalam sandbox (handoff manual).
- Tidak menjalankan `gh pr create` / `git push` secara paksa di sandbox yang sudah dilarang.
- Tidak menyediakan bypass autentikasi atau akses owner repository.

---

## 3. User Stories & Functional Requirements

### US-DEV-01: Mempublikasikan Repository ke GitHub
> Sebagai maintainer, saya ingin repository lokal `agy-remote` tersedia di GitHub sehingga workflow CI/CD bisa berjalan dan riwayat commit terpusat.

- **FR-DEV-01.1:** Terdapat remote `origin` yang valid (mis. `https://github.com/<owner>/agy-remote.git`).
- **FR-DEV-01.2:** Branch `main` dan tag yang ada ter-push ke remote GitHub.
- **FR-DEV-01.3:** Jika sandbox memblokir `git push`/`gh`, dokumentasi langkah manual disediakan dan tidak dianggap sebagai kegagalan implementasi.

### US-DEV-02: Workflow Build Berjalan pada Push ke `main`
> Sebagai developer, ketika saya melakukan push langsung ke branch `main`, saya ingin workflow `Android CI Build` otomatis menjalankan static contract suite, JVM unit tests, lint, dan assemble debug.

- **FR-DEV-02.1:** `on.push.branches` hanya berisi `main` (tidak ada branch lain).
- **FR-DEV-02.2:** Workflow tetap mempertahankan 4-job DAG `contracts -> unit -> lint -> assemble-debug`.
- **FR-DEV-02.3:** Tidak ada trigger `pull_request_target`; permissions tetap `contents: read` di level workflow dan seluruh job.

### US-DEV-03: Workflow Build Berjalan saat PR ke `main` Dibuka/Diperbarui
> Sebagai developer, ketika saya membuka atau memperbarui pull request ke `main`, saya ingin workflow build berjalan untuk validasi pra-merge. Setelah PR di-merge, build juga dijalankan oleh event `push` ke `main`.

- **FR-DEV-03.1:** `on.pull_request.branches` hanya berisi `main`.
- **FR-DEV-03.2:** `on.pull_request.types` = `[opened, synchronize, reopened]`; event `closed` tidak digunakan.
- **FR-DEV-03.3:** Tidak ada trigger `pull_request_target`; hak akses workflow minimal.
- **FR-DEV-03.4:** Tidak ada duplikasi job yang tidak perlu; merge PR dicakup oleh `push main`, sehingga hanya ada satu build per merge (anti double-build).

---

## 4. Acceptance Criteria Terukur

- **AC-CI-01:** `docs/devops/DEPLOYMENT_LOG.md` memuat instruksi manual publish ke GitHub beserta catatan bahwa sandbox memblokir `git push` dan CLI `gh` (exit 126).
- **AC-CI-02:** `build.yml` memiliki `on.push.branches` = `[main]` dan tidak mengandung `develop`, `feat/**`, atau `fix/**`.
- **AC-CI-03:** `build.yml` memiliki `on.push.branches` = `[main]`, `permissions.contents: read`, `concurrency.cancel-in-progress: true`, dan saat `push` ke `main` workflow memicu 4-job DAG `contracts -> unit -> lint -> assemble-debug`.
- **AC-CI-04:** `build.yml` memiliki `on.pull_request.branches` = `[main]` dan `on.pull_request.types` = `[opened, synchronize, reopened]`; event `pull_request.closed` **tidak** digunakan (merge tercakup oleh `push` ke `main`), dan `pull_request_target` dilarang.
- **AC-CI-05:** Static contract suite (`tests/test_devops_contracts.py`) lulus 100% dengan setidaknya 1 test positif yang memvalidasi trigger `push main` + `pull_request [opened, synchronize, reopened]` dan 1 test negatif yang menolak trigger `closed`, `pull_request_target`, serta branch lama (`develop`/`feat`/`fix`).
- **AC-CI-06:** Tidak ada perubahan pada `release.yml`; `tests/test_devops_contracts.py` untuk release workflow tetap lulus.
- **AC-CI-07:** DAG 4-job tetap valid dan urutan topological `contracts -> unit -> lint -> assemble-debug` tidak berubah.

---

## 5. Skenario Negatif & Edge Cases Terukur (EC-CI-01 s/d EC-CI-05)

- **EC-CI-01 (Sandbox blokir `git push`/`gh`):** Saat mencoba menjalankan `git push` atau `gh pr create` di sandbox, perintah keluar dengan kode 125/126/128. Sistem **tidak boleh** menganggap ini failure build; devops harus mendokumentasikan handoff manual dan menulis langkah publish yang jelas di `DEPLOYMENT_LOG.md`.
- **EC-CI-02 (Remote sudah ada / konflik):** Jika remote `origin` sudah terpasang atau branch `main` sudah ada di remote, langkah publish harus idempoten (mis. gunakan `git remote set-url` / `git push --force-with-lease` hanya jika benar-benar diperlukan). Tidak boleh menghapus riwayat atau menimpa tanpa konfirmasi.
- **EC-CI-03 (Static contract test lama masih mengharapkan trigger `develop`/`feat`/`fix`):** Setelah mengubah `build.yml`, test contract lama akan gagal. Oleh karena itu, update `tests/test_devops_contracts.py` harus dilakukan **dalam commit yang sama** dengan perubahan workflow, bukan terpisah, agar CI lokal tetap hijau.
- **EC-CI-04 (Anti double-build saat PR merged):** Karena `pull_request.closed` tidak digunakan, hanya event `push` ke `main` yang mengeksekusi build setelah PR di-merge. Pastikan tidak ada trigger cadangan yang tersembunyi (mis. `pull_request_target`) dan `on.pull_request.types` tidak memuat `closed`.
- **EC-CI-05 (GitHub token/secret tidak tersedia di sandbox):** Proses publish via API GitHub atau `gh auth login` tidak dapat diselesaikan di sandbox. Devops harus menyediakan langkah manual yang membutuhkan PAT/SSH key dari human, bukan mencoba mengeksekusi perintah autentikasi yang pasti gagal.

---

## 6. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
| :--- | :--- | :--- |
| Sandbox memblokir `git push`/`gh` (exit 126) | Repository tidak ter-publish otomatis | Dokumentasikan handoff manual di `DEPLOYMENT_LOG.md`; jangan perlakukan sebagai failure implementasi |
| Static contract tests lama masih mengharapkan trigger branch `develop`/`feat`/`fix` | CI lokal gagal setelah workflow diubah | Update `tests/test_devops_contracts.py` dalam commit yang sama; jalankan `python3 -m unittest discover -s tests -v` lokal |
| Duplikasi run saat PR merged (push + pull_request closed) | Biaya GitHub Actions bertambah | Tidak gunakan `pull_request.closed`; hanya `push main` yang men-build hasil merge, sehingga anti double-build by design |
| Kurangnya akses GitHub (owner/token) | Publish tidak bisa dieksekusi | Butuh human approval/kolaborasi; catat kebutuhan token/akses di handoff |

---

## 7. Team Plan (Diusulkan)

| Role | Count | Provider | Model | Focus | Effort | Timeout (s) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| architect | 1 | 9router | `ds/deepseek-flash` | Review perubahan trigger workflow, pastikan DAG & least-privilege tetap sesuai ADR-006; approve desain trigger final | medium | 900 |
| devops | 1 | 9router | `ds/deepseek-flash` | Siapkan remote/publish handoff; ubah `.github/workflows/build.yml` trigger; update `docs/devops/DEPLOYMENT_LOG.md` | medium | 900 |
| qa-tester | 1 | 9router | `ds/deepseek-flash` | Perbarui `tests/test_devops_contracts.py` + edge cases; jalankan static contract suite lokal; pastikan 100% pass | low | 600 |

**Total personel aktif: 3** (tidak ada ui-ux/backend/frontend/mobile/data-engineer/security-engineer karena scope murni CI/CD).

---

## 8. Task Breakdown Berurutan (Dependensi)

1. **T1 (DevOps):** Audit kondisi remote git & status publish; catat hasil di `DEPLOYMENT_LOG.md`.
2. **T2 (DevOps):** Ubah trigger `build.yml` sesuai AC-CI-02 s/d AC-CI-04.
3. **T3 (QA):** Update `tests/test_devops_contracts.py` agar sesuai trigger baru; tambahkan minimal 1 positive + 1 negative test (AC-CI-05).
4. **T4 (QA):** Jalankan `python3 -m unittest discover -s tests -v`; pastikan seluruh suite lulus.
5. **T5 (Architect):** Review perubahan `build.yml` + `tests/test_devops_contracts.py` terhadap ADR-006 dan checklist keamanan.
6. **T6 (DevOps):** Commit perubahan; jika sandbox mengizinkan, push ke remote; jika tidak, siapkan paket handoff manual ke human.

---

## 9. Definition of Done

- PRD ini disetujui oleh Human Approval Gate #1.
- `build.yml` trigger `push: main` dan `pull_request: main` dengan `pull_request.types: [opened, synchronize, reopened]`; tidak ada `closed`/`pull_request_target`.
- Static contract suite lulus 100% di lingkungan lokal sandbox.
- Dokumentasi publish manual tersedia dan lengkap.
- Tidak ada perubahan pada `release.yml`.
