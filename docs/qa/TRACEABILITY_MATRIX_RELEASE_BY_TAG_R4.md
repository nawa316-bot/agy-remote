# Traceability Matrix — Release APK Lengkap Berdasarkan Tag (R4)

**Proyek:** agy-remote (proj-cbcfddd5) | **Role:** qa-tester  
**Verdict:** APPROVED_LOCAL  
**PRD:** docs/PRD_RELEASE_BY_TAG.md v1.4.0 + docs/PRD_RELEASE_BY_TAG_REPLAN_R4.md  
**Laporan QA:** docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md  
Cakupan matrix: AC-R4-01, AC-R4-02, AC-R4-03, AC-R4-04, AC-R4-05, AC-R4-06, EC-R4-01, EC-R4-02, EC-R4-03, EC-R4-04, EC-R4-05, EC-R4-06

Dokumen ini adalah living matrix fitur R4 dan menggantikan snapshot REJECT sebelumnya. Cakupan dihitung dari ID yang terdefinisi pada PRD R4 §3–§4; ID di luar cakupan tidak dihitung sebagai kegagalan implementasi.

## 1. Bukti Eksekusi

`python3 tests/suite_report.py` (exit=0):

```
PYTHON=3.14.4
PYYAML=available:6.0.3
MODULES=1
MODULE_LIST=builtins
SUITE_TOTAL=193
PASS=193
FAIL=0
ERROR=0
SKIP=0
EXIT=0
--- FAILURE DETAILS (max 400 char/line) ---
(none)
```

- `python3 -m unittest discover -s tests -v`: exit=0, `Ran 193 tests in 10.027s`, `OK`.
- `python3 tests/run_stdlib_suite.py`: exit=0, `MODE=stdlib_fallback sys.modules['yaml']=None (blocked)`, `SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 SKIP=0 EXIT=0`.
- `check_ci_status`: run #14/id 53159915088 adalah Android CI Build/build.yml pada push branch @3629325b8104, completed/success. Bukan run release.yml; status target tetap CI_CONFIRM_PENDING.

## 2. Acceptance Criteria

| ID | Test / bukti konkret | Status |
|---|---|---|
| AC-R4-01 | Output suite_report verbatim pada §1: SUITE_TOTAL=193, FAIL=0, ERROR=0, EXIT=0; unittest discover 193 tests OK; stdlib-fallback 193/193 EXIT=0 | PASS |
| AC-R4-02 | CertPinFailClosedGuardTest.test_ec_r3_03_real_verify_step_is_fail_closed; test_ec_r3_03_negative_fail_open_fixture_rejected; test_ec_r3_03_positive_fail_closed_fixture_accepted; test_ec_r3_04_expected_cert_pin_is_declared_via_env. QA report mencatat pola fail-open NO_MATCHES dan jalur `-z` + `::error::` + `exit 1` | PASS (statis/lokal) |
| AC-R4-03 | MetadataCrossAssertionGuardTest.test_f03_apk_manifest_compared_to_contracts_outputs; test_f03_expected_values_are_wired_from_contracts_job_outputs; test_f03_negative_fixture_missing_cross_assertion_rejected | PASS |
| AC-R4-04 | QA report §1 mencatat scope diff: implementasi pada release.yml; perubahan tests/ hanya harness tests/workflow_dag_utils.py dan tests/suite_report.py. Guard R2/R3 dan assertion tidak dilonggarkan | PASS (harness-only) |
| AC-R4-05 | test_real_workflows_have_no_duplicate_keys_dual_mode; test_real_workflows_have_no_duplicate_needs_entries_dual_mode; test_real_release_yml_release_tag_and_sha_env_parity_dual_mode; test_real_release_yml_auto_allocate_on_every_invocation_dual_mode; seluruh guard R3 PASS dalam run 193/193 | PASS |
| AC-R4-06 | check_ci_status menghasilkan tuple lengkap hanya untuk build.yml run #14/id 53159915088. Tidak ada klaim release.yml hijau; laporan dan matrix menetapkan CI_CONFIRM_PENDING | PASS (kepatuhan pelaporan); remote PENDING |

## 3. Edge Cases

| ID | Test / bukti konkret | Status |
|---|---|---|
| EC-R4-01 | CertPinFailClosedGuardTest membuktikan variabel kosong ditolak fail-closed dengan error + exit non-zero; publish bergantung pada verify sehingga release tidak dibuat saat gate gagal. Catatan posisi gate terhadap build dipertahankan apa adanya di QA report §3 | VERIFIED secara statis; remote PENDING |
| EC-R4-02 | Fixture negatif/positif CertPinFailClosedGuardTest dan jalur mismatch menuju exit 1; ketergantungan publish pada verify mencegah gh release create/edit setelah kegagalan | VERIFIED secara statis |
| EC-R4-03 | MetadataCrossAssertionGuardTest membandingkan application_id/version_name/version_code aktual dengan EXPECTED_* dari needs.contracts.outputs.* dan mensyaratkan exit 1 saat mismatch | VERIFIED secara statis |
| EC-R4-04 | Guard verify-tag dan `gh release create --verify-tag` tetap tercakup oleh tests/test_release_by_tag_contract.py serta tests/test_devops_contracts.py; seluruh suite 193/193 PASS | PASS (lokal); regresi remote PENDING |
| EC-R4-05 | Guard duplicate-key/duplicate-needs/env-parity R2, termasuk fixture negatif dual-mode, semuanya PASS; suite EXIT=0 | PASS |
| EC-R4-06 | Run stdlib-fallback dengan yaml diblokir: 193/193 PASS, FAIL=0, ERROR=0, EXIT=0; tidak ada ERROR akibat ketiadaan PyYAML | PASS |

## 4. Keputusan Gate

- Seluruh 12 ID dalam cakupan memiliki baris test/bukti; tidak ada BLOCKED_UNDEFINED_ID.
- Tidak ada IMPL_DEFECT terbuka dari hasil suite final. EG-01 diklasifikasikan EVIDENCE_GAP dan GD-01 sebagai GATE_DEFECT tooling, bukan alasan retry implementasi.
- approved=true berlaku untuk verifikasi lokal. CI_CONFIRM_PENDING dan MANUAL_HANDOFF_REQUIRED tetap berlaku; dokumen ini bukan klaim bahwa GitHub Release telah terbit.