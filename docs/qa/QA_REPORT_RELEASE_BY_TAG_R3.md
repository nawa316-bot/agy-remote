# QA Report — Release by Tag R3 (proj-cbcfddd5)

**Role:** qa-tester | **State:** QA_VERIFICATION | **Retry:** 1
**Verdict:** `approved=false` (QA_REJECT berbasis bukti lokal EXIT=1; CI release.yml = `CI_CONFIRM_PENDING`)
**Publish status:** `MANUAL_HANDOFF_REQUIRED` (sub-agent tidak melakukan git push)

---

## 1. Scope & Artefak yang Dikerjakan QA

- Menambahkan `tests/test_release_r3_static_guards.py` (282 baris, stdlib-only, dual-mode PyYAML/stdlib) yang menguji:
  - Gate cert pin fail-closed (`CertPinFailClosedGuardTest`, EC-R3-03 / F-01)
  - Field wajib release notes (F-02)
  - Cross-assertion metadata APK vs `contracts` outputs (`MetadataCrossAssertionGuardTest`, F-03)
  - Flag parity `resolve_release.py` / `--auto-allocate` (R-A6)
- Tidak mengubah file di `.github/` atau kode aplikasi (batas peran QA dipatuhi).
- `tests/test_devops_contracts.py` telah diverifikasi memuat kontrak R8 mapping terbaru (tepat 2 upload step: `agy-remote-r8-mapping` internal-only dan `agy-remote-release-candidate`, nama step `Archive R8 mapping as internal-only artifact`, `if-no-files-found: error`).

## 2. Hasil Eksekusi Mentah `tests/suite_report.py`

Perintah dijalankan via tool `run_command` (exit code proses = 1). Output mentah yang tertangkap:

```text
PYTHON=3.14.4
PYYAML=available:6.0.3
MODULES=1
MODULE_LIST=builtins
SUITE_TOTAL=193
PASS=190
FAIL=2
ERROR=1
SKIP=0
EXIT=1
--- FAILURE DETAILS (max 400 char/line) ---
* test_release_r3_static_guards.CertPinFailClosedGuardTest.test_ec_r3_03_real_verify_step_is_fail_closed :: +  'tidak ada annotation ::error:: pada mismatch/kosong'] : fail-open: `if [ -n "${EXPECTED_CERT_SHA256}" ]` melewati gate saat var kosong; tidak ada penolakan eksplisit (`-z "${EXPECTED_CERT_SHA256}"` -> exit non-zero) saat pin kosong; tidak ada annotation ::error:: pada mismatch/kosong
* test_release_r3_static_guards.MetadataCrossAssertionGuardTest.test_f03_apk_manifest_compared_to_contracts_outputs :: AssertionError: '::error::' not found in 'set -euo pipefail\nAPK_FILE="candidate/agy-remote-v${EXPECTED_VERSION_NAME}.apk"\nSHA_FILE="${APK_FILE}.sha256"\nMETA_FILE="candidate/output-metadata.json"\nif [ ! -f "${APK_FILE}" ] || [ ! -f "${SHA_FILE}" ] || [ ! -f "${META_FILE}" ]; then\n  echo "ERROR: Missing release ca
```

**Catatan integritas bukti:** Ringkasan output tool terpotong setelah baris FAIL kedua (`...Missing release ca`). Karena itu detail traceback untuk **1 ERROR** tidak terlihat di capture dan **tidak dikarang** di sini. Angka agregat mentah yang sah adalah `SUITE_TOTAL=193, PASS=190, FAIL=2, ERROR=1, SKIP=0, EXIT=1` (190+2+1=193, konsisten). Reproduksi lokal: `python3 tests/suite_report.py` atau `python3 -m unittest discover -s tests -v`.

## 3. Bug / Temuan Terstruktur

### BUG-R3-QA-01 — Gate Cert Pin Fail-Open (Severity: Critical / Security Gate)
- **Bukti:** `test_ec_r3_03_real_verify_step_is_fail_closed` FAIL pada `.github/workflows/release.yml`.
- **Akar masalah:** Verifikasi pin sertifikat dibungkus `if [ -n "${EXPECTED_CERT_SHA256}" ]` sehingga ketika variabel kosong/tidak ter-provision, gate integritas signer ter-skip diam-diam (pola persis ep-43c10823). Tidak ada penolakan eksplisit `-z` -> exit non-zero dan tidak ada annotation `::error::`.
- **Langkah reproduksi:** `python3 -m unittest discover -s tests -v` (atau jalankan `tests/suite_report.py`) pada revisi workspace saat ini.
- **Expected:** Pin kosong -> `::error::` + exit non-zero; pin mismatch -> `::error::` + exit non-zero; tidak ada jalur skip senyap.
- **Actual:** Gate ter-skip saat pin kosong; tanpa `::error::`.
- **Owner perbaikan:** DevOps (`.github/workflows/release.yml`).

### BUG-R3-QA-02 — Cross-Assertion Metadata Tanpa `::error::` (Severity: Major)
- **Bukti:** `MetadataCrossAssertionGuardTest.test_f03_apk_manifest_compared_to_contracts_outputs` FAIL: `'::error::' not found` pada blok `run` step verifikasi metadata (`APK_FILE="candidate/agy-remote-v${EXPECTED_VERSION_NAME}.apk"`, `SHA_FILE`, `META_FILE="candidate/output-metadata.json"`, masih memakai `echo "ERROR: Missing release ca..."`).
- **Expected:** Setiap kegagalan cross-assertion metadata APK terhadap `needs.contracts.outputs.*` mengeluarkan `::error::` dan exit non-zero.
- **Owner perbaikan:** DevOps.

### ITEM-R3-QA-03 — 1 ERROR Belum Teridentifikasi Traceback-nya (Severity: Major — wajib dilacak)
- **Bukti:** `ERROR=1` pada `suite_report.py`; baris detail ke-3 terpotong oleh batas output tool.
- **Tindakan:** DevOps/QA berikutnya wajib menjalankan ulang `python3 tests/suite_report.py` tanpa pemotongan output dan memastikan `ERROR=0` sebelum sign-off.

## 4. Bukti CI & Penegakan D-R3-01 (Anti Claim Parity)

Tool `check_ci_status` **TERSEDIA** di sandbox QA ini dan berhasil dipanggil (bukan `CI_CONFIRM_PENDING` karena tool error, melainkan karena run workflow target memang belum ada).

Hasil mentah `check_ci_status`:
- Repo: `nawa316-bot/agy-remote`
- Run #14 (`53159915088`) | workflow: **`Android CI Build`** (`.github/workflows/build.yml`) | branch: `feat/agy-remote-cbcfddd5` @ `3629325b8104`
- Status: `completed / success` — https://github.com/nawa316-bot/agy-remote/actions/runs/53159915088
- Jobs:
  - `164617891422` Static Contract Suite -> completed/success
  - `164617969974` JVM Unit Tests -> completed/success
  - `164618449837` Android Lint (NewApi Guard) -> completed/success
  - `164619114764` Assemble Debug APK -> completed/success

**Tuple bukti yang sah:** `(workflow=Android CI Build / build.yml, trigger=push branch feat/agy-remote-cbcfddd5, run_id=53159915088, conclusion=success)`.

**Penegakan D-R3-01 / EC-R3-01 / EC-R3-02:**
- Run #14 **TIDAK** digunakan sebagai bukti verifikasi `.github/workflows/release.yml` (`Android Release`).
- Trigger `release.yml` adalah push tag `v[0-9]+.[0-9]+.[0-9]+` dan `workflow_dispatch`; push branch `build.yml` secara struktural tidak dapat memverifikasi alur rilis tag.
- Status verifikasi remote `release.yml`: **`CI_CONFIRM_PENDING`**.
- Pelunasan `CI_CONFIRM_PENDING`: hanya setelah orkestrator/human melakukan push/tag atau `workflow_dispatch` dan `check_ci_status` menunjukkan run BARU untuk workflow `Android Release` (`release.yml`) dengan tuple `(workflow, trigger, run_id, job verdict)` lengkap dan job kritis SUCCESS.

## 5. Alasan `approved=false`

1. Suite lokal belum hijau: `EXIT=1`, `FAIL=2`, `ERROR=1`.
2. EC-R3-03 / F-01 dan F-03 belum memiliki bukti verifikasi lulus (traceability tidak lengkap -> wajib tolak sesuai gate).
3. Verifikasi remote `release.yml` masih `CI_CONFIRM_PENDING` (dicatat sebagai status sah, bukan satu-satunya alasan penolakan — sesuai learned rule PM proj-cbcfddd5, QA tidak menolak semata-mata karena CI remote belum ada bila lokal PASS; di sini lokal memang FAIL).
