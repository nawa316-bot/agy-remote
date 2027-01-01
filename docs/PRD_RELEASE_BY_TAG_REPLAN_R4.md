# PRD Addendum R4 — REPLANNING (QA_REJECTED / CODE_FAILURE lokal EXIT=1, retry=1)

**Proyek:** `agy-remote` (`proj-cbcfddd5`) | **PM:** instance=pm | **Memperbarui:** `docs/PRD_RELEASE_BY_TAG.md` v1.3.0 → **PRD efektif v1.4.0**
**Pemicu:** `[CODE_FAILURE] QA_REJECT (lokal EXIT=1, bukan karena CI_CONFIRM_PENDING semata)` — instruksi human: hapus pola fail-open gate di `.github/workflows/release.yml`.
**Addendum sebelumnya (masih berlaku):** R1 (D-01..D-08, EC-R1-*), R2 (single `outputs:` block, `needs.contracts.outputs.*`), R3 (D-R3-01 aturan bukti CI, EC-R3-*).

---

## 0. Bukti & Celah Bukti (jujur, tanpa asumsi)

| ID | Bukti | Sumber | Status |
|---|---|---|---|
| E-01 | `SUITE_TOTAL=193 PASS=190 FAIL=2 ERROR=1 SKIP=0 EXIT=1` (Python 3.14.4, PyYAML 6.0.3) | laporan QA (verbatim) | CONFIRMED |
| E-02 | FAIL#1 = `tests/test_release_r3_static_guards.py::CertPinFailClosedGuardTest::test_ec_r3_03_real_verify_step_is_fail_closed` | jawaban peer qa-tester | CONFIRMED |
| E-03 | FAIL#2 = `tests/test_release_r3_static_guards.py::MetadataCrossAssertionGuardTest::test_f03_apk_manifest_compared_to_contracts_outputs` | jawaban peer qa-tester | CONFIRMED |
| E-04 | ERROR=1 (1 test error, bukan fail) — traceback belum dilampirkan | laporan QA | **PENDING** (wajib dilampirkan DevOps/QA di ronde ini) |
| E-05 | Grep PM ke `.github/workflows/release.yml` mengembalikan NO_MATCHES untuk pola yang pasti ada (`name: `, `needs: `, `uses: `) | sesi PM ini | **EVIDENCE GAP** — nomor baris TIDAK diklaim di R4; DevOps wajib baca file & konfirmasi baris aktual sebelum edit |

**Kesimpulan:** kegagalan bersifat **lokal & deterministik** (static contract suite), bukan menunggu CI. Gate yang benar untuk ronde ini adalah `EXIT=0` pada suite, bukan `CI_CONFIRM_PENDING`.

---

## 1. Decision Log R4

| ID | Keputusan | Alasan |
|---|---|---|
| D-R4-01 | Gate ronde ini = **suite lokal EXIT=0**. Klaim CI tetap `CI_CONFIRM_PENDING` sampai orkestrator menjalankan `check_ci_status` (tool tidak tersedia di sandbox sub-agent). | ep-1ab98464, learned rule selfdev-27/37 |
| D-R4-02 | **Fail-closed mutlak** untuk gate identitas artefak: tidak ada jalur `skip`/opsional saat `vars.*` kosong. Bila kosong → `::error::` + `exit 1` sebelum job build apa pun. | ep-43c10823, E-02 |
| D-R4-03 | **Cross-assertion metadata (F-03) harus nyata di workflow**: bandingkan hasil `apksigner`/`apkanalyzer` (application_id, version_name, version_code) dengan `needs.contracts.outputs.*`; mismatch → `exit 1` dan job publish tidak boleh jalan. | E-03, R-A6 |
| D-R4-04 | **DILARANG meloloskan diri dengan mengubah/melonggarkan test.** Satu-satunya pengecualian: bug murni harness (mis. helper `_step()` melempar AssertionError sehingga dihitung ERROR) — boleh diperbaiki QA **tanpa** menurunkan kekuatan assertion, dan wajib dicatat di QA report. | Hint human: "jangan ubah test agar lulus palsu" |
| D-R4-05 | Delegasi **atomik**: 1 file produksi (`.github/workflows/release.yml`) + 1 perintah verifikasi. Tidak ada task lain di ronde ini. | learned rule selfdev-33 (hindari max autonomous steps) |
| D-R4-06 | Regression guard R2/R3 (single `outputs:` per job, `needs` unik, env parity, flag parity resolver) **tidak boleh regresi** saat patch. | ep-e20f5fc7, ep-c5685add |
| D-R4-07 | Publish tetap `MANUAL_HANDOFF_REQUIRED`; sub-agent tidak push/gh. | kebijakan git/publish |
| D-R4-08 | Architect = 0 personel ronde ini (right-sizing): scope = 1 file + verifikasi. Review kontrak dilakukan PM dari bukti QA. | learned rule proj-3afe50ff |

---

## 2. Scope Perubahan (task atomik, terurut)

| Task | Role | File | Deskripsi | Dependensi |
|---|---|---|---|---|
| T-R4-01 | devops | `.github/workflows/release.yml` | Hapus pola fail-open gate pada verifikasi cert/signer identity; ganti menjadi fail-closed (`::error::` + `exit 1`) | — |
| T-R4-02 | devops | `.github/workflows/release.yml` | Tambahkan/perbaiki cross-assertion metadata APK vs `needs.contracts.outputs.*` (application_id, version_name, version_code) | T-R4-01 |
| T-R4-03 | devops | `.github/workflows/release.yml` | Pastikan ERROR=1 (E-04) tidak berasal dari step/token yang hilang; bila berasal dari harness → eskalasi ke QA, bukan edit test diam-diam | T-R4-01, T-R4-02 |
| T-R4-04 | qa-tester | `tests/` (hanya harness bila perlu) + `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md` | Jalankan `python3 -m unittest discover -s tests -v`; laporkan SUITE_TOTAL/PASS/FAIL/ERROR/EXIT verbatim + traceback ERROR | T-R4-03 |
| T-R4-05 | pm | `docs/review/PM_FINAL_SIGNOFF_RELEASE_BY_TAG_R4.md` | Sign-off lokal hanya bila EXIT=0 dan tidak ada test dilonggarkan | T-R4-04 |

Tidak ada dependensi sirkular (T-R4-01 → 02 → 03 → 04 → 05).

---

## 3. Acceptance Criteria (objektif, dapat diuji QA)

- **AC-R4-01:** `python3 -m unittest discover -s tests -v` menghasilkan `FAIL=0`, `ERROR=0`, `EXIT=0`, dengan `SUITE_TOTAL >= 193` (tidak ada test yang dihapus/di-skip diam-diam).
- **AC-R4-02:** `grep -n "if \[ -n" .github/workflows/release.yml` tidak menampilkan gate yang membungkus langkah verifikasi cert SHA-256; jalur vars-kosong menghasilkan `::error::` + `exit 1`.
- **AC-R4-03:** Terdapat step verify yang secara eksplisit membandingkan metadata APK dengan `needs.contracts.outputs.*` dan keluar dengan `exit 1` saat mismatch (bisa dibuktikan dengan dry-run/simulasi nilai beda).
- **AC-R4-04:** `git diff --stat` ronde ini hanya menyentuh `.github/workflows/release.yml` (+ QA report). Bila `tests/` tersentuh, wajib ada justifikasi harness-only di QA report dan diff assertion kosong.
- **AC-R4-05:** Guard R2/R3 tetap hijau (single `outputs:` per job, `needs` tidak duplikat, setiap variabel run-script punya `env:`, flag resolver identik antar job).
- **AC-R4-06:** Tidak ada klaim "CI hijau" tanpa tuple (workflow, trigger, run id, job verdict) dari `check_ci_status` orkestrator; selain itu status = `CI_CONFIRM_PENDING`.

---

## 4. Edge Cases / Skenario Negatif (terukur)

| ID | Skenario | Ekspektasi terukur |
|---|---|---|
| EC-R4-01 | `vars.*` (cert SHA-256 / signer identity) belum di-provision | Workflow gagal SEBELUM build dengan `::error::` + exit 1; tidak ada artefak/release dibuat |
| EC-R4-02 | Cert SHA-256 terpasang tetapi tidak cocok dengan APK | `exit 1` di job verify; `gh release create/edit` tidak pernah dipanggil |
| EC-R4-03 | Metadata APK (application_id/version_name/version_code) ≠ `contracts.outputs` | `exit 1`; job publish dependsOn tidak jalan; pesan error menyebut field yang beda |
| EC-R4-04 | Tag push tidak sama dengan `refs/tags` yang divalidasi (regresi R1) | Guard verify-tag tetap ada dan gagal (tidak ada tag liar) |
| EC-R4-05 | Patch menambah kunci YAML ganda / variabel run-script tanpa `env:` (pola ep-e20f5fc7) | Static guard menolak; suite tetap EXIT=0 hanya bila tidak terjadi |
| EC-R4-06 | Suite dijalankan di lingkungan tanpa PyYAML (dual-mode) | Test skip eksplisit terdokumentasi, BUKAN ERROR; EXIT tetap 0 |

---

## 5. Non-Goals

- Tidak mengubah `build.yml`, kode Kotlin, atau `app/build.gradle.kts`.
- Tidak menambah fitur release baru (retry UI, rollback otomatis, dsb.).
- Tidak melakukan push/PR dari sub-agent.

---

## 6. Risiko & Mitigasi per Fase

| Fase | Risiko | Dampak | Mitigasi |
|---|---|---|---|
| Fix (devops) | Patch fail-closed membuat workflow gagal total saat vars belum di-set | Release tertahan | Terima: itu memang设计要求 (fail-closed). Dokumentasikan cara provisioning vars di `docs/devops/RELEASE_AND_ROLLBACK.md` |
| Fix (devops) | Evidence gap E-05 → edit di baris salah | Rework | Wajib baca file & kutip baris aktual sebelum edit |
| Verifikasi (qa) | ERROR=1 ternyata bug harness | Sinyal palsu | D-R4-04: harness-only fix + catatan diff assertion kosong |
| Publish | Sandbox memblokir `git push`/`gh` (exit 126) | Release tidak terbit otomatis | `MANUAL_HANDOFF_REQUIRED`; orkestrator yang push + PR |
| Budget | Kuota Antigravity rendah (Gemini disabled, Claude weekly 58%) | BLOCKED_QUOTA | Seluruh role ke 9router (DeepSeek/OpenRouter masih bersisa) |
| Retry loop | Retry > 1 tanpa delta artefak | Token terbuang | Setelah ronde R4 ini: bila masih EXIT≠0, hentikan fitur, jalankan self-improvement plan (SOP-B2) |

---

## 7. Team Plan v1.4.0 (right-sized)

| Role | Count | Fokus | Provider/Model | Effort |
|---|---|---|---|---|
| devops | 1 | T-R4-01..T-R4-03 pada `release.yml` (fail-closed cert gate + cross-assertion metadata) | 9router / `openrouter/deepseek/deepseek-v4.1-flash-1214` | medium |
| qa-tester | 1 | T-R4-04: suite penuh + laporan verbatim + QA report R4 | 9router / `openrouter/moonshotai/kimi-k3.2-flash` | medium |
| architect | 0 | — (review kontrak diambil PM dari bukti QA) | — | — |
| backend/frontend/ui-ux/mobile/data-engineer | 0 | Tidak relevan dengan scope CI/workflow | — | — |

---

## 8. Budget Token per Fase (estimasi)

| Fase | Estimasi | Catatan |
|---|---|---|
| R4 planning (PM, artefak ini) | ~90k | 1 artefak + 1 edit_file header |
| Fix (devops, 1 file + 1 verifikasi) | ~350k | model flash, effort medium |
| Verifikasi (qa-tester) | ~200k | 1 run suite + 1 laporan |
| Sign-off (PM) | ~40k | ringkas |
| **Total** | **~680k** | vs anggaran adaptif ~1.188M → margin ~43% |

---

## 9. Definition of Done R4

1. AC-R4-01..AC-R4-06 terpenuhi dan dibuktikan (bukan diklaim).
2. QA report `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md` memuat angka suite verbatim + traceback ERROR teratasi.
3. Tidak ada test yang dihapus/dilonggarkan; diff `tests/` (bila ada) harness-only.
4. Status publish = `MANUAL_HANDOFF_REQUIRED` dengan SHA lokal + file berubah + exit test.
5. Sign-off PM hanya setelah EXIT=0; setelah itu freeze perubahan scope.
