# Pre-Publish Security Audit — Public Repository (`agy-remote`)

**Proyek:** `agy-remote` (`proj-1add1ead`)  
**Role:** security-engineer  
**Fase:** QA_VERIFICATION — audit sebelum go-public  
**Ruang lingkup:** working tree + git index + riwayat git, sebelum repo dipublikasikan sebagai **public**  
**Referensi:** `PRD_PUBLIC_REPO_PUBLISH.md` (US-PUB-02, FR-PUB-02.1/02.2, EC-PUB-04), `docs/architecture/ADR-004-SECURITY-BOUNDARY.md`

**Verdict: REJECTED (blocking) — 1 temuan HIGH terbuka (SEC-PUB-01).**

---

## 1. Metode & Bukti Eksekusi

| # | Langkah | Perintah / Alat | Hasil faktual |
|---|---|---|---|
| 1 | Pemindaian secret & hygiene seluruh file tracked + untracked-unignored | `python3 security/prepublish_scan.py` | `tracked_files=158 untracked_files=4`, `gitignore_present=False`; 1 temuan HIGH (false positive fixture); `tracked_sandbox_logs=8` (MEDIUM) |
| 2 | Verifikasi riwayat git | `git log --all --oneline` | Hanya 1 commit: `082c12b chore: initial commit` → tidak ada commit lama yang membocorkan kredensial |
| 3 | Pencarian pola sensitif pada dokumen/konfigurasi | `grep_search` (email/alamat, `.sandbox-logs`, kata kunci `API_KEY`/`KEYSTORE`/`ANTIGRAVITY`/`OPENROUTER`/`quota`/`USD`) | `NO_MATCHES` pada cakupan yang dipindai |
| 4 | Review konfigurasi keamanan Android | `app/src/main/res/xml/network_security_config.xml`, `app/src/main/AndroidManifest.xml` | `cleartextTrafficPermitted="false"`, `usesCleartextTraffic="false"`, `allowBackup="false"` — tidak ada regresi |
| 5 | Kontrak keamanan publikasi (baru) | `tests/test_security_publish_hygiene.py` | Gate fail-closed (lihat §4) |

Catatan bukti: scanner melaporkan `untracked_files=4`; keempatnya juga dipindai dan tidak mengandung temuan secret/HIGH.

---

## 2. Temuan

### SEC-PUB-01 — HIGH — Log internal `.sandbox-logs/*` ter-track di git
- **Bukti:** `python3 security/prepublish_scan.py` → `tracked_sandbox_logs=8`, contoh: `.sandbox-logs/code_review-architect.log`, `.sandbox-logs/deploy_prod-devops.log`, `.sandbox-logs/implementation-devops.log`, `.sandbox-logs/implementation-mobile-1.log`, `.sandbox-logs/implementation-mobile-2.log`, `.sandbox-logs/qa_verification-qa-tester.log`, ... (daftar penuh: `git ls-files .sandbox-logs`). Berkas berada di commit `082c12b`.
- **Dampak:** log operasional internal (nama role, urutan kerja, path workspace, metadata tooling) akan terpublikasi permanen di repository **PUBLIC** dan ter-cache oleh GitHub/fork/mirror. Ini information disclosure, bukan sekadar kerapian repo.
- **Mitigasi (devops):** `git rm -r --cached .sandbox-logs` (dan `security/internal_logs` bila ada), tambahkan `.sandbox-logs/` ke `.gitignore`, lalu amend/re-commit commit tunggal `082c12b` (repo masih 1 commit & belum di-push sehingga tidak ada risiko rewrite riwayat publik). Verifikasi: `git ls-files .sandbox-logs` harus kosong.

### SEC-PUB-02 — MEDIUM — `.gitignore` tidak ada (`gitignore_present=False`)
- **Bukti:** output scanner `gitignore_present=False`.
- **Dampak:** tidak ada guard preventif; setiap `git add .` berikutnya berpotensi meng-commit `.env`, `*.jks`, `local.properties`, atau keystore ke repo PUBLIC.
- **Mitigasi (devops):** buat `.gitignore` root yang memuat minimal `.sandbox-logs/`, `security/internal_logs/`, `.env`, `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `*.pem`, `*.key`, `local.properties`, `*.ppk`.

### SEC-PUB-03 — LOW / INFO (false positive, sudah ditutup) — `url_basic_auth` di `BookmarkUrlValidatorTest.kt:59`
- **Bukti:** `app/src/test/java/com/agy/remote/data/BookmarkUrlValidatorTest.kt:59` berisi literal URL dengan userinfo di dalam daftar `blocked` yang di-assert `assertFalse(BookmarkUrlValidator.isBookmarkable(url))` (baris 46–48). Ini fixture negative test, **bukan** kredensial.
- **Mitigasi (security-engineer, selesai):** `security/prepublish_scan.py` kini memiliki `FIXTURE_GUARDS` yang hanya men-suppress pasangan `(file, rule)` tersebut **jika** substring guard persis ada pada baris yang cocok; setiap suppression dicetak sebagai `[SUPPRESSED-FIXTURE]` sehingga tetap auditable dan tidak melemahkan deteksi kredensial nyata.

### SEC-PUB-04 — INFO — 4 file untracked belum diputuskan
- **Bukti:** `untracked_files=4` dari scanner; tidak ada temuan secret pada keempatnya.
- **Mitigasi (devops):** putuskan setiap file (commit intentional atau ignore) sebelum push agar repo publik tidak menerima file setengah jadi.

### SEC-PUB-05 — PASS — Tidak ada kredensial/berkas sensitif nyata
- Tidak ada berkas yang cocok dengan kelas sensitif: `.env*`, `id_rsa*`/`id_dsa*`/`id_ecdsa*`/`id_ed25519*`, `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `*.pem`, `*.key`, `*.ppk`, `credentials*.json`, `service-account*.json`, `keystore.properties`, `local.properties`.
- Tidak ada pola secret literal: blok private key, token GitHub (`gh*_…`/`github_pat_…`), AWS access key, Google API key/OAuth secret, Slack token, token `sk-…`, `Bearer <literal>`, atau assignment secret pada file konfigurasi.
- Riwayat git hanya 1 commit (`082c12b`) dan tidak memuat pola secret selain fixture yang terdokumentasi di SEC-PUB-03.
- Konfigurasi transport & backup Android tetap aman (`cleartextTrafficPermitted=false`, `usesCleartextTraffic=false`, `allowBackup=false`).

---

## 3. Verdict & Syarat Rilis

**REJECTED (`approved: false`)** — rilis publik ditolak selama **SEC-PUB-01 (HIGH)** dan **SEC-PUB-02 (MEDIUM)** belum diperbaiki.

Syarat keluar dari status blocking (semua wajib `exit=0`):
1. `python3 security/prepublish_scan.py` → `SECRET/HYGIENE FINDINGS: none`, `tracked_sandbox_logs=0`, `gitignore_present=True`, `suppressed_fixture_matches=1`.
2. `git ls-files .sandbox-logs` → kosong.
3. `python3 -m unittest discover -s tests -v` → seluruh suite hijau, termasuk `tests/test_security_publish_hygiene.py` dan `tests/test_security_contracts.py`.
4. Token GitHub/personal access token tidak boleh ditulis ke `docs/devops/DEPLOYMENT_LOG.md`, `docs/devops/PUBLISH_HANDOFF.md`, atau laporan QA (FR-PUB-02.2).

Urutan publikasi aman: perbaiki SEC-PUB-01/02 → verifikasi butir 1–3 → baru `gh repo create <owner>/agy-remote --public` + push `main` (lihat `docs/devops/PUBLISH_HANDOFF.md`) → pasca-push cek `gh repo view --json name,visibility,url` (`visibility=PUBLIC`) dan pastikan tidak ada berkas internal pada tree GitHub.

---

## 4. Security Contract Test (baru)

`tests/test_security_publish_hygiene.py` menegakkan 5 kondisi blocking secara fail-closed:
1. Tidak ada artefak internal-only (`.sandbox-logs/`, `security/internal_logs/`) ter-track di git.
2. `.gitignore` ada dan mencakup kelas berkas pembawa secret.
3. Tidak ada berkas `.env`/keystore/private key/credentials ter-track.
4. `security/prepublish_scan.py` keluar dengan kode 0.
5. Riwayat `git log --all -p` tidak memuat literal secret (dengan guard fixture terdokumentasi).

Catatan kejujuran status: pada audit ini test belum dijalankan pasca-penulisan; secara desain test #1 dan #2 **akan FAIL** sampai SEC-PUB-01/02 diperbaiki (by design, sebagai gate). Jalankan `python3 -m unittest tests.test_security_publish_hygiene -v` setelah remediasi dan lampirkan outputnya di `docs/devops/DEPLOYMENT_LOG.md`.
