# PRD Addendum R2 — REPLANNING (`code_review_rejected`, retry=2) — Release APK Lengkap Berdasarkan Tag

**Proyek:** `agy-remote` (`proj-cbcfddd5`) | **PM:** instance=pm | **Memperbarui:** `docs/PRD_RELEASE_BY_TAG.md` v1.1.0 → **PRD efektif v1.2.0**
**Pemicu:** Feedback human/devops ke-2: *"release.yml job contracts: gabungkan menjadi SATU blok `outputs:` berisi tag, application_id, version_name, ..."*
**Addendum sebelumnya:** `docs/PRD_RELEASE_BY_TAG_REPLAN_R1.md` (masih berlaku untuk D-01..D-08, EC-R1-*)

---

## 0. Bukti Verifikasi Ulang (baca langsung `release.yml`, sesi CODE_REVIEW R2)

| ID | Temuan | Bukti baris | Status |
|---|---|---|---|
| V-01 | Job `contracts` punya **DUA** blok `outputs:` (duplicate YAML key) | L28-L33 (6 key) lalu L34-L35 (`release_sha`) | **CONFIRMED — akar kegagalan** |
| V-02 | Job `publish` `needs:` menduplikasi `- contracts` | L364-L367 (`contracts`, `contracts`, `verify-metadata`) | CONFIRMED |
| V-03 | Step guard memakai `${RELEASE_TAG}`/`${RELEASE_SHA}` tanpa `env:` pada step tsb | L402-L412 & L414-L423; `RELEASE_SHA` hanya di-env step generate-notes L425-L431 | CONFIRMED (pola ep-e20f5fc7) |
| V-04 | Referensi `steps.resolve.outputs.*` — grep `id: resolve` = NO_MATCHES | L29-L33 vs definisi step | **RISK — wajib diverifikasi step id aktual** |
| V-05 | Checkout sudah dikunci `refs/tags/...` + `fetch-depth: 0` (L276, L376) dan `--verify-tag` sudah ada (L469) | — | OK (fix R1 sudah masuk) |

**Kesimpulan:** R1 memperbaiki semantik release-by-tag, tetapi menyisipkan blok `outputs:` kedua tanpa menghapus blok pertama → workflow tidak valid secara YAML. Ini regresi implementasi, bukan cacat desain.

---

## 1. Scope R2 (4 fix atomik, urutan wajib)

| Task | File | Instruksi atomik | Definition of Done |
|---|---|---|---|
| **T-R2-01** | `.github/workflows/release.yml` | Hapus blok `outputs:` kedua (L34-L35). Gabungkan `release_sha: ${{ steps.<id>.outputs.release_sha }}` ke dalam blok `outputs:` pertama sehingga menjadi SATU blok berisi 6 key: `tag`, `application_id`, `version_name`, `version_code`, `version_code_source`, `release_sha`. | `grep -c '^    outputs:'` pada job contracts == 1; PyYAML parse sukses |
| **T-R2-02** | `.github/workflows/release.yml` | Verifikasi step id yang benar-benar menghasilkan `release_sha` (kemungkinan bukan `resolve`). Samakan seluruh `steps.<id>.outputs.*` di job contracts dengan id step yang ada. | Tidak ada output yang menunjuk step id absen |
| **T-R2-03** | `.github/workflows/release.yml` | Dedupe `needs:` job `publish` → `[contracts, verify-metadata]`. | Tidak ada entri duplikat di seluruh job |
| **T-R2-04** | `.github/workflows/release.yml` | Tambahkan `env:` pada step "Verify release SHA matches tag" dan "Verify tag exists on origin": `RELEASE_TAG: ${{ github.event_name == 'workflow_dispatch' && inputs.tag || github.ref_name }}` dan `RELEASE_SHA: ${{ needs.contracts.outputs.release_sha }}`. | Setiap `run:` yang memakai variabel hanya memakai var yang terdefinisi di workflow-env atau step-env |
| **T-R2-05** | `tests/` (static contract) | Tambah guard: (a) duplicate YAML key per job, (b) duplicate `needs`, (c) run-step env parity, (d) flag parity R-A6. Uji di **dua mode** (PyYAML aktif & fallback stdlib) via helper `tests/workflow_dag_utils.py` terstruktur. | `python3 -m unittest discover -s tests -v` exit=0 pada kedua mode |

**Non-goals R2:** tidak mengubah `resolve_release.py`, `generate_release_notes.py`, `build.yml`, dan tidak menyentuh kode aplikasi Kotlin.

---

## 2. Edge Cases (wajib diuji QA)

| EC | Skenario | Expected |
|---|---|---|
| EC-R2-01 | Push tag `v1.2.0` valid | Semua job jalan; `contracts` menghasilkan 6 output non-empty; release dibuat dengan `--verify-tag` |
| EC-R2-02 | Tag belum ada di `release-versions.json` | `resolve_release.py --auto-allocate` alokasi versionCode deterministik; notes memuat prefix auto-allocated |
| EC-R2-03 | `RELEASE_SHA` dari tag ≠ SHA HEAD branch pemicu | Guard L402 gagal fail-closed, publish tidak jalan |
| EC-R2-04 | Tag tidak ada di origin (mis. hanya lokal) | Guard `git ls-remote --tags` exit 1, publish ditolak |
| EC-R2-05 | Release `vX` sudah pernah dibuat | `gh release edit` + `upload --clobber` (idempoten), tidak membuat duplikat |
| EC-R2-06 | `workflow_dispatch` dengan `inputs.tag` kosong | Fail-closed sebelum build (tidak ada artefak bocor) |

---

## 3. Budget Token & Risiko per Fase (v1.2.0)

| Fase | Role | Estimasi token | Risiko | Mitigasi |
|---|---|---|---|---|
| Implementasi | devops (1) | ~120k | Regresi baru saat mengedit YAML | Baca ulang job utuh sebelum handoff (ep-e20f5fc7) |
| Verifikasi statis | qa-tester (1) | ~150k | False-negative parser (ep-495ddf2b) | Dual-mode parser parity + full-suite exit=0 |
| Re-review | architect (1) | ~180k | Scope creep ke seluruh PRD | Batasi review hanya diff 4 fix |
| **Total R2** | — | **~450k** | Kuota Antigravity rendah | 100% workload ke 9router |

**Risiko lintas-proyek (dari learned rules):** sandbox memblokir `git push`/`gh` → status publish = `MANUAL_HANDOFF_REQUIRED`; sign-off merge ditahan sampai bukti push (exit 0) + `mergeable=CLEAN`.

---

## 4. Team Plan v1.2.0

| Role | Count | Fokus | Provider/Model | Effort |
|---|---|---|---|---|
| devops | 1 | T-R2-01..04 (release.yml) | 9router / deepseek-v4.1-flash | medium |
| qa-tester | 1 | T-R2-05 static guard dual-mode | 9router / kimi-k3.2-flash | medium |
| architect | 1 | Re-review diff 4 fix saja | 9router / claude-sonnet-5.6 | low |
| frontend/backend/mobile/ui-ux/data-engineer | 0 | Tidak relevan dengan scope workflow | — | — |

---

## 5. Gate

- **Gate #1 (Human Approval):** sudah lewat untuk scope release-by-tag; R2 hanya perbaikan implementasi.
- **Gate #2 (Publish):** DITAHAN sampai (a) unittest exit=0 dual-mode, (b) architect re-review PASS, (c) bukti push + `mergeable=CLEAN`.
