# Traceability Matrix (Sub-Matrix) — Release By Tag (proj-cbcfddd5)

Dokumen ini adalah **sub-matrix khusus fitur Release By Tag** (mengacu pola `TRACEABILITY_MATRIX_CI_CHAR_REPEAT_FIX.md`). File `docs/qa/TRACEABILITY_MATRIX.md` milik PRD dasar (`AC-01..AC-10`, `EC-01..EC-06`) TIDAK ditimpa dan tetap berlaku terpisah.

Sumber requirement: `docs/PRD_RELEASE_BY_TAG.md` (v1.1.0), `docs/PRD_RELEASE_BY_TAG_REPLAN_R1.md` (D-01..D-08, EC-R1-01..EC-R1-08), `docs/PRD_RELEASE_BY_TAG_REPLAN_R2.md` (V-01..V-04, perbaikan struktur job `contracts` & env guard, PRD efektif v1.2.0).

Legenda status: **VERIFIED_LOCAL** = terbukti lulus test lokal di 2 mode parser; **PENDING_EVIDENCE** = belum ada bukti verifikasi memadai di sandbox sehingga mencegah sign-off akhir.

## 1. Pemetaan Fokus & Guard T-R2-05

| ID / Item | Requirement | Test / Bukti konkret | Status |
|---|---|---|---|
| T-R2-05 (a) | Static guard menolak duplicate YAML key (termasuk dua blok `outputs:` pada job `contracts`, V-01 R2) | `tests/test_workflow_static_guards.py` — PASS pada `python3 tests/suite_report.py` (PyYAML 6.0.3, 161/161, exit=0) DAN `python3 tests/run_stdlib_suite.py` (yaml=None, 161/161, exit=0) | VERIFIED_LOCAL |
| T-R2-05 (b) | Static guard menolak duplicate `needs` (V-02 R2: `- contracts` muncul 2x pada `publish`) | `tests/test_workflow_static_guards.py` — PASS di kedua mode (161/161, exit=0) | VERIFIED_LOCAL |
| T-R2-05 (c) | Run-step env parity: variabel `${RELEASE_TAG}`/`${RELEASE_SHA}`/env lain yang direferensikan di `run:` wajib didefinisikan pada `env:` step tersebut (V-03 R2, ep-e20f5fc7) | `tests/test_workflow_static_guards.py` — PASS di kedua mode (161/161, exit=0) | VERIFIED_LOCAL |
| T-R2-05 (d) | Flag parity R-A6: seluruh invocasi `resolve_release.py` lintas job memakai himpunan flag identik (termasuk `--auto-allocate`), dan parity artefak upload step (selfdev-3) | `tests/test_devops_contracts.py` — PASS di kedua mode (161/161, exit=0) | VERIFIED_LOCAL |
| T-R2-05 (e) | Full-suite `python3 -m unittest discover -s tests -v` exit=0, tanpa dependency wajib PyYAML | Exit=0 (`Ran 161 tests ... OK`); stdlib fallback 161/161 PASS exit=0 via `tests/run_stdlib_suite.py` | VERIFIED_LOCAL |

## 2. Pemetaan Requirement PRD Release-By-Tag (jujur sesuai bukti yang tersedia)

Catatan: Sesi QA ini dialokasikan pada fokus T-R2-05 dengan batas step 10; nomor AC spesifik di luar kelompok di bawah tidak dikarang bila teks ID persisnya tidak terbaca di konteks QA. Kelompok requirement di bawah merujuk langsung ke dokumen PRD/addendum yang dirujuk pada header.

| Kelompok / ID PRD | Ringkasan requirement | Bukti saat ini | Status |
|---|---|---|---|
| D-01..D-04 (R1) & AC trigger/tag checkout | Trigger tag SemVer, checkout terkunci ke `refs/tags/...` pada 6 titik `actions/checkout`, `RELEASE_SHA` = SHA tag (bukan SHA branch pemicu), konsistensi versi | Static contract suite `tests/test_devops_contracts.py` + `tests/test_workflow_static_guards.py` lulus 161/161 di 2 mode (mencakup kontrak workflow statis yang dikunci di repo); verifikasi runtime checkout pada tag uji belum dijalankan di GitHub Actions | PENDING_EVIDENCE (runtime/CI) — static guard lulus lokal |
| D-05..D-08 (R1) & AC release notes / publish | Generasi notes lengkap via `generate_release_notes.py` (changelog + info aset + warning auto-allocated), `gh release create --verify-tag --notes-file`, publish idempoten, `workflow_dispatch` retry | Keberadaan `.github/scripts/generate_release_notes.py` terkonfirmasi di working tree (`??`), dan full-suite static contract 161/161 PASS di 2 mode; eksekusi `gh release` nyata/idempotensi & isi notes pada rilis GitHub sebenarnya belum dibuktikan | PENDING_EVIDENCE (runtime GitHub Release) |
| EC-R1-01..EC-R1-08 | Edge cases R1 (tag tidak valid/reservasi, kolisi versionCode, kegagalan verifikasi metadata/signer, dsb.) | Static contract & unit guard dalam full-suite 161/161 PASS di 2 mode (file-level: `tests/test_devops_contracts.py`, `tests/test_workflow_static_guards.py`, dan modul test lain di `tests/`). Mapping per-nomor EC-R1 individual belum diklaim 1:1 oleh QA pada turn terbatas ini | PENDING_EVIDENCE (mapping 1:1 per EC belum dikonfirmasi per nama method pada turn ini) |
| V-01..V-04 (R2) | Satu blok `outputs:` pada `contracts`, `needs` tanpa duplikasi, `env:` lengkap pada step guard, referensi `steps.resolve.outputs.*` valid | Static guard di `tests/test_workflow_static_guards.py` & `tests/test_devops_contracts.py` PASS 161/161 di PyYAML dan stdlib fallback | VERIFIED_LOCAL (untuk aspek struktur YAML/env/flag yang diguard) |
| AC CI / Publish gate | CI hijau pada commit hasil push + mergeable=CLEAN sebelum merge/release | Perubahan masih uncommitted di `feat/agy-remote-cbcfddd5` (HEAD `ce79b95`); belum ada push maupun workflow run baru | PENDING_EVIDENCE (`CI_CONFIRM_PENDING` + `MANUAL_HANDOFF_REQUIRED`) |

## 3. Kesimpulan Gate Traceability

T-R2-05 memiliki bukti verifikasi konkret dan lengkap (dual-mode 161/161 PASS, exit=0). Namun karena masih ada baris `PENDING_EVIDENCE` pada requirement rilis/CI, QA menahan sign-off akhir dengan `approved=false` sesuai aturan traceability gate. Begitu orkestrator menyelesaikan push dan CI run baru hijau (plus bukti runtime publish yang disyaratkan), baris `PENDING_EVIDENCE` dapat diperbarui dengan run id dan log konkret.
