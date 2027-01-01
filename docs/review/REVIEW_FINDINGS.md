# REVIEW FINDINGS — Release by Tag (proj-cbcfddd5)

**Reviewer:** architect | **Sesi:** CODE_REVIEW (retry=0, pasca QA R4 APPROVED_LOCAL + delta preflight) | **Scope:** `.github/workflows/release.yml`, `.github/scripts/generate_release_notes.py`, `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md`, PRD/registry
**SCOPE_VERDICT:** `APPROVED (LOCAL EVIDENCE COMPLETE — preflight delta statically verified; final-tree suite re-run via pre-push gate)`
**PUBLISH_VERDICT:** `MANUAL_HANDOFF_REQUIRED` + `CI_CONFIRM_PENDING` (SOP-C3 — tidak menahan SCOPE_VERDICT)
**PRD_PROCESS_VERDICT:** `BLOCKED — OWNER: PM` (PM-1..PM-3; blocker proses, bukan blocker implementasi sesuai SOP-6)

## 0. Delta & Evidence Check (sesi ini)

| Cek | Bukti | Hasil |
|---|---|---|
| Delta sejak R9 / QA R4 | `release.yml` L178–L190 (`git diff HEAD` + `read_file`) | **ADA DELTA:** step `Preflight signer certificate pin (fail-closed, before build)` di job `assemble-release`, sebelum `Materialize release signing keystore` (L192) dan `Assemble release APK` (L209). Menutup temuan Medium R9 / EC-R4-01 secara harfiah. |
| Isi preflight | L179–L190 | `env.EXPECTED_CERT_SHA256: ${{ vars.AGY_RELEASE_CERT_SHA256 }}`; `-z` → `::error::` + `exit 1`; format `^[0-9a-fA-F]{64}$` (tanpa titik dua, konsisten dengan output `apksigner --print-certs`) → `::error::` + `exit 1`. Fail-closed penuh, tanpa pola `if [ -n ... ]`. |
| Dampak preflight ke guard R2/R3 | Analisis statis L178–L190 vs `tests/test_release_r2_static_guards.py` & `test_release_r3_static_guards.py` | AMAN: (a) key step unik (`name`/`env`/`run`, tanpa duplicate key); (b) env parity OK (`EXPECTED_CERT_SHA256` ada di `env` step, tidak memakai `RELEASE_TAG`/`RELEASE_SHA`); (c) tidak ada invokasi `resolve_release.py` (flag parity tidak berubah); (d) tidak mengubah step `Verify checksum` (target guard F-01/F-03). |
| Gate verify-metadata (F-01/F-03) | `release.yml` L315–L378 | Tetap fail-closed: cross-assertion `ACTUAL_APP_ID`/`ACTUAL_VERSION_NAME`/`ACTUAL_VERSION_CODE` vs `EXPECTED_*` dari `needs.contracts.outputs.*` (L319–L321, L350–L365); cert pin `-z` → `::error::` + `exit 1` (L369–L372) dan mismatch `grep -iF` → `::error::` + `exit 1` (L373–L376). |
| Publish DAG & guards | `release.yml` L380–L486 | `needs: [contracts, verify-metadata]` unik; `environment: production-release`; `contents: write`; checkout `refs/tags/...` `fetch-depth: 0`; hash parity (L407–L417); `RELEASE_SHA` == commit tag (L419–L432); tag ada di origin (L434–L446); notes meneruskan 7 flag wajib (L468–L475); publish idempotent (L477+). |
| Baseline suite QA | `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md` §1–§2 | `SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 SKIP=0 EXIT=0` (PyYAML 6.0.3) + stdlib-fallback `193/193 EXIT=0` + `unittest discover` `Ran 193 tests ... OK`. Guard R2/R3 tidak dilonggarkan; F-01/F-03 transisi FAIL→PASS pada implementasi. |
| Celah waktu bukti QA | QA Report §3 vs `release.yml` L178–L190 | Laporan QA mencatat gate cert masih pasca-build saat suite dijalankan → preflight `assemble-release` ditambahkan **setelah** run QA 193/193. Karena delta aditif & lulus analisis statis guard, SCOPE tidak ditahan; **re-run suite pada tree final wajib** dilakukan QA/orkestrator (pre-push check) sebelum push tag. |
| PRD `SCOPE_IDS` | `grep_search` `SCOPE_IDS\|OUT_OF_SCOPE_IDS` | **NO_MATCHES** → PM-1 masih OPEN (owner PM, blocker proses). |
| CI target | QA Report §4 (tuple via `check_ci_status`) | Run #14 / 53159915088 = `Android CI Build` (`build.yml`), push branch `feat/agy-remote-cbcfddd5` @ `3629325b8104` — **bukan** bukti `release.yml`. Run `release.yml` (push tag `v*` / `workflow_dispatch`) belum ada → `CI_CONFIRM_PENDING`. |

## 1. Tabel Temuan

| Severity | File | Finding | Recommendation | Status |
|---|---|---|---|---|
| Medium | `.github/workflows/release.yml` (`assemble-release`) | R9: EC-R4-01 menuntut gate cert `SEBELUM build`, sedangkan gate hanya ada di `verify-metadata` (pasca-build). | Tambahkan preflight fail-closed murah sebelum build. | **RESOLVED** — preflight L178–L190 sudah ada, fail-closed + validasi 64-hex, sebelum keystore & build. |
| Medium | `.github/workflows/release.yml` vs `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md` | Delta preflight L178–L190 ditambahkan setelah run QA 193/193; bukti suite belum mengikat tree final secara byte-identik. | QA/orkestrator re-run `python3 tests/suite_report.py` & `unittest discover -s tests` pada tree final (pre-push check orkestrator); wajib `193/193 EXIT=0` tanpa mengubah assertion guard. | **OPEN — verifikasi pre-push (non-blocking untuk SCOPE_VERDICT)** |
| Medium | `.github/scripts/generate_release_notes.py` L89–L100 | Workaround mutasi registry `builtins` masih ada di script produksi (QA report mencatat `MODULE_LIST=builtins`). | Non-blocking tech debt: QA konfirmasi apakah suite tetap 193/193 tanpa blok tersebut; bila ya, hapus di PR terpisah. Jangan diubah diam-diam di ronde ini. | **OPEN (accepted-with-condition, NO_DELTA dari R8/R9)** |
| Medium (PRD↔impl) | `docs/PRD_RELEASE_BY_TAG.md` AC-04/AC-05 vs `render_release_notes` | PRD menyebut bagian `### Verifikasi`/`### Instalasi`/provenance/tabel aset yang tidak dirender persis demikian oleh kontrak notes yang dikunci test. | PM-3: selaraskan teks PRD dengan kontrak test yang sudah hijau, atau devops tambah bagian statis tanpa mengubah 400-char head guard. | **OPEN — owner PM (PM-3, NO_DELTA)** |
| High (PROSES) | `docs/PRD_RELEASE_BY_TAG.md` | PM-1: blok `SCOPE_IDS`/`OUT_OF_SCOPE_IDS` tidak ada (grep NO_MATCHES); AC-10 ID hantu. | PM menambahkan blok `SCOPE_IDS` + `OUT_OF_SCOPE_IDS` dan memetakan/menghapus ID hantu di registry. Blocker proses PM — bukan blocker implementasi. | **OPEN — owner PM (PM-1)** |
| Medium (PROSES) | `docs/qa/AC_EC_REGISTRY.md` | PM-2: EC-08 salah ditandai tidak terdefinisi. | Koreksi entri registry berdasarkan definisi EC-08 di PRD. | **OPEN — owner PM/QA (NO_DELTA)** |
| Low | `.github/workflows/release.yml` L415, publish | Pesan hash mismatch memakai `ERROR:` (bukan `::error::`); publish belum eksplisit `--latest`. | Opsional: ganti ke `echo "::error::..."` dan pertimbangkan `--latest` sesuai kebijakan rilis. | **OPEN (Low, non-blocking)** |
| Medium | Lingkungan GitHub / repo settings | Suite statis tidak dapat membuktikan provisioning secrets/vars/environment nyata (`vars.AGY_RELEASE_CERT_SHA256`, `AGY_KEYSTORE_*`, `AGY_KEY_*`, environment `production-release`). | Provisioning oleh human/orkestrator sebelum push tag pertama; pin harus 64 karakter hex tanpa titik dua agar lolos preflight & cocok dengan `apksigner`. | **OPEN — G-4 (prasyarat publish)** |
| Medium | `requested_effort`, `requested_model`, `requested_provider` (root repo) | `git status --short` menunjukkan tiga file untracked yang namanya sama dengan field respons agen; bukan bagian dari fitur release-by-tag dan berisiko ikut ter-commit. | Devops/orkestrator: keluarkan ketiganya dari commit (hapus atau jangan di-stage) sebelum push. | **OPEN — pre-commit (non-blocking untuk SCOPE_VERDICT)** |
| Low | `docs/qa/TRACEABILITY_MATRIX.md` L3–L6 | `git diff --check HEAD` exit=2: trailing whitespace. | QA: hapus spasi di akhir baris agar pre-push check bersih. | **OPEN (Low, non-blocking)** |
| Major / High / Medium | `release.yml`, `generate_release_notes.py` | F-01 cert pin fail-closed, F-02 field wajib notes + 400-char head, F-03 cross-assertion metadata, R1/R2 (single `outputs:`, `needs` unik, checkout tag, `--verify-tag`, env parity, flag parity). | — | **RESOLVED (statis + baseline suite QA 193/193)** |

## 2. Status Gerbang

- **G-1** Full-suite EXIT=0, ERROR=0: **TERTUTUP untuk baseline QA R4** (193/193 dua mode); **konfirmasi ulang pada tree final ber-preflight** diwajibkan di pre-push gate (lihat baris temuan #2).
- **G-2** F-01..F-03 & EC-R4-01 (posisi gate sebelum build): **TERTUTUP**.
- **G-3** Smoke SM-01..SM-15 perangkat fisik: di luar sandbox; tidak menahan SCOPE.
- **G-4 / EC-08** Run `release.yml` riil: `CI_CONFIRM_PENDING`. Tuple wajib: `(workflow=.github/workflows/release.yml, trigger=push tag v* | workflow_dispatch, run id=<id>, job verdict=<verdict>)`. Pelunasan hanya oleh orkestrator via `check_ci_status`. Dilarang memakai Run #14 (`build.yml`, push branch) sebagai bukti.
- **G-5** PM-1/PM-2/PM-3: **BELUM** (owner PM; terpisah dari SCOPE_VERDICT).

## 3. Aksi Berikutnya (berurutan)

1. **qa-tester / orkestrator (pre-push check):** jalankan ulang full suite pada tree final (memuat preflight L178–L190); pastikan `193/193 EXIT=0` di mode PyYAML dan stdlib-fallback.
2. **orkestrator (publish handoff):** status `MANUAL_HANDOFF_REQUIRED` — orkestrator menjalankan pre-push check, preview ke human, lalu commit/push branch & tag sesuai alur orkestrator (sub-agent tidak menjalankan `git push`). Pastikan `vars.AGY_RELEASE_CERT_SHA256`, secrets signing, dan environment `production-release` sudah terisi.
3. **orkestrator (pasca-push tag):** cek `check_ci_status` untuk `release.yml` dan catat tuple lengkap untuk melunasi `CI_CONFIRM_PENDING`.
4. **pm:** tutup PM-1, PM-2, PM-3 pada dokumen PRD/registry (tidak mengubah kontrak test yang sudah hijau tanpa koordinasi QA).
5. **architect:** review berikutnya memakai `NO_DELTA` bila tidak ada perubahan file implementasi sejak verdict ini (SOP-B4/SOP-C7).

## Catatan Eksekusi

Review ini tidak menjalankan `python3`, `gh`, atau `git push` (sesuai kebijakan sandbox role architect). Bukti diperoleh dari `read_file`, `git diff`/`git status` (read-only), dan `grep_search`.