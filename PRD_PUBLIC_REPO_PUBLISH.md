# PRD Addendum — Public GitHub Repository Publish (`agy-remote`)

**Proyek:** `agy-remote` (`proj-1add1ead`)  
**Versi:** 1.0.0  
**Status:** Proposed (Menunggu Human Approval Gate #1)  
**Ruang Lingkup:** DevOps / Repository Publish & Pre-Publish Hygiene (tanpa perubahan kode aplikasi Android maupun arsitektur CI/CD)  
**Referensi Sebelumnya:** `PRD.md`, `PRD_CI_PUBLISH.md`, `docs/devops/PUBLISH_HANDOFF.md`, `docs/devops/DEPLOYMENT_LOG.md`

---

## 1. Ringkasan Eksekutif

Pada iterasi sebelumnya (`proj-80a20403`), publikasi repository `agy-remote` ke GitHub ditandai sebagai `MANUAL_HANDOFF_REQUIRED` karena lingkungan sandbox memblokir `gh` dan `git push`, serta contoh perintah handoff masih menggunakan visibility `--private`.

Saat ini user telah menambahkan kemampuan untuk mempublikasikan repository baru di lingkungan eksekusi dan menginstruksikan secara eksplisit agar repository dipublikasikan dengan:
- **Nama repository:** `agy-remote`
- **Tipe / Visibility:** **`public`**

Dokumen ini mendefinisikan spesifikasi, kriteria penerimaan terukur, skenario negatif/edge cases, kontrol keamanan pra-publikasi untuk repository publik, serta rencana tim yang ramping agar proses publikasi dan verifikasi berjalan aman, idempoten, dan terdokumentasi jujur berbasis bukti eksekusi.

---

## 2. Scope & Non-Goals

### In-Scope
1. **Pre-Publish Public Hygiene Check:** Memastikan tidak ada secret, API key, token, file keystore (`.jks`/`.keystore`), atau kredensial sensitif di working tree maupun file yang akan dipublish ke repository publik, serta memastikan full static contract suite (`tests/`) lulus 100%.
2. **Publish Repository Publik `agy-remote`:**
   - Memeriksa status autentikasi GitHub (`gh auth status`) dan kondisi remote lokal (`git remote -v`, branch `main`).
   - Membuat repository GitHub baru bernama **`agy-remote`** dengan visibility **`public`** (`--public`), menghubungkan remote `origin`, dan melakukan push branch `main` secara idempoten (aman jika remote/repo sudah ada).
   - Memverifikasi visibility repository benar-benar `PUBLIC` (mis. via `gh repo view --json name,visibility,url,defaultBranchRef`).
3. **Pembaruan Dokumentasi Operasional:**
   - Memperbarui `docs/devops/PUBLISH_HANDOFF.md` agar seluruh perintah dan referensi menggunakan `--public` (menggantikan `--private`) serta mencerminkan status aktual (`EXECUTED` bila berhasil dengan URL & bukti output, atau `BLOCKED` / `MANUAL_HANDOFF_REQUIRED` bila environment masih menolak/error).
   - Memperbarui `docs/devops/DEPLOYMENT_LOG.md` dengan catatan eksekusi aktual (`proj-1add1ead`), bukti output command, dan hasil full static contract suite (`python3 -m unittest discover -s tests -v`).
4. **Verifikasi QA & Review Architect:**
   - Memastikan zero regression pada `.github/workflows/build.yml`, `.github/workflows/release.yml`, dan seluruh `tests/test_*_contracts.py`.
   - Menyusun laporan verifikasi QA di `docs/qa/QA_REPORT_PUBLIC_PUBLISH.md`.

### Non-Goals
- Tidak mengubah kode aplikasi Android (`app/src/**`, `app/build.gradle.kts`, `app/proguard-rules.pro`).
- Tidak mengubah struktur DAG atau trigger `.github/workflows/build.yml` maupun `.github/workflows/release.yml` (tetap terkunci sesuai ADR-006 dan D-CI-01).
- Tidak membuat atau mengunggah GitHub Secrets signing produksi (`AGY_KEYSTORE_*`) maupun mengubah konfigurasi Human Approval Gate #2 (`production-release`).
- Tidak melakukan `git push --force` destruktif yang menghapus riwayat commit remote.

---

## 3. User Stories & Functional Requirements

### US-PUB-01: Publikasi Repository Publik `agy-remote`
> Sebagai pemilik proyek, saya ingin repository lokal `agy-remote` dipublikasikan ke GitHub dengan nama `agy-remote` dan tipe `public` agar kode sumber dapat diakses publik dan workflow CI `Android CI Build` dapat berjalan otomatis.

- **FR-PUB-01.1:** Repository GitHub dibuat/dikonfigurasi dengan nama tepat **`agy-remote`** dan visibility **`public`**.
- **FR-PUB-01.2:** Remote `origin` mengarah ke repository `agy-remote` yang valid dan branch `main` ter-push ke `origin`.
- **FR-PUB-01.3:** Verifikasi pasca-publish mengonfirmasi `name == "agy-remote"` dan `visibility == "PUBLIC"`.

### US-PUB-02: Keamanan Pra-Publikasi untuk Repository Publik
> Sebagai maintainer, saya ingin memastikan tidak ada secret, kredensial, atau file sensitif yang ikut terpublikasi saat repository dibuka ke publik.

- **FR-PUB-02.1:** Sebelum publish, dilakukan pemeriksaan tidak adanya file keystore/secret yang terlacak di git serta seluruh `tests/test_security_contracts.py` lulus.
- **FR-PUB-02.2:** Tidak ada token, PAT, atau output kredensial sensitif yang ditulis ke `DEPLOYMENT_LOG.md`, `PUBLISH_HANDOFF.md`, maupun laporan QA.

### US-PUB-03: Konsistensi Dokumentasi & Kejujuran Status Eksekusi
> Sebagai tim engineering, saya ingin dokumen handoff dan deployment log mencerminkan konfigurasi `public` serta status eksekusi aktual berbasis bukti perintah (bukan asumsi).

- **FR-PUB-03.1:** Seluruh referensi `--private` untuk pembuatan repo `agy-remote` di `docs/devops/PUBLISH_HANDOFF.md` dan `docs/devops/DEPLOYMENT_LOG.md` diperbarui menjadi `--public`.
- **FR-PUB-03.2:** Status di `DEPLOYMENT_LOG.md` memisahkan secara tegas hasil `EXECUTED` (wajib ada bukti `exit=0` aktual) dari item yang belum/gagal dijalankan (`BLOCKED` / `MANUAL_HANDOFF_REQUIRED`).

---

## 4. Acceptance Criteria Terukur

- **AC-PUB-01 (Pre-Publish Security & Contract Gate):** Full static contract test suite (`python3 -m unittest discover -s tests -v`) lulus 100% (`exit=0`) dan pemeriksaan hygiene memastikan tidak ada secret/keystore/credential yang ter-track sebelum publish.
- **AC-PUB-02 (Repository Name & Public Visibility):** Repository GitHub dibuat/dipublikasikan dengan nama tepat `agy-remote` dan visibility `PUBLIC` (dibuktikan melalui output `gh repo create` / `gh repo view --json name,visibility,url` dengan `exit=0`), atau apabila environment gagal/memblokir, error aktual dicatat transparan tanpa klaim palsu.
- **AC-PUB-03 (Remote & Branch `main` Sync):** Remote `origin` terpasang mengarah ke repo `agy-remote` dan branch `main` berhasil di-push (`git push -u origin main` / `--push` pada `gh repo create` dengan `exit=0`), tanpa menggunakan `--force` destruktif.
- **AC-PUB-04 (Documentation Parity `--public`):** `docs/devops/PUBLISH_HANDOFF.md` dan `docs/devops/DEPLOYMENT_LOG.md` tidak lagi menginstruksikan `--private` untuk pembuatan repo `agy-remote`, melainkan secara konsisten menggunakan `--public` dan mencatat bukti hasil eksekusi aktual `proj-1add1ead`.
- **AC-PUB-05 (Zero Workflow/Code Regression):** Tidak ada perubahan pada kode aplikasi Android maupun `.github/workflows/build.yml` dan `.github/workflows/release.yml`; seluruh contract tests DevOps, QA, dan Security tetap lulus 100%.
- **AC-PUB-06 (QA Sign-Off Report):** `docs/qa/QA_REPORT_PUBLIC_PUBLISH.md` memverifikasi AC-PUB-01..AC-PUB-05 dan EC-PUB-01..EC-PUB-05 dengan bukti eksekusi nyata.

---

## 5. Skenario Negatif & Edge Cases Terukur (EC-PUB-01 s/d EC-PUB-05)

- **EC-PUB-01 (Repository `agy-remote` Sudah Ada di Akun GitHub):** Jika `gh repo create agy-remote --public` gagal karena repo `agy-remote` sudah ada, DevOps tidak boleh gagal buta; periksa visibility repo eksisting (`gh repo view`), pastikan visibility diubah/dikonfirmasi `public` jika perlu, pasang remote `origin` secara idempoten (`git remote set-url` / `git remote add`), lalu push `main` tanpa `--force`.
- **EC-PUB-02 (Remote `origin` Lokal Sudah Terpasang ke URL Lama/Berbeda):** Sebelum menjalankan `git remote add origin`, DevOps memeriksa `git remote -v`. Jika `origin` sudah ada, gunakan `git remote set-url origin <url>` (bukan gagal karena `remote origin already exists`) dan catat perubahan URL di `DEPLOYMENT_LOG.md`.
- **EC-PUB-03 (Autentikasi `gh` Belum Aktif / Token Kurang Scope / Sandbox Masih Memblokir):** Jika `gh auth status`, `gh repo create`, atau `git push` mengembalikan error autentikasi (401/403), missing scope, atau `SANDBOX_DENIED` (exit 126), DevOps dilarang memalsukan status `EXECUTED` atau mencoba bypass akses; catat kode exit & pesan error persis di `DEPLOYMENT_LOG.md`, tandai status `BLOCKED` / `MANUAL_HANDOFF_REQUIRED`, dan sediakan perintah siap-salin `--public` di `PUBLISH_HANDOFF.md`.
- **EC-PUB-04 (Deteksi File Sensitif / Secret Sebelum Publish ke Public):** Jika pemeriksaan pra-publikasi menemukan file keystore (`.jks`, `.keystore`), `.env`, atau pola secret/token yang ter-track di git, proses publish **WAJIB DIBATALKAN** terlebih dahulu sebelum membuat repo publik dan dilaporkan ke Architect/PM untuk remediasi.
- **EC-PUB-05 (Branch Lokal Bukan `main` atau Ada Uncommitted Changes):** Sebelum push, pastikan branch aktif adalah `main` (tanpa kehilangan commit) dan perubahan dokumentasi bersih/tercatat; jangan pernah memaksa push branch tak dikenal atau menimpa riwayat remote (`--force` dilarang).

---

## 6. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
| :--- | :--- | :--- |
| Eksposur secret/kredensial saat repo diubah/dibuat `public` | Kebocoran kredensial permanen di riwayat publik | Wajib pre-publish scan (tracked files + `test_security_contracts.py`) dan dilarang menulis token ke log/dokumen (EC-PUB-04) |
| Kemampuan publish baru di sandbox masih terkendala autentikasi/scope `gh` atau blokir residual (exit 126) | Publish otomatis gagal | Tangani secara fail-closed & jujur: laporkan exit code aktual, tandai `BLOCKED`/`MANUAL_HANDOFF_REQUIRED`, perbarui handoff dengan `--public` (EC-PUB-03) |
| Konflik nama repo atau remote `origin` sudah ada | Kegagalan command `gh repo create` / `git remote add` | Terapkan alur cek-dulu & idempoten (`gh repo view`, `git remote set-url`) tanpa `--force` destruktif (EC-PUB-01, EC-PUB-02) |
| Inkonsistensi dokumen handoff lama yang masih menyebut `--private` | Operator keliru membuat repo private saat fallback | Perbarui seluruh referensi di `PUBLISH_HANDOFF.md` & `DEPLOYMENT_LOG.md` menjadi `--public` dan verifikasi lewat QA (AC-PUB-04) |

---

## 7. Team Plan (Right-Sized)

Karena scope murni **Repository Publish & Verification** (tanpa pengembangan UI/Android/Backend/Data/Mobile), tim di-right-size menjadi **3 role aktif** dan seluruh workload dialihkan ke `9router` mengingat sisa kuota mingguan Antigravity berada di 0%:

| Role | Count | Provider | Model | Focus | Effort | Timeout (s) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `architect` | 1 | `9router` | `ds/deepseek-flash` | Review pra-publikasi keamanan repo publik, validasi zero-regression kontrak CI/CD, dan verifikasi kejujuran status eksekusi | `medium` | `600` |
| `devops` | 1 | `9router` | `ds/deepseek-flash` | Jalankan pre-publish hygiene check, eksekusi publish repo `agy-remote` (`--public`) secara idempoten, verifikasi visibility & push `main`, perbarui `PUBLISH_HANDOFF.md` & `DEPLOYMENT_LOG.md` | `medium` | `900` |
| `qa-tester` | 1 | `9router` | `openrouter/google/gemini-helium` | Jalankan full static contract suite (`python3 -m unittest discover -s tests -v`), verifikasi AC-PUB-01..AC-PUB-06 & EC-PUB-01..EC-PUB-05, verifikasi konsistensi `--public`, buat `docs/qa/QA_REPORT_PUBLIC_PUBLISH.md` | `low` | `600` |

**Role tidak aktif (`count: 0`):** `ui-ux`, `backend`, `frontend`, `data-engineer`, `mobile`, `security-engineer`.

---

## 8. Task Breakdown Berurutan (Dependensi)

1. **T-PUB-01 (Architect):** Review singkat kesiapan pra-publikasi repo publik (checklist hygiene secret/keystore, zero-regression CI/CD, dan alur idempoten publish `agy-remote --public`). *(Dependensi: Approval Gate #1)*
2. **T-PUB-02 (DevOps):** Jalankan pre-publish check (git status/tracked files hygiene + full `unittest` suite), lalu eksekusi publikasi repo GitHub bernama `agy-remote` bertipe `public`, verifikasi visibility `PUBLIC` & push branch `main`. *(Dependensi: T-PUB-01)*
3. **T-PUB-03 (DevOps):** Perbarui `docs/devops/PUBLISH_HANDOFF.md` dan `docs/devops/DEPLOYMENT_LOG.md` (ganti seluruh `--private` menjadi `--public`, catat bukti eksekusi aktual `EXECUTED` atau status `BLOCKED`/`MANUAL_HANDOFF_REQUIRED` jika environment gagal). *(Dependensi: T-PUB-02)*
4. **T-PUB-04 (QA Tester):** Jalankan `python3 -m unittest discover -s tests -v` (100% PASS), audit AC-PUB-01..AC-PUB-06 & EC-PUB-01..EC-PUB-05, pastikan tidak ada kontradiksi `--private` di dokumen baru, dan terbitkan `docs/qa/QA_REPORT_PUBLIC_PUBLISH.md`. *(Dependensi: T-PUB-03)*
5. **T-PUB-05 (Architect & PM):** Final review bukti eksekusi dan QA sign-off sebelum penutupan proyek. *(Dependensi: T-PUB-04)*
