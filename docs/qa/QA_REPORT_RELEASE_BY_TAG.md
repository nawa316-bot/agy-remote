# QA Report — Release APK Berdasarkan Tag (proj-cbcfddd5, retry=3)

**Peran:** qa-tester | **Fokus tugas:** T-R2-05 (static contract guard dual-mode PyYAML + stdlib, full-suite exit=0)
**Branch lokal:** `feat/agy-remote-cbcfddd5` (HEAD saat pemeriksaan: `ce79b95`, perubahan release-by-tag MASIH UNCOMMITTED di working tree)
**Verdict T-R2-05:** **PASS** (terverifikasi lokal di 2 mode parser)
**Verdict Release / Merge Sign-off:** **HOLD — approved=false** (menunggu bukti commit/push, CI run baru pasca-push, mergeable=CLEAN, dan verifikasi runtime publish)
**Status CI:** `CI_CONFIRM_PENDING` (belum ada workflow run untuk perubahan yang belum di-push; QA tidak mengklaim CI hijau)
**Status Publish:** `MANUAL_HANDOFF_REQUIRED` (QA dilarang `git push`; diserahkan ke orkestrator)

---

## 1. Bukti Eksekusi Full-Suite (angka & exit code apa adanya)

| # | Command | Mode parser | Hasil ringkas (verbatim stdout) | Exit |
|---|---|---|---|---|
| 1 | `python3 tests/suite_report.py` | PyYAML `available:6.0.3` (Python 3.14.4) | `SUITE_TOTAL=161` `PASS=161` `FAIL=0` `ERROR=0` `SKIP=0` `EXIT=0` | 0 |
| 2 | `python3 -m unittest discover -s tests -v` | Default (PyYAML aktif) | stderr berakhir `Ran 161 tests in 7.100s` / `OK` | 0 |
| 3 | `python3 tests/run_stdlib_suite.py` | Stdlib fallback (`sys.modules['yaml']=None` — PyYAML diblokir) | `MODE=stdlib_fallback sys.modules['yaml']=None (blocked)` / `SUITE_TOTAL=161 PASS=161 FAIL=0 ERROR=0 SKIP=0 EXIT=0` | 0 |

Catatan kepatuhan sandbox & PyYAML:
- `python3 -c "...; ..."` ditolak sandbox dengan pesan verbatim `SANDBOX_DENIED: Blocked shell operator ';' in command.` (exit=126). Command ini TIDAK diulang; pengujian mode stdlib dijalankan lewat file runner `tests/run_stdlib_suite.py`.
- Lolosnya mode `sys.modules['yaml']=None` dengan 161/161 PASS membuktikan modul di `tests/` tidak memiliki dependency wajib PyYAML (`import yaml` tidak fail-closed), sehingga aman dijalankan pada job CI `contracts` tanpa PyYAML (mencegah regresi Critical seperti selfdev-6).
- Tidak ada output failure yang terpotong: ringkasan PASS/FAIL/ERROR diambil dari `tests/suite_report.py` dan exit code langsung `run_command` (menghindari pola false-green ep-495ddf2b).

## 2. Cakupan Static Contract Guard (T-R2-05)

| Guard | Lokasi test | Mode PyYAML | Mode stdlib fallback |
|---|---|---|---|
| Duplicate YAML key (termasuk blok `outputs:` ganda pada job `contracts` — akar masalah V-01 R2) | `tests/test_workflow_static_guards.py` | PASS (bagian 161/161) | PASS (bagian 161/161) |
| Duplicate `needs` (mis. `- contracts` ganda pada job `publish` — V-02 R2) | `tests/test_workflow_static_guards.py` | PASS | PASS |
| Run-step env parity (`RELEASE_TAG`/`RELEASE_SHA` dkk. yang dipakai di script `run:` wajib punya `env:` pada step tsb — V-03 / ep-e20f5fc7) | `tests/test_workflow_static_guards.py` | PASS | PASS |
| Flag parity R-A6 (`resolve_release.py` dipanggil dengan flag konsisten antar job, termasuk `--auto-allocate` — ep-c5685add) + konsolidasi step upload artifact (nama artifact akhir & jumlah upload step, selfdev-3) | `tests/test_devops_contracts.py` | PASS | PASS |

## 3. Alasan Sign-off Rilis Ditahan (approved=false)

1. **Belum ada push / commit perubahan rilis.** `git status` menunjukkan working tree `feat/agy-remote-cbcfddd5` masih memiliki `M .github/workflows/release.yml`, `M .github/scripts/resolve_release.py`, `?? .github/scripts/generate_release_notes.py`, `M tests/test_devops_contracts.py`, dll. di atas HEAD `ce79b95`. QA dilarang push.
2. **CI_CONFIRM_PENDING.** Tidak mungkin ada GitHub Actions run yang menguji perubahan yang belum di-commit/di-push. Sesuai aturan CI triage & learned rules, tanpa workflow run id baru pasca-push dengan step kritis SUCCESS, QA wajib menetapkan `CI_CONFIRM_PENDING` dan tidak mengklaim CI hijau.
3. **AC/EC runtime publish belum terverifikasi di sandbox.** Pembuatan APK release signed nyata, kecocokan hash APK, pembuatan/append GitHub Release idempoten (`gh release view/edit/create`), `--verify-tag`, dan tag checkout ref (`refs/tags/...`) hanya dapat dibuktikan penuh pada run CI nyata dengan tag uji / verifikasi runtime yang disetujui.
4. **Traceability.** Item yang belum memiliki bukti verifikasi eksplisit dipetakan jujur sebagai `PENDING_EVIDENCE` di `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG.md` (bukan ditandai PASS).

## 4. Rekomendasi Tindak Lanjut (untuk Orkestrator / DevOps, BUKAN loop edit kode)

- Jangan memodifikasi ulang guard T-R2-05 yang sudah lulus.
- Exclude artefak `.pyc`/`__pycache__` dari commit.
- Commit lokal -> pre-push check orkestrator -> push/PR -> `check_ci_status` pada run baru -> lampirkan run id, status step `contracts` SUCCESS, commit SHA, dan `mergeable=CLEAN` -> panggil ulang QA untuk final sign-off.

Sub-matrix traceability fitur ini: `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG.md` (file `docs/qa/TRACEABILITY_MATRIX.md` milik PRD dasar sengaja tidak ditimpa agar tidak menghilangkan traceability existing).
