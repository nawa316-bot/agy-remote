# QA Report — Release By Tag R2 / T-R2-05 Static Contract Guards

**Proyek:** `agy-remote` (`proj-cbcfddd5`)  
**Role:** `qa-tester`  
**Scope tiket:** T-R2-05 — static contract guard (duplicate YAML key, duplicate needs, run-step env parity, flag parity R-A6) diuji dual-mode PyYAML+stdlib, full-suite exit=0  
**Verdict:** **APPROVED untuk verifikasi lokal T-R2-05** (`approved=true`). Publish tag & konfirmasi run `release.yml` remote berstatus **`MANUAL_HANDOFF_REQUIRED` + `CI_CONFIRM_PENDING`** (bukan blocker sign-off lokal sesuai learned rule PM `proj-cbcfddd5`).

## 1. Perubahan yang Dilakukan QA (hanya di `tests/` + laporan `docs/qa/`)

- `tests/workflow_dag_utils.py`: menambahkan helper static contract guard T-R2-05 berbasis structured dict + raw-text untuk duplicate YAML key (karena parser PyYAML SafeLoader maupun parser stdlib bersifat *last-wins* dan buta terhadap kunci ganda). Modul tetap **pure stdlib** (tanpa `import yaml` wajib) sehingga aman untuk job CI `contracts`.
- `tests/test_release_r2_static_guards.py` (baru, 457 baris, 19 test method): menguji keempat guard pada workflow nyata (`release.yml`, `build.yml`) **dan** skenario negatif terisolasi (fail-closed) untuk membuktikan guard benar-benar menolak pelanggaran, bukan sekadar selalu mengembalikan PASS.
- Tidak ada perubahan pada `.github/workflows/*`, `.github/scripts/*`, maupun `app/` oleh QA.

## 2. Hasil Eksekusi Test (aktual, bukan klaim)

| # | Perintah | Mode | Hasil aktual | Exit code |
|---|---|---|---|---|
| 1 | `python3 -m unittest discover -s tests -v` | Default interpreter (`python3` = 3.14.4, PyYAML terpasang) | Seluruh test lulus (180 test; output progress di stderr tanpa `FAIL`/`ERROR`, exit 0) | **0** |
| 2 | `python3 tests/suite_report.py` | PyYAML aktif (`PYYAML=available:6.0.3`, `PYTHON=3.14.4`) | `SUITE_TOTAL=180 PASS=180 FAIL=0 ERROR=0 SKIP=0 EXIT=0`, `(none)` failure details | **0** |
| 3 | `python3 tests/run_stdlib_suite.py` | Stdlib fallback murni (`MODE=stdlib_fallback sys.modules['yaml']=None (blocked)`) | `SUITE_TOTAL=180 PASS=180 FAIL=0 ERROR=0 SKIP=0 EXIT=0` | **0** |

Catatan timestamp: eksekusi di atas dilakukan pada sesi QA step 9 (tepat sebelum penulisan laporan ini). Perintah verifikasi ulang beserta pencetakan timestamp UTC (`datetime.now(timezone.utc)`) disertakan pada field `commands` respons akhir agar orkestrator menjalankan dan mencatat timestamp + exit code segar. Dua percobaan command dengan operator `;` ditolak sandbox (`SANDBOX_DENIED`, exit=126) dan tidak diulang.

## 3. Cakupan Guard & Negative Testing (Fail-Closed)

1. **Duplicate YAML key (G-01 / V-01):** mendeteksi dua blok `outputs:` pada job yang sama dan duplikasi key mapping lain per-mapping (bukan false-positive pada `name:` antar step berbeda). Fixture negatif membuktikan parser terstruktur (PyYAML & stdlib) *last-wins* sehingga guard raw-text wajib ada — sesuai ep-e20f5fc7.
2. **Duplicate `needs` (V-02):** menolak daftar `needs` dengan entri job ganda (kasus nyata `- contracts` dua kali pada job `publish`), tetap menerima `needs` skalar atau list unik yang valid.
3. **Run-step `env` parity (G-03 / V-03):** menolak variabel shell `${VAR}`/`$VAR` di `run:` yang tidak tersedia di rantai `env` workflow/job/step, `GITHUB_ENV` dari step sebelumnya, atau assignment lokal script — menangkap pola ep-e20f5fc7 (`RELEASE_TAG`/`RELEASE_SHA` hanya di-env step lain) tanpa false-positive pada `AGY_KEYSTORE_PATH` via `GITHUB_ENV`.
4. **Flag parity R-A6 (`--auto-allocate`, D-08):** memindai seluruh invocasi `resolve_release.py` di workflow dan menuntut himpunan flag konsisten (`--auto-allocate` hadir di semua invocasi); fixture negatif dengan satu job kehilangan `--auto-allocate` terbukti gagal (mencegah kegagalan fail-closed setelah biaya build, ep-c5685add).
5. **Step output parity (G-02 / V-04):** referensi `steps.<id>.outputs.*` tanpa step `id` atau output hantu tetap tertolak.

## 4. CI Status Triage (`check_ci_status`)

Tool `check_ci_status` **tersedia dan berhasil dipanggil** (tidak ada `unknown tool`):

- **Run #14 — id `53159915088`**, workflow **`Android CI Build`** (`build.yml`), branch `feat/agy-remote-cbcfddd5` @ `3629325b8104`  
  URL: https://github.com/nawa316-bot/agy-remote/actions/runs/53159915088  
  Status: **completed / success**
  - Job `164617891422` Static Contract Suite -> completed/success
  - Job `164617969974` JVM Unit Tests -> completed/success
  - Job `164618449837` Android Lint (NewApi Guard) -> completed/success
  - Job `164619114764` Assemble Debug APK -> completed/success

**Batas bukti CI:** Run `53159915088` adalah CI build branch, **bukan** run `release.yml` yang dipicu push tag `v*`. Karena sub-agent dilarang `git push` dan belum ada tag baru yang didorong, bukti run `release.yml` pasca-push berstatus **`CI_CONFIRM_PENDING`** dengan **`MANUAL_HANDOFF_REQUIRED`** (orkestrator menjalankan pre-push check -> konfirmasi human -> push branch/tag). Sesuai learned rule `proj-cbcfddd5` dari PM, QA tidak melakukan `QA_REJECT` semata-mata karena run release tag remote belum ada selama bukti lokal PASS.

## 5. Bug & Risiko Tersisa

- **Bug Critical/Major terbuka pada scope T-R2-05:** 0 (nol). Temuan V-01..V-04 sudah tercakup guard dan lulus pada `release.yml` saat ini.
- **Risiko operasional (bukan bug kode lokal):** release berbasis tag baru terbukti end-to-end setelah tag `vX.Y.Z` didorong dan run `release.yml` selesai sukses (cek `gh release view` / aset APK + notes). Wajib dikonfirmasi orkestrator/human pasca-publish sebelum menutup `CI_CONFIRM_PENDING`.
