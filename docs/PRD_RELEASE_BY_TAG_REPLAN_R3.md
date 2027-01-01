# PRD Addendum R3 — REPLANNING (QA_REJECTED / CODE_FAILURE, retry=0) — Release APK Lengkap Berdasarkan Tag

**Proyek:** `agy-remote` (`proj-cbcfddd5`) | **PM:** instance=pm
**Memperbarui:** `docs/PRD_RELEASE_BY_TAG.md` v1.2.0 → **PRD efektif v1.3.0**
**Pemicu:** Feedback QA/orkestrator: *"(1) Jangan menyamakan run Android CI Build #14 (<n>, trigger branch) dengan verifikasi release.yml"* — CLAIM PARITY/CI EVIDENCE MISMATCH.
**Addendum sebelumnya:** `docs/PRD_RELEASE_BY_TAG_REPLAN_R1.md` (D-01..D-08, EC-R1-*), `docs/PRD_RELEASE_BY_TAG_REPLAN_R2.md` (single `outputs:` block, `needs.contracts.outputs.*`) — tetap berlaku.

---

## 0. Koreksi Bukti CI (DECISION D-R3-01) — WAJIB DIIKUTI SEMUA ROLE

| Item | Nilai terverifikasi (tools `check_ci_status`, sesi ini) |
|---|---|
| Run yang ada | **Run #14 / id 53159915088**, workflow **`Android CI Build`** (`.github/workflows/build.yml`), event **push branch** `feat/agy-remote-cbcfddd5` @ `3629325b8104`, status completed/success |
| Job hijau | `Static Contract Suite` 164617891422, `JVM Unit Tests` 164617969974, `Android Lint (NewApi Guard)` 164618449837, `Assemble Debug APK` 164619114764 |
| Workflow target fitur ini | **`.github/workflows/release.yml`** — TIDAK dijalankan oleh event push branch (triggernya `push: tags: v[0-9]+.[0-9]+.[0-9]+` + `workflow_dispatch`) |
| Kesimpulan | Run #14 **BUKAN** bukti verifikasi rilis. Ia hanya membuktikan baseline build/lint/unit-test/static-suite tetap hijau. |

**Aturan penulisan bukti (mengikat):**
1. Setiap klaim "hijau" wajib menyebut **(workflow, event/trigger, run id, konklusi job)**. Menyebut satu run lintas workflow = temuan Major.
2. Selama belum ada run ber-workflow `release.yml`, status verifikasi rilis **WAJIB** ditulis `CI_CONFIRM_PENDING` dengan sumber bukti pengganti: verifikasi statis (baca baris + static contract suite) apa adanya, termasuk `exit=`/`PASS`/`FAIL`/`ERROR` mentah.
3. Pelunasan `CI_CONFIRM_PENDING` hanya oleh **orkestrator** (atau role yang benar-benar memiliki tool `check_ci_status` di sandbox-nya) setelah ada run `release.yml` ber-event **push tag** `vM.m.p` atau **workflow_dispatch**, dengan run id + verdict semua job yang dicatat. (Selaras learned rule selfdev-28/selfdev-33: jangan tugaskan panggilan tool CI ke role yang sandbox-nya tidak punya tool tsb.)
4. Dilarang menyimpulkan kegagalan/keberhasilan `release.yml` tanpa annotation/log dari `check_ci_status` (playbook `ci-status-triage.md`).

---

## 1. Temuan Architect R3 yang Wajib Ditutup (mengikat)

| ID | Temuan (sumber: `docs/review/ARCHITECT_REVIEW_RELEASE_BY_TAG_R3_FINAL.md` + `docs/review/REVIEW_FINDINGS.md`) | Acceptance Criteria | Pemilik |
|---|---|---|---|
| **F-01** | Cert SHA-256 pin **fail-open**: `release.yml` L308 + L355-L356 meng-skip gate saat `vars.*` kosong | Gate verifikasi identitas signer **fail-closed**: jika var kosong atau mismatch → step/ job `verify-metadata` **exit non-zero**. Bila mode bootstrap benar-benar diperlukan: wajib (a) `::warning::` annotation, (b) pengecualian resmi + tanggal kedaluwarsa di `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`, (c) static contract test yang mengunci keberadaan gate (lihat ep-43c10823). | devops (+ architect review) |
| **F-02** | Release notes tanpa `Version Code`, `version_code_source`, `SHA-256` APK | `generate_release_notes.py` menerima & memancarkan field: `Version Code` (int), `version_code_source` (`VERSION_CODE_SOURCE_RESERVED` / `VERSION_CODE_SOURCE_ALLOCATED`), `SHA-256` (hex 64) APK yang di-upload; bagian *Highlight* tetap ≤400 karakter pertama. Fungsi tetap pure-stdlib & deterministik (tanpa jam/acak). | devops |
| **F-03** | Tidak ada assertion silang metadata artefak vs `outputs` job `contracts` | Job `verify-metadata` wajib mem-assert `application_id` + `version_code` dari APK (mis. `aapt dump badging`/fallback grep teruji) == `needs.contracts.outputs.application_id` / `.version_code`; mismatch → exit non-zero + annotation `::error::`. | devops |
| **R-A6 (ep-c5685add)** | Resolver dipanggil dari beberapa job dengan flag berbeda (risiko fail-closed hanya di gerbang verifikasi) | **Flag parity**: seluruh invokasi `.github/scripts/resolve_release.py` di `release.yml` (dan `build.yml` bila ada) memakai himpunan flag identik (khususnya `--auto-allocate`), dikunci static contract test yang memindai semua invokasi. | devops + qa-tester |

---

## 2. Acceptance Criteria Inti Fitur (tidak berubah, dipertajam)

- **AC-R-01** Push tag `vM.m.p` memicu `release.yml` end-to-end: resolve/validasi versi fail-closed → build release APK signed → verify metadata (F-01/F-03) → generate notes (F-02) → publish idempoten berbasis `--notes-file` dengan `gh release view` (edit/upload `--clobber`) atau `gh release create --verify-tag`.
- **AC-R-02** Semua checkout yang relevan mengunci `refs/tags/<tag>` **dan** `fetch-depth: 0` untuk changelog (D-01).
- **AC-R-03** `gh release create` tidak boleh membuat tag liar: `--verify-tag` wajib (D-02).
- **AC-R-04** `workflow_dispatch` tersedia untuk retry tanpa membuat tag baru; job publish idempoten.
- **AC-R-05** Alokasi versionCode: reserved-first (`release-versions.json`), kolis => fail-closed; sumber alokasi diekspos (`VERSION_CODE_SOURCE_*`) dan tercetak di notes (F-02).
- **AC-R-06** Semua variabel shell di step `run:` dideklarasikan via `env:` pada step yang sama; tidak ada duplicate YAML key; tidak ada referensi `steps.resolve.outputs.*` (dipakai `needs.contracts.outputs.*`).
- **AC-R-07** Laporan QA menulis **EXIT/PASS/FAIL/ERROR mentah** dari full-suite (bukan klaim `36/36 PASS` tanpa `exit=0` — ep-495ddf2b).
- **AC-R-08** Status verifikasi rilis memakai aturan D-R3-01 (run #14 ≠ bukti `release.yml`; `CI_CONFIRM_PENDING` bila belum ada run `release.yml`).

---

## 3. Edge Cases / Skenario Negatif Terukur (EC-R3-01..EC-R3-10)

| ID | Skenario | Ekspektasi terukur |
|---|---|---|
| EC-R3-01 | Laporan/PR mengklaim release hijau sambil mengutip run **#14 `Android CI Build`** | **FAIL** — mismatch workflow; wajib run `release.yml` + run id |
| EC-R3-02 | Belum ada run `release.yml` sama sekali | Status **`CI_CONFIRM_PENDING`** tertulis + sumber bukti pengganti (statis) + rencana pelunasan oleh orkestrator |
| EC-R3-03 | `vars.<CERT_SHA256>` kosong saat `verify-metadata` | **exit != 0** + `::error::` (fail-closed), ATAU pengecualian terdokumentasi (warning + ADR bertanggal + static test) |
| EC-R3-04 | Cert SHA-256 APK ≠ pin | **exit != 0**; tidak ada upload/publish aset |
| EC-R3-05 | Static contract test dihapus/dilemahkan | Test suite **FAIL** (gate pin + flag parity + metadata notes terkunci) |
| EC-R3-06 | Notes kurang salah satu dari `Version Code` / `version_code_source` / `SHA-256` | Test **FAIL** (grep assert field wajib) |
| EC-R3-07 | Alokasi otomatis dipakai (bukan reserved) | Notes memuat `VERSION_CODE_SOURCE_ALLOCATED` + prefix peringatan; reserved dimenangkan lebih dulu |
| EC-R3-08 | `application_id`/`version_code` APK ≠ `needs.contracts.outputs.*` | `verify-metadata` **exit != 0** + `::error::` |
| EC-R3-09 | Salah satu invokasi `resolve_release.py` tanpa `--auto-allocate` (flag parity R-A6) | Static test **FAIL** (himpunan flag harus identik) |
| EC-R3-10 | Tag sudah dipakai / versionCode kolis / tag tidak cocok pola `vM.m.p` | Resolver **fail-closed** sebelum build; log menyebut alasan; tidak ada tag liar dibuat |

---

## 4. Rencana Task Terurut (DAG, tanpa dependensi sirkular)

1. **T-R3-01** (devops): patch `release.yml` F-01 (fail-closed cert pin) + F-03 (cross-assertion metadata) — prasyarat: tidak ada.
2. **T-R3-02** (devops): patch `.github/scripts/generate_release_notes.py` F-02 (`Version Code`, `version_code_source`, `SHA-256`, Highlight ≤400) — prasyarat: T-R3-01 (agar nilai input tersedia di job).
3. **T-R3-03** (devops): samakan himpunan flag semua invokasi `resolve_release.py` (R-A6) — prasyarat: T-R3-01.
4. **T-R3-04** (qa-tester): tambah/ perbarui static contract test (gate cert pin, field notes, cross-assertion, flag parity) di `tests/test_release_r2_static_guards.py`/`test_release_by_tag_contract.py`; jalankan `tests/suite_report.py` dan laporkan exit mentah — prasyarat: T-R3-01..T-R3-03.
5. **T-R3-05** (architect): review penutupan F-01/F-02/F-03 + paritas simbol ADR↔kode — prasyarat: T-R3-01..T-R3-04.
6. **T-R3-06** (pm): perbarui status PRD + catat `CI_CONFIRM_PENDING`/`MANUAL_HANDOFF_REQUIRED`; Gate #2 tetap ditahan — prasyarat: T-R3-05.
7. **T-R3-07** (orkestrator, di luar sandbox sub-agent): push tag uji `vM.m.p` atau `workflow_dispatch` → `check_ci_status` → pelunasan `CI_CONFIRM_PENDING` — prasyarat: T-R3-06.

Jalur kritis: T-R3-01 → T-R3-02/T-R3-03 → T-R3-04 → T-R3-05 → T-R3-06 → T-R3-07. Tidak ada edge balik.

---

## 5. team_plan v1.3.0 (right-sized, 3 role)

| Role | Count | Fokus | Provider / Model | Effort |
|---|---|---|---|---|
| devops | 1 | Patch atomik `release.yml` (F-01, F-03, R-A6) + `generate_release_notes.py` (F-02); commit lokal; tulis `DEPLOYMENT_LOG_RELEASE_BY_TAG_R4.md` | 9router / `openrouter/deepseek/deepseek-v4.1-flash-1214` | medium |
| qa-tester | 1 | Static contract test baru + full-suite `tests/suite_report.py`, laporkan EXIT/PASS/FAIL/ERROR mentah; tegakkan D-R3-01 pada laporan | 9router / `openrouter/moonshotai/kimi-k3.2-flash` | medium |
| architect | 1 | Review penutupan F-01/F-02/F-03 + ADR-to-code parity; verdict eksplisit; tidak ada perubahan kode | 9router / `openrouter/anthropic/claude-sonnet-5.6` | medium |

Rasional: scope murni workflow + skrip stdlib + test statis ⇒ **tidak** mengaktifkan frontend/ui-ux/backend/mobile/data-engineer. QA diberi sumber bukti yang benar-benar tersedia di sandbox-nya (tests + artefak statis), bukan `check_ci_status` (selfdev-28/selfdev-33). Devops memakai model flash murah (skor 67.29, avg 25k token); architect memakai model deep-reasoning untuk gate keamanan fail-closed; seluruh slot di 9router agar tidak menambah tekanan kuota Antigravity yang sedang rendah.

---

## 6. Budget Token & Risiko per Fase

| Fase | Pelaku | Estimasi token | Risiko utama | Mitigasi |
|---|---|---|---|---|
| Patch workflow & notes | devops | ~180k | Patch YAML menyisipkan `outputs:`/variabel tanpa `env:` (ep-e20f5fc7) | Baca ulang job utuh sebelum handoff; static test duplicate-key + env-variable |
| Static test + full-suite | qa-tester | ~150k | Klaim hijau tanpa `exit=0` (ep-495ddf2b) | Laporkan output mentah; parser dual-mode (PyYAML + stdlib) |
| Review | architect | ~120k | Review parsial (hanya 1 file) | Review wajib menyebut baris bukti per temuan |
| Sign-off & handoff | pm | ~40k | Klaim CI hijau lintas workflow (insiden R3 ini) | Aturan D-R3-01 mengikat semua laporan |
| Verifikasi CI rilis | orkestrator | di luar anggaran role | Belum ada run `release.yml`; butuh push tag / dispatch | `CI_CONFIRM_PENDING` + rencana pelunasan T-R3-07 |
| **Total** | | **~490k** (di bawah panduan ~925k) | | |

Risiko terbuka yang dicatat di PRD:
- **R-R3-A:** Verifikasi end-to-end `release.yml` bergantung pada kemampuan publish/tag di luar sandbox sub-agent (`git push` diblokir, exit 126). Status: `MANUAL_HANDOFF_REQUIRED` + `CI_CONFIRM_PENDING`; Gate #2 (production-release) **tetap ditahan**.
- **R-R3-B:** Nilai `vars.ANDROID_CERT_SHA256` mungkin belum ter-provision di repo; dengan F-01 fail-closed, rilis akan gagal sampai secret/var diisi. Ini **disengaja** (fail-closed) dan harus dicatat di ADR + release runbook (`docs/devops/RELEASE_AND_ROLLBACK.md`).
- **R-R3-C:** Sandbox arch/qa dapat menolak eksekusi `python3`/`gh` (exit 126). Bila terjadi, bukti ditulis apa adanya dan tidak dikonversi menjadi klaim hijau.

---

## 7. Gate & Status

- **Human Approval Gate #1:** sudah lewat (brief disetujui).
- **Gate #2 (production-release/publish):** **DITAHAN** sampai: (i) F-01/F-02/F-03 tertutup + review architect PASS; (ii) full-suite `exit=0` dilaporkan mentah oleh QA; (iii) ada run `release.yml` (tag/dispatch) dengan run id + verdict job dari orkestrator.
- **Status verifikasi fitur saat ini:** `CI_CONFIRM_PENDING_BY_TRIGGER` (bukan kegagalan kode; run #14 `Android CI Build` hijau tetapi tidak relevan untuk `release.yml`).
- Publish: `MANUAL_HANDOFF_REQUIRED` (commit lokal oleh role; push/PR oleh orkestrator).
