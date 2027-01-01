# PRD — CI Fix: Unresolved reference `repeat` pada Char Literal (proj-ea77bbf4)

**Versi:** 1.2.0 (REPLANNING setelah QA_REJECTED: tool `check_ci_status` TIDAK tersedia di sandbox sub-agent)
**Pemilik:** PM (instance=pm)
**Status:** APPROVED_LOCAL (v1.2.0) — PM sign-off lokal diberikan; publish `MANUAL_HANDOFF_REQUIRED`; konfirmasi CI pasca-push `CI_CONFIRM_PENDING` (lihat `docs/review/PM_FINAL_SIGNOFF_CI_CHAR_REPEAT_FIX.md`)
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
- AC-04: Bukti CI run/job sumber (annotation + potongan log dari brief) tercatat di `docs/devops/DEPLOYMENT_LOG_CI_CHAR_REPEAT_FIX.md`. Pemanggilan `check_ci_status` (termasuk setelah push) dimiliki **orkestrator** karena tool tidak tersedia di sandbox sub-agent; sampai buktinya masuk, status run baru ditulis `PENDING` dan bukan alasan QA reject.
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
| AC-04 | Bukti CI job 164542736795 tercatat di DEPLOYMENT_LOG **beserta `EVIDENCE_SOURCE`** (brief human/orkestrator atau keluaran `/ci`); sub-agent TIDAK ditugasi memanggil tool yang tidak terdaftar di sandbox-nya | telaah dokumen + pencocokan sumber bukti |
| AC-05 | Perubahan di-commit lokal di branch kerja; status publish = MANUAL_HANDOFF_REQUIRED | `git log -1 --stat` (orkestrator) |

## 5. Edge Cases / Skenario Negatif

| ID | Skenario | Ekspektasi |
|----|----------|-----------|
| EC-01 | Ada developer menulis `'x'.repeat(n)` baru di `app/src` | Guard test gagal (fail-closed) dengan pesan path:line |
| EC-02 | File `DownloadCoordinatorFilenameTest.kt` dihapus/rename | Guard gagal (`Missing file`) -> mencegah regresi "hilang test" |
| EC-03 | `app/src` kosong / checkout tidak lengkap (< 20 file `.kt`) | `test_scan_has_coverage` gagal |
| EC-04 | Sandbox tanpa JDK/Android SDK | `testDebugUnitTest` tidak dijalankan lokal; wajib dicatat di log & validasi akhir di CI (tidak boleh diklaim lulus lokal) |
| EC-05 | Tool `check_ci_status` tidak terdaftar pada sandbox sub-agent (devops/qa-tester/mobile) — terbukti pada QA_REJECTED | Triage memakai bukti resmi dari brief human/orkestrator atau `/ci`/`tim-dev --ci-status`; catat `EVIDENCE_SOURCE=human_brief|orchestrator_ui`; DILARANG mengarang annotation/log |
| EC-06 | Konfirmasi CI pasca-push belum/tidak tersedia | Status ditandai `CI_CONFIRM_PENDING` (tidak boleh diklaim hijau); keputusan akhir via orkestrator/human (`/ci`) |

## 6. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
|--------|--------|-----------|
| `testDebugUnitTest` tidak dapat dijalankan di sandbox (tanpa JDK/Android SDK) | Bug kompilasi lain lolos lokal | Guard statis dijalankan lokal + konfirmasi run CI pasca-push dilakukan orkestrator/human (`/ci`, `--ci-status`), BUKAN sub-agent; catat keterbatasan di DEPLOYMENT_LOG |
| Tool `check_ci_status` tidak diekspos ke sandbox sub-agent (terbukti pada QA_REJECTED) | Triage CI terblokir atau memicu klaim tanpa bukti | Keputusan replanning (§11): bukti CI dari brief human/orkestrator atau `/ci`; status `CI_CONFIRM_PENDING` bila belum ada (EC-05/EC-06); eskalasi tooling ke human |
| Sandbox memblokir `git push`/`gh` | PR tidak otomatis terbuka | MANUAL_HANDOFF_REQUIRED: orkestrator melakukan pre-push check lalu commit+push+PR (sub-agent dilarang push) |
| Guard statis terlalu ketat memutus suite lama | CI gagal di step lain | Guard hanya memindai `app/src/**/*.kt` dan pola `'<char>'.repeat(`; suite diverifikasi ulang `python3 -m unittest discover -s tests -v` sebelum commit |

## 7. Rencana Task & Dependensi (tanpa siklus)

| ID | Task | Pemilik | Dependensi |
|----|------|---------|-----------|
| T1 | Kumpulkan bukti CI run 53135950414 / job 164542736795 dari sumber yang TERSEDIA (brief human/orkestrator, `/ci`) lalu catat di DEPLOYMENT_LOG + `EVIDENCE_SOURCE` | devops | - |
| T2 | Patch `'a'.repeat(300)` -> `"a".repeat(300)` + tulis guard `tests/test_kotlin_literal_repeat_contract.py` | devops (apply artefak PM) | T1 |
| T3 | `python3 -m unittest discover -s tests -v` + scan grep `.repeat(` | qa-tester | T2 |
| T4 | Lengkapi `DEPLOYMENT_LOG_CI_CHAR_REPEAT_FIX.md` & `QA_REPORT_CI_CHAR_REPEAT_FIX.md` (status PENDING -> PASS) | qa-tester | T3 |
| T5 | Commit lokal di branch kerja; publish/PR oleh orkestrator (MANUAL_HANDOFF_REQUIRED) | devops + orkestrator | T3 |
| T6 | Konfirmasi run baru hijau via orkestrator/human (`/ci` atau `--ci-status`), bukan dari sandbox sub-agent; jika merah buka ronde triage `ci-status-triage.md` | orkestrator/human (PM menerima bukti) | T5 |

Kritis: T1 -> T2 -> T3 -> {T4, T5} -> T6. Tidak ada dependensi sirkular.

## 8. Komposisi Tim (team_plan)

| Role | Count | Fokus | Provider | Model | Effort |
|------|-------|-------|----------|-------|--------|
| devops | 1 | Terapkan patch 1 baris + guard statis, catat bukti CI dari brief/`/ci` (BUKAN `check_ci_status`), commit lokal, DEPLOYMENT_LOG | 9router | `ds/deepseek-v4.1-flash` | medium |
| qa-tester | 1 | Verifikasi `python3 -m unittest discover -s tests -v`, scan grep, tulis QA report & traceability | antigravity | `Gemini Neon (Low)` | low |

Rasional: perubahan CI 1 file -> jalur ringkas 1 ronde implementasi+verifikasi (hindari over-staffing; architect/backend/frontend/ui-ux/mobile/data-engineer/security-engineer = 0). devops memakai model dengan ledger terbaik (success 100%, score 87.94). qa-tester memakai model fast/low-cost antigravity (eksplorasi kandidat baru, provider split 50/50 sehingga tidak ada provider dominan > 70%; menghindari `ds/deepseek-v4-pro` reject 83–100% dan `ds/deepseek-v4.1-flash` untuk qa-tester yang error 100%).

## 9. Budget Token & Risiko per Fase

| Fase | Estimasi token | Risiko utama | Mitigasi |
|------|----------------|--------------|-----------|
| PLANNING (PM) | ~6k–9k | Read/grep berulang | Sudah scan sekali; tidak ulang baca file sama |
| REPLANNING (PM, QA_REJECTED) | ~4k–6k | Mengulang rencana awal tanpa koreksi | Hanya 1 file PRD direvisi terarah (edit_file), keputusan dicatat di §11 |
| IMPLEMENT (devops) | ~10k–18k | Tool CI tidak ada di sandbox / cap langkah | Tidak ada lagi penugasan panggilan tool CI ke sub-agent; pakai bukti brief/`/ci` + `CI_CONFIRM_PENDING` |
| VERIFY (qa-tester) | ~10k–20k | `unittest discover` error karena guard baru | Guard diuji terisolasi dulu (`unittest tests.test_kotlin_literal_repeat_contract`) |
| PUBLISH (orkestrator) | ~3k | `git push` diblokir sandbox | MANUAL_HANDOFF_REQUIRED; human konfirmasi di sesi |
| CI CONFIRM (orkestrator/human) | ~2k–5k (di luar sandbox sub-agent) | Run baru masih gagal (compile error lain) | Konfirmasi via `/ci`; bila merah, buka ronde triage baru berbasis log resmi (jangan mengarang penyebab) |
| **Total** | **~35k–61k** | | |

## 10. Definition of Done

- AC-01..AC-05 terpenuhi dengan bukti (grep hasil, unittest exit 0, log CI, commit hash).
- EC-01..EC-05 tercakup di laporan QA.
- Tidak ada task dengan dependensi sirkular (lihat §7).
- Status publish tercatat sebagai MANUAL_HANDOFF_REQUIRED / ditangani orkestrator (sub-agent tidak `git push`).
- Tidak ada task sub-agent yang bergantung pada tool yang tidak terdaftar di sandbox-nya (§11 D-01..D-05).

---

## 11. Replanning Log (v1.1.0 -> v1.2.0) — QA_REJECTED

**Trigger:** QA_REJECTED `[CODE_FAILURE]` — "Tool `check_ci_status` tidak terdaftar pada sandbox role qa-tester (sub-agent)". QA tidak dapat memverifikasi AC-04 karena rencana menugaskan panggilan tool tersebut ke sub-agent (devops/qa-tester). Plan v1.1.0 mengasumsikan ketersediaan tool yang TIDAK ADA di sandbox -> rencana tidak dapat dieksekusi.

**Keputusan yang direvisi (bukan pengulangan rencana awal):**

| ID | Keputusan v1.1.0 (dibatalkan) | Keputusan v1.2.0 |
|----|-------------------------------|------------------|
| D-01 | T1: devops memanggil `check_ci_status` | T1: devops mengumpulkan bukti CI dari sumber yang tersedia (brief human/orkestrator, `/ci`) + mencatat `EVIDENCE_SOURCE` |
| D-02 | AC-04: "wajib `check_ci_status`" | AC-04: wajib ada bukti CI + sumber bukti; tidak ada kewajiban tool pada sub-agent |
| D-03 | T6: devops memanggil `check_ci_status` ulang | T6: pemilik dipindah ke orkestrator/human (`/ci`, `--ci-status`); PM menerima bukti |
| D-04 | Tanpa bukti CI, task boleh ditutup | Status wajib `CI_CONFIRM_PENDING`; DILARANG klaim hijau tanpa bukti (EC-06) |
| D-05 | — | Scope kode TIDAK berubah: patch `"a".repeat(300)` sudah diterapkan (baris 32) dan `grep "'.repeat(" app/src` = NO_MATCHES; guard `tests/test_kotlin_literal_repeat_contract.py` tetap dipakai |

**Dampak budget:** ~39k–67k -> ~35k–61k (penurunan di IMPLEMENT & CI CONFIRM karena tidak ada lagi panggilan tool CI dari sub-agent; ditambah ~4k–6k untuk ronde REPLANNING ini).

**Eskalasi tooling (butuh keputusan human, tidak memblokir perbaikan kode):**
1. Ekspos tool read-only `check_ci_status` ke sandbox `devops` dan `qa-tester`, ATAU
2. Orkestrator menyuntikkan ringkasan CI (run id, job, status, annotation, log excerpt, exit code) ke dalam prompt sub-agent saat task bertopik CI.

Sampai salah satu tersedia, seluruh task triase CI wajib memakai bukti dari orkestrator/human dan mencatat `EVIDENCE_SOURCE`.

**Verifikasi tanpa siklus:** T1 -> T2 -> T3 -> {T4, T5} -> T6; unit test tetap dapat diverifikasi lokal (`python3 -m unittest discover -s tests -v`), `testDebugUnitTest` tetap hanya di CI (EC-04).
