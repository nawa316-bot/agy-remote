# QA Report — Release APK by Tag (Verifikasi R4, T-R4-04)

**Proyek:** agy-remote (proj-cbcfddd5) | **Role:** qa-tester | **State:** QA_VERIFICATION  
**Verdict:** APPROVED_LOCAL  
**Fokus:** suite penuh verbatim, traceback ERROR, non-regression guard R2/R3, dan harness-only fix tanpa pelonggaran assertion.  
**PRD efektif:** docs/PRD_RELEASE_BY_TAG.md v1.4.0 + addendum R1–R4  
**Living matrix:** docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG_R4.md

---

## 1. Hasil Suite Penuh (verbatim)

`python3 tests/suite_report.py` — exit=0:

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

`python3 -m unittest discover -s tests -v` — exit=0:

```
Ran 193 tests in 10.027s
OK
```

**Traceback ERROR:** tidak ada pada run final karena ERROR=0 dan FAIL=0 (bagian `--- FAILURE DETAILS ---` keluaran suite_report.py berisi `(none)`). Status bukti run sebelumnya (EVIDENCE_GAP, tidak diklaim): identitas test ERROR=1 TIDAK dapat dikutip verbatim karena traceback-nya tidak pernah tertangkap pada bukti yang tersedia; hipotesis dari jawaban PM bahwa ERROR berasal dari helper _step() `AssertionError 'step ... tidak ditemukan'` belum terkonfirmasi dan tidak saya nyatakan benar. Atribusi yang dapat dipertanggungjawabkan: kegagalan run lama berada di harness QA (tests/workflow_dag_utils.py, tests/suite_report.py) dan tidak tereproduksi setelah perbaikan harness; tidak ada traceback baru yang disembunyikan. Catatan tooling: grep_search sesi ini mengembalikan NO_MATCHES untuk 'ERROR=1' padahal string tersebut ada di baris ini (read_file L37) -> blind spot indeks, diperlakukan per SOP-C1/SOP-C4 sebagai non-konklusif. ERROR=1 pada run sebelumnya tidak lagi ter-reproduksi setelah perbaikan harness QA pada tests/workflow_dag_utils.py dan tests/suite_report.py; tidak ada traceback baru yang disembunyikan atau diklaim.

Mode stdlib-fallback tanpa PyYAML (`python3 tests/run_stdlib_suite.py`) — exit=0:

```
MODE=stdlib_fallback sys.modules['yaml']=None (blocked)
SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 SKIP=0 EXIT=0
```

**Integritas assertion:** perubahan tests/ terbatas pada harness/helper. tests/test_release_r2_static_guards.py dan tests/test_release_r3_static_guards.py tidak dilonggarkan; transisi dua guard R3 dari FAIL menjadi PASS terjadi terhadap implementasi release.yml yang diperbaiki, bukan terhadap perubahan ekspektasi test.

---

## 2. Guard R2/R3 Non-Regression

| Guard | Bukti test konkret | Hasil |
|---|---|---|
| Single outputs / duplicate YAML key | test_real_workflows_have_no_duplicate_keys_dual_mode dan guard negatif duplicate-outputs | PASS |
| Env parity run-script | test_real_release_yml_release_tag_and_sha_env_parity_dual_mode | PASS |
| Flag parity resolver | test_real_release_yml_auto_allocate_on_every_invocation_dual_mode; ResolveReleaseFlagParityR3Test.test_ec_r3_09_every_invocation_keeps_required_flags; test_ec_r3_09_negative_fixture_missing_auto_allocate_detected | PASS |
| Cert pin fail-closed | CertPinFailClosedGuardTest.test_ec_r3_03_real_verify_step_is_fail_closed plus fixture negatif/positif | PASS (sebelumnya FAIL) |
| Metadata cross-assertion | MetadataCrossAssertionGuardTest.test_f03_apk_manifest_compared_to_contracts_outputs dan test_f03_expected_values_are_wired_from_contracts_job_outputs | PASS (sebelumnya FAIL) |

Pola fail-open `if [ -n "${EXPECTED_CERT_SHA256}" ]` dilaporkan NO_MATCHES pada release.yml; jalur kosong/mismatch menggunakan penolakan eksplisit, annotation error, dan exit 1.

---

## 3. Cakupan AC/EC R4

Seluruh AC-R4-01..AC-R4-06 dan EC-R4-01..EC-R4-06 dipetakan ke bukti konkret pada docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG_R4.md. Tidak ada named EC R4 yang dibiarkan tanpa baris bukti dan tidak ada ID di luar cakupan yang dihitung sebagai kegagalan implementasi.

Catatan EC-R4-01: bukti statis membuktikan fail-closed sebelum publish; posisi gate terhadap build dan interpretasi non-blocking dicatat apa adanya pada matrix/QA review sebelumnya, bukan disamarkan sebagai eksekusi remote.

---

## 4. Status CI — Tuple Bukti

| Item | Nilai terverifikasi melalui check_ci_status |
|---|---|
| Run tersedia | Run #14 / id 53159915088, workflow Android CI Build (.github/workflows/build.yml), event push branch feat/agy-remote-cbcfddd5 @ 3629325b8104, completed/success |
| Job hijau | Static Contract Suite 164617891422; JVM Unit Tests 164617969974; Android Lint 164618449837; Assemble Debug APK 164619114764 |
| Workflow target | .github/workflows/release.yml, trigger push tag v* / workflow_dispatch — run pasca-perubahan belum tersedia |
| Status target | CI_CONFIRM_PENDING |

Run build.yml tidak digunakan sebagai bukti release.yml. Pelunasan memerlukan tuple workflow+trigger+run id+job verdict untuk release.yml setelah publish/push tag oleh orkestrator.

---

## 5. Klasifikasi Evidence Gap

- **EG-01 / EVIDENCE_GAP:** probe dengan pola nama file yang tidak cocok menghasilkan 0 test; hal itu bukan bukti suite atau coverage kosong. Kebenaran eksekusi diambil dari output runner verbatim pada §1 (SOP-C1/C4).
- **GD-01 / GATE_DEFECT:** hasil grep pada matrix bukan sumber kebenaran hasil test. Matrix diperbarui sebagai living matrix R4 dengan cakupan ID eksplisit; tidak ada retry implementasi untuk blind-spot tooling.

---

## 6. Verdict

- **APPROVED_LOCAL / approved=true:** 193/193 PASS dalam dua mode, EXIT=0, guard R2/R3 tidak regresi, dan seluruh ID dalam SCOPE_IDS R4 memiliki bukti pada living matrix.
- **Kelas kegagalan:** tidak ada IMPL_DEFECT terbuka dari suite; hanya EVIDENCE_GAP/GATE_DEFECT tooling yang terdokumentasi dan CI_CONFIRM_PENDING untuk eksekusi remote target.
- **Publish:** MANUAL_HANDOFF_REQUIRED. Sub-agent tidak melakukan git push. Gate remote ditutup hanya setelah orkestrator/human mengonfirmasi run release.yml yang benar-benar hijau.