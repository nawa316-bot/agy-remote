# PRD — CI Fix: Unresolved reference `repeat` pada Char Literal (proj-ea77bbf4)

**Versi:** 1.1.0 (PLANNING, revisi setelah bukti run 53135950414)
**Pemilik:** PM (instance=pm)
**Status:** Menunggu Human Approval Gate #1
**Referensi bukti:** GitHub Actions run `53135950414`, job "JVM Unit Tests" (`164542736795`), head `main @ d63f65d8`.
Step Android SDK 35, wrapper-validation guard, dan setup Gradle = SUCCESS; step "Run debug unit tests" FAILED.

---

## 1. Latar Belakang & Akar Masalah (terverifikasi)

- Error kompilasi CI: `app/src/test/java/com/agy/remote/files/DownloadCoordinatorFilenameTest.kt:31:87 Unresolved reference 'repeat'.`
- Baris 31: `val result = DownloadCoordinator.sanitizeFilename("attachment; filename=${'a'.repeat(300)}.txt", null)`
- **Root cause:** literal `'a'` bertipe `Char` tidak memiliki method `repeat(Int)` (hanya `CharSequence`/`String`). Harus `"a".repeat(300)`.
- **Hasil scan `app/src` (grep `.repeat(`):** hanya 1 kemunculan bermasalah (baris 31). Tiga kemunculan lain sudah benar karena memakai string literal:
  - `core/CoreEngineTest.kt:233` -> `"a".repeat(150)`
  - `data/BookmarkUrlValidatorTest.kt:86` -> `"a".repeat(...)`
  - `data/LocalStateRepositoryTest.kt:107` -> `"あ".repeat(...)`
- Tidak ada pola compile-error Kotlin sejenis (`Char` + method `CharSequence`) yang ditemukan pada scan cepat.

## 2. Tujuan & Scope

**In scope**
- AC-01: `DownloadCoordinatorFilenameTest.kt:31` memakai `"a".repeat(300)`.
- AC-02: Static contract guard baru `tests/test_kotlin_literal_repeat_contract.py` gagal (fail-closed) bila ada pola `'<char>'.repeat(` di `app/src`.
- AC-03: `python3 -m unittest discover -s tests -v` lulus (exit 0) setelah perubahan.
- AC-04: `check_ci_status` dipanggil untuk run/job sumber sebelum dan sesudah perbaikan; hasilnya tercatat di `docs/devops/DEPLOYMENT_LOG_CI_CHAR_REPEAT_FIX.md`.
- AC-05: Commit lokal dibuat di branch kerja aktif (tanpa `git push`/`force`); publish/PR oleh orkestrator (MANUAL_HANDOFF_REQUIRED).

**Non-goals**
- Tidak refactor `DownloadCoordinator.sanitizeFilename` atau mengubah `MAX_FILENAME_LENGTH`.
- Tidak mengubah DAG/trigger/permissions workflow, versi action, atau guard wrapper-validation (sudah hijau).
- Tidak menyentuh signing/release pipeline.

## 3. User Story

- US-01 (Developer/CI): Sebagai maintainer, saya ingin test unit JVM dapat dikompilasi di CI agar job "JVM Unit Tests" hijau kembali dan regresi sejenis tertangkap lebih awal.

## 4. Acceptance Criteria (objektif, dapat diuji QA)

| ID | Kriteria | Cara verifikasi |
|----|----------|-----------------|
| AC-01 | Baris uji panjang filename memakai `"a".repeat(300)`; tidak ada `'a'.repeat(` di repo | grep + guard test |
| AC-02 | Guard `tests/test_kotlin_literal_repeat_contract.py` ada, mencakup >= 20 file `.kt` di `app/src`, dan fail-closed | `python3 -m unittest tests.test_kotlin_literal_repeat_contract -v` |
| AC-03 | Seluruh suite statis lulus | `python3 -m unittest discover -s tests -v` exit 0 |
| AC-04 | Annotation + potongan log job 164542736795 tercatat di DEPLOYMENT_LOG | telaah dokumen + `check_ci_status` |
| AC-05 | Perubahan di-commit lokal di branch kerja; status publish = MANUAL_HANDOFF_REQUIRED | `git log -1 --stat` (orkestrator) |

## 5. Edge Cases / Skenario Negatif

| ID | Skenario | Ekspektasi |
|----|----------|-----------|
| EC-01 | Ada developer menulis `'x'.repeat(n)` baru di `app/src` | Guard test gagal (fail-closed) dengan pesan path:line |
| EC-02 | File `DownloadCoordinatorFilenameTest.kt` dihapus/rename | Guard gagal (`Missing file`) -> mencegah regresi "hilang test" |
| EC-03 | `app/src` kosong / checkout tidak lengkap (< 20 file `.kt`) | `test_scan_has_coverage` gagal |
| EC-04 | Sandbox tanpa JDK/Android SDK | `testDebugUnitTest` tidak dijalankan lokal; wajib dicatat di log & validasi akhir di CI (tidak boleh diklaim lulus lokal) |
| EC-05 | `check_ci_status` belum bisa diakses saat PLANNING (peer devops capai max steps) | Triase tetap mencatat status PENDING + bukti annotation; tidak boleh mengarang penyebab/potongan log |

## 6. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
|--------|--------|-----------|
| `testDebugUnitTest` tidak dapat dijalankan di sandbox (tanpa JDK/Android SDK) | Bug kompilasi lain lolos lokal | Guard statis + verifikasi CI via `check_ci_status` pasca-push; catat keterbatasan di DEPLOYMENT_LOG |
| Annotation/log asli belum dibaca `check_ci_status` pada tahap ini | Kesimpulan hanya berdasar brief | Wajib T1: devops membaca annotation sebelum menutup task; catat di log (EC-05) |
| Sandbox memblokir `git push`/`gh` | PR tidak otomatis terbuka | MANUAL_HANDOFF_REQUIRED: orkestrator melakukan pre-push check lalu commit+push+PR (sub-agent dilarang push) |
| Guard statis terlalu ketat memutus suite lama | CI gagal di step lain | Guard hanya memindai `app/src/**/*.kt` dan pola `'<char>'.repeat(`; suite diverifikasi ulang `python3 -m unittest discover -s tests -v` sebelum commit |

## 7. Rencana Task & Dependensi (tanpa siklus)

| ID | Task | Pemilik | Dependensi |
|----|------|---------|-----------|
| T1 | `check_ci_status` run 53135950414 / job 164542736795 -> catat annotation + log excerpt | devops | - |
| T2 | Patch `'a'.repeat(300)` -> `"a".repeat(300)` + tulis guard `tests/test_kotlin_literal_repeat_contract.py` | devops (apply artefak PM) | T1 |
| T3 | `python3 -m unittest discover -s tests -v` + scan grep `.repeat(` | qa-tester | T2 |
| T4 | Lengkapi `DEPLOYMENT_LOG_CI_CHAR_REPEAT_FIX.md` & `QA_REPORT_CI_CHAR_REPEAT_FIX.md` (status PENDING -> PASS) | qa-tester | T3 |
| T5 | Commit lokal di branch kerja; publish/PR oleh orkestrator (MANUAL_HANDOFF_REQUIRED) | devops + orkestrator | T3 |
| T6 | `check_ci_status` ulang untuk memastikan run baru hijau; jika gagal lanjut triage playbook | devops | T5 |

Kritis: T1 -> T2 -> T3 -> {T4, T5} -> T6. Tidak ada dependensi sirkular.

## 8. Komposisi Tim (team_plan)

| Role | Count | Fokus | Provider | Model | Effort |
|------|-------|-------|----------|-------|--------|
| devops | 1 | Terapkan patch 1 baris + guard, `check_ci_status` (sebelum/sesudah), commit lokal, log CI | 9router | `ds/deepseek-v4.1-flash` | medium |
| qa-tester | 1 | Verifikasi `python3 -m unittest discover -s tests -v`, scan grep, tulis QA report & traceability | antigravity | `Gemini Neon (Low)` | low |

Rasional: perubahan CI 1 file -> jalur ringkas 1 ronde implementasi+verifikasi (hindari over-staffing; architect/backend/frontend/ui-ux/mobile/data-engineer/security-engineer = 0). devops memakai model dengan ledger terbaik (success 100%, score 87.94). qa-tester memakai model fast/low-cost antigravity (eksplorasi kandidat baru, provider split 50/50 sehingga tidak ada provider dominan > 70%; menghindari `ds/deepseek-v4-pro` reject 83–100% dan `ds/deepseek-v4.1-flash` untuk qa-tester yang error 100%).

## 9. Budget Token & Risiko per Fase

| Fase | Estimasi token | Risiko utama | Mitigasi |
|------|----------------|--------------|-----------|
| PLANNING (PM) | ~6k–9k | Read/grep berulang | Sudah scan sekali; tidak ulang baca file sama |
| IMPLEMENT (devops) | ~15k–25k | `check_ci_status` tidak tersedia / cap langkah | Batasi 1 panggilan `check_ci_status` per milestone; catat PENDING bila gagal |
| VERIFY (qa-tester) | ~10k–20k | `unittest discover` error karena guard baru | Guard diuji terisolasi dulu (`unittest tests.test_kotlin_literal_repeat_contract`) |
| PUBLISH (orkestrator) | ~3k | `git push` diblokir sandbox | MANUAL_HANDOFF_REQUIRED; human konfirmasi di sesi |
| CI CONFIRM (devops) | ~5k–10k | Run baru masih gagal (compile error lain) | Triage via `team-brain/playbooks/ci-status-triage.md`, jangan mengarang penyebab |
| **Total** | **~39k–67k** | | |

## 10. Definition of Done

- AC-01..AC-05 terpenuhi dengan bukti (grep hasil, unittest exit 0, log CI, commit hash).
- EC-01..EC-05 tercakup di laporan QA.
- Tidak ada task dengan dependensi sirkular (lihat §7).
- Status publish tercatat sebagai MANUAL_HANDOFF_REQUIRED / ditangani orkestrator (sub-agent tidak `git push`).
