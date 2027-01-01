# Acceptance Traceability Matrix — agy-remote (proj-cbcfddd5)

**Scope aktif:** Release APK lengkap berdasarkan tag — verifikasi R4 / T-R4-04  
**Role:** qa-tester | **Verdict:** APPROVED_LOCAL  
**Living matrix fitur (authoritative):** docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG_R4.md  
**Laporan QA:** docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md  
Cakupan matrix: AC-R4-01, AC-R4-02, AC-R4-03, AC-R4-04, AC-R4-05, AC-R4-06, EC-R4-01, EC-R4-02, EC-R4-03, EC-R4-04, EC-R4-05, EC-R4-06

Matrix kanonik ini merupakan indeks scope aktif; rincian bukti dan arsip ronde sebelumnya tetap berada pada living matrix fitur terkait. Gate R4 menggunakan cakupan ID di atas, bukan ID historis di luar scope.

## Bukti Runner Verbatim

```
SUITE_TOTAL=193
PASS=193
FAIL=0
ERROR=0
SKIP=0
EXIT=0
--- FAILURE DETAILS (max 400 char/line) ---
(none)
```

Sumber: `python3 tests/suite_report.py`, exit=0. Cross-check: `python3 -m unittest discover -s tests -v` = Ran 193 tests / OK / exit=0; `python3 tests/run_stdlib_suite.py` = 193/193 PASS / EXIT=0.

## Pemetaan Scope Aktif

| ID | Bukti konkret | Status |
|---|---|---|
| AC-R4-01 | suite_report + unittest discover + stdlib-fallback; 193/193 PASS, EXIT=0 pada seluruh mode | PASS |
| AC-R4-02 | CertPinFailClosedGuardTest real-workflow, fixture negatif fail-open, fixture positif fail-closed, dan deklarasi env cert pin | PASS |
| AC-R4-03 | MetadataCrossAssertionGuardTest untuk perbandingan APK vs needs.contracts.outputs.* dan fixture negatif | PASS |
| AC-R4-04 | Scope diff terdokumentasi pada QA report §1; tests/ hanya harness, assertion guard R2/R3 tidak dilonggarkan | PASS |
| AC-R4-05 | Guard R2 duplicate key/needs/env parity dan flag parity serta seluruh guard R3 PASS dalam full suite | PASS |
| AC-R4-06 | Tuple check_ci_status hanya untuk build.yml run #14/id 53159915088; release.yml dinyatakan CI_CONFIRM_PENDING, bukan diklaim hijau | PASS pelaporan; remote PENDING |
| EC-R4-01 | Guard cert kosong fail-closed dan ketergantungan publish pada verify; catatan posisi gate dipertahankan pada QA report | VERIFIED statis |
| EC-R4-02 | Fixture mismatch cert menuju exit 1; publish tidak independen dari verify | VERIFIED statis |
| EC-R4-03 | Cross-assertion metadata APK vs contracts outputs dan negative fixture | VERIFIED statis |
| EC-R4-04 | verify-tag dan --verify-tag tercakup oleh release contract suite; full suite PASS | PASS lokal |
| EC-R4-05 | Negative fixture duplicate YAML key/needs dan env parity R2; full suite PASS | PASS |
| EC-R4-06 | stdlib-fallback dengan yaml diblokir: SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 EXIT=0 | PASS |

## Gate

Seluruh ID dalam cakupan memiliki bukti; tidak ada BLOCKED_UNDEFINED_ID dan tidak ada IMPL_DEFECT terbuka dari suite final. Approval adalah APPROVED_LOCAL. Publish tetap MANUAL_HANDOFF_REQUIRED dan release.yml tetap CI_CONFIRM_PENDING sampai orkestrator/human menyediakan tuple workflow+trigger+run id+job verdict yang hijau.