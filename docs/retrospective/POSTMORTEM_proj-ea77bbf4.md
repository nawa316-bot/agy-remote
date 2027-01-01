# Post-Mortem & Retrospective — proj-ea77bbf4 (CI blocker: `Unresolved reference 'repeat'` pada Char literal)

**Role:** knowledge-curator (instance=knowledge-curator)
**Milestone:** CI Fix — `DownloadCoordinatorFilenameTest.kt:31` (`'a'.repeat(300)` -> `"a".repeat(300)`)
**Status:** CLOSED_LOCAL — `CI_CONFIRM_PENDING` (run baru pasca-push belum terbaca; `check_ci_status` tidak tersedia di sandbox sub-agent)
**Klasifikasi insiden:** **Major (CI blocker, 0 data loss)** — job `JVM Unit Tests` gagal di `compileDebugUnitTestKotlin` sehingga seluruh suite unit/lint/assemble tertahan.

---

## 1. Fakta & Bukti

| Item | Nilai |
|---|---|
| GitHub Actions run | `53135950414` |
| Job gagal | `JVM Unit Tests` (`164542736795`) |
| Head commit | `main @ d63f65d8` |
| Step gagal | `Run debug unit tests` — task `compileDebugUnitTestKotlin` |
| Annotation | `app/src/test/java/com/agy/remote/files/DownloadCoordinatorFilenameTest.kt:31:87 Unresolved reference 'repeat'.` |
| Step sebelumnya | `Set up Android SDK 35`, `Validate Gradle wrapper` (ter-guard), `Setup Gradle` = **SUCCESS** |
| Baris bermasalah | `val result = DownloadCoordinator.sanitizeFilename("attachment; filename=${'a'.repeat(300)}.txt", null)` |
| Root cause | literal `'a'` bertipe `Char` tidak memiliki `repeat(Int)`; hanya `CharSequence`/`String` |
| Perbaikan | baris 31–32 -> `"a".repeat(300)` (commit `a346092`) |
| Scan `app/src` | 4 kemunculan `.repeat(` — semuanya String literal (`"a".repeat(150)`, `"a".repeat(Bookmark.MAX_URL_LENGTH)`, `"あ".repeat(Snippet.MAX_TEXT_LENGTH)`, `"a".repeat(300)`); 0 Char literal |
| Guard baru | `tests/test_kotlin_literal_repeat_contract.py` — regex `CHAR_REPEAT` (mencocokkan literal Char beserta bentuk escape diikuti `.repeat(`), scan `app/src/**/*.kt`, coverage >= 20 file, negative test EC-01..EC-03 fail-closed |
| Verifikasi lokal | `python3 -m unittest discover -s tests -v` -> `Ran 136 tests` **OK** (exit 0); guard terisolasi 7 tests OK |
| Tidak dapat dijalankan lokal | `testDebugUnitTest` / `compileDebugUnitTestKotlin` (sandbox tanpa JDK/Android SDK) |
| Commit / PR | fix `a346092`; HEAD branch kerja `ce79b95`; branch `feat/agy-remote-ea77bbf4`; PR https://github.com/nawa316-bot/agy-remote/pull/5 |
| Status CI pasca-push | **`CI_CONFIRM_PENDING`** (orkestrator punya akses `check_ci_status`; sandbox devops/qa/curator tidak) |

## 2. Metrik Proyek (milestone ini)

| Metrik | Nilai | Catatan |
|---|---|---|
| Task selesai | 1 insiden CI (1 baris fix + 1 guard + laporan) | scope kecil |
| Retry | 0 (retry count tugas ini) | 1 siklus replanning PRD v1.2.0 |
| `qa_reject_rate` | 1/2 iterasi awal (REJECTED -> APPROVED_LOCAL) | 0 Critical/Major terbuka |
| `avg_retry_per_task` | ~1 | satu ronde fix + verifikasi |
| Jumlah test suite | 136 (7 guard baru) | exit 0 |
| Tokens proyek | 1,870,561 (devops 839,606; pm 496,837; architect 304,805; qa-tester 229,313) | ~1,87M token untuk 1 baris kode uji = biaya koordinasi tinggi |
| Seri kejadian | 3 blocker CI berurutan di repo sama: Node 24 action (ep-88333d24) -> wrapper-validation guard (ep-ee164778, ep-b2627d0a) -> Char literal repeat (ep-a8ec7d5c, ep-ea5d399d) | **pola >= 3x** |

## 3. Analisis Akar Masalah (5 Whys)

1. **Apa yang gagal?** `compileDebugUnitTestKotlin`: `Unresolved reference 'repeat'` pada `DownloadCoordinatorFilenameTest.kt:31`.
2. **Mengapa?** Resolver `'a'` bertipe `Char`; Kotlin `Char` tidak punya `repeat(Int)`.
3. **Mengapa lolos ke CI?** Tidak ada kompilasi lokal (sandbox tanpa JDK/Android SDK); satu-satunya jalur kompilasi adalah GitHub Actions.
4. **Mengapa tidak dicegah sebelum CI?** Review manual tidak menangkap beda kutip tunggal vs ganda; belum ada static guard untuk pola receiver literal Char.
5. **Mengapa belum ada guard?** Belum ada aturan SOP yang mewajibkan static contract guard Python stdlib untuk bug kompilasi yang dapat dideteksi statis.

**Titik pencegahan paling awal:** tahap Coding/QA — static contract guard (sekarang ada, `tests/test_kotlin_literal_repeat_contract.py`).

## 4. Analisis Proses (bukan hanya kode)

- PRD awal menuntut tool `check_ci_status` pada sub-agent pelaksana, padahal tool itu tidak terdaftar di sandbox sub-agent -> 1 siklus QA_REJECTED + replanning (PRD v1.2.0).
- Tidak ada klaim hijau tanpa bukti: status `CI_CONFIRM_PENDING` dipakai eksplisit (EC-05/EC-06), eskalasi ke orkestrator yang punya akses CI.
- Biaya koordinasi ~1,87M token untuk perbaikan 1 baris -> sinyal penuaan ronde PM->Architect->DevOps->QA untuk perubahan kecil.
- Deduplikasi: ada **2 entri episodic duplikat** untuk insiden ini (`ep-a8ec7d5c`, `ep-ea5d399d`) -> usul merge/arsip salah satu.

## 5. Klasifikasi Pelajaran

| Kategori | Isi | Rute |
|---|---|---|
| **Episodic only** | run `53135950414` / job `164542736795` / `d63f65d8`; baris 31 -> 32; guard baru 7 tests | `episodic_memories` (merge `ep-a8ec7d5c` + `ep-ea5d399d` -> 1 entri) |
| **Playbook / Role update (pola >= 2x)** | (a) Bug kompilasi Kotlin yang dapat di-scan statis (mis. `'x'.repeat(`) WAJIB disertai static contract guard Python stdlib fail-closed (scan `app/src/**/*.kt`, coverage >= 20 file, negative test EC) sebelum commit; (b) bila `check_ci_status` tidak tersedia di sandbox, pakai status `CI_CONFIRM_PENDING` + eskalasi ke orkestrator, dilarang mengklaim hijau tanpa run id baru; (c) delegasi perbaikan 1 file = instruksi atomik (1 file + 1 verifikasi) agar tidak kehabisan max autonomous steps | PR ke `team-brain/playbooks/static-contract-testing.md`, `team-brain/roles/qa-tester.md`, `team-brain/roles/devops.md` (**MENUNGGU_APPROVAL_HUMAN**) |
| **Template update** | Tidak ada | - |

## 6. Usulan PR ke `team-brain/` (menunggu approval human/architect)

1. `playbooks/static-contract-testing.md` — bagian baru "Kotlin literal-receiver guard": daftar pola berbahaya (literal Char tunggal, bentuk escape newline/unicode, digit/hex), kewajiban regex self-check (sampel negatif & positif), coverage threshold (>= 20 file `.kt`), dan negative test fail-closed agar guard terbukti gagal saat regresi diperkenalkan.
2. `roles/qa-tester.md` — verifikasi guard baru + skenario negatif; wajib `CI_CONFIRM_PENDING` bila tool CI tidak tersedia.
3. `roles/devops.md` — baca annotation run/job terbaru (atau terima bukti orkestrator) sebelum menyimpulkan error; catat keterbatasan tool sebagai EC, bukan asumsi hijau.
4. `roles/pm.md` — PRD wajib menyebut sumber bukti CI yang tersedia bagi role pelaksana (sudah diterapkan pada v1.2.0).

Batas ukuran: setiap perubahan <= 40 baris (di bawah batas 200 baris per file SOP).

## 7. Rule Impact Tracking (sebelum vs sesudah)

- **Sebelum:** 3 blocker CI berurutan (Node 24 -> wrapper-validation -> Char literal); tiap siklus butuh ronde PM->Architect->DevOps->QA; total ~1,87M token untuk 1 baris.
- **Sesudah (harapan, menunggu validasi):** guard `test_no_char_literal_repeat_in_kotlin_sources` menangkap regresi lewat `python3 -m unittest discover -s tests` (detik, tanpa Gradle) sehingga `avg_retry_per_task` & escalation turun. Pengukuran: `tim-dev --selfdev-impact` / `/selfdev-impact` di TUI setelah aturan diterima; baseline retry/escalation = seri 3 blocker di atas.

## 8. Handoff & Tindak Lanjut

- Publish: **MANUAL_HANDOFF_REQUIRED** ditangani orkestrator (sudah: commit `ce79b95`, pushed `feat/agy-remote-ea77bbf4`, PR #5). Sub-agent tidak melakukan `git push`/`force`.
- **Gate penutupan CI:** workflow run id BARU pasca-push (head = SHA fix) + job `JVM Unit Tests` + step `Run debug unit tests` = **SUCCESS** -> catat di `docs/devops/DEPLOYMENT_LOG_CI_CHAR_REPEAT_FIX.md` dan `docs/qa/QA_REPORT_CI_CHAR_REPEAT_FIX.md`.
- Bila run baru masih gagal -> lanjut triage `team-brain/playbooks/ci-status-triage.md`.
- **Menunggu human/architect:** approval PR usulan SOP (§6) + deduplikasi episodic (§4).
