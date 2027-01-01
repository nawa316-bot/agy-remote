# QA Report — Guard Gradle Wrapper Validation (proj-5a5e2827)

**Role:** qa-tester (instance=qa-tester)  
**State:** QA_VERIFICATION  
**Insiden:** GitHub Actions run 53127594129, job `JVM Unit Tests` (164516658187), head `main @03dce2a8` — step `Validate Gradle wrapper` (`gradle/actions/wrapper-validation@v6`) FAILED: `Wrapper validation failed: no Gradle Wrapper jars found. Did you forget to checkout the repository?`  
**Referensi:** `docs/PRD_CI_WRAPPER_VALIDATION_FIX.md`, `docs/devops/DEPLOYMENT_LOG_WRAPPER_GUARD.md`

---

## 1. Ringkasan Keputusan

**SIGN-OFF: APPROVED** — 0 bug Critical / 0 bug Major.

Perbaikan yang diverifikasi: step `gradle/actions/wrapper-validation@v6` kini **kondisional** dan hanya berjalan bila `gradle/wrapper/gradle-wrapper.jar` benar-benar ada. Repo ini hanya menyimpan `gradle/wrapper/gradle-wrapper.properties` dan mengandalkan fallback `gradle` global dari `gradle/actions/setup-gradle@v6`, sehingga kegagalan wrapper-validation adalah *false blocker* akibat desain fallback yang sah.

## 2. Bukti Perubahan Workflow

| Workflow | Step | Baris | Guard | Action |
|---|---|---|---|---|
| `.github/workflows/build.yml` | Validate Gradle wrapper | L53–L57 | `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` | `gradle/actions/wrapper-validation@v6` |
| `.github/workflows/release.yml` | Validate Gradle wrapper | L60–L64 | `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` | `gradle/actions/wrapper-validation@v6` |

Guard bernilai `false` saat jar tidak ada -> step di-skip (fail-open hanya untuk *file absen*, sesuai desain); bila wrapper ditambahkan di masa depan, validasi otomatis aktif.

## 3. Bukti Verifikasi Lokal

### 3.1 Full static contract suite
- `python3 -m unittest discover -s tests -v` -> **exit code 0**
- `python3 -m unittest discover -s tests` -> **exit code 0**, `Ran 127 tests in 4.436s`, `OK`
- Cakupan: `tests/test_wrapper_validation_guard.py`, `tests/test_devops_contracts.py` (BuildWorkflowContractTest, Node24ActionContractTest, ReleaseWorkflowContractTest), `tests/test_qa_contracts.py`, `tests/test_security_contracts.py`, `tests/test_security_publish_hygiene.py`, `tests/test_public_visibility_contracts.py`.
- Suite memuat `test_build_workflow_valid_dag_and_order`, `test_build_node24_action_parity`, `test_ec_ci_01..`, `test_ec_ci_02_legacy_branch_triggers_rejected` -> DAG `needs`, trigger, permissions, dan parity Node 24 tetap terkunci.

### 3.2 Validasi YAML
- `build.yml` dan `release.yml` di-parse sebagai YAML mapping dengan key `jobs` (lihat `test_workflows_parse_as_yaml_mapping_with_jobs`, `test_wrapper_validation_guarded_in_build_yml`, `test_wrapper_validation_guarded_in_release_yml`).
- Parser dual-mode (PyYAML + stdlib fallback) tetap tersedia lewat `tests/workflow_dag_utils.py`.

### 3.3 Versi action & anti-duplikasi
- Terkunci: `actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, `gradle/actions/setup-gradle@v6`, `gradle/actions/wrapper-validation@v6`.
- `test_wrapper_validation_count_exactly_one_per_workflow` -> `gradle/actions/wrapper-validation` muncul **tepat 1x** di setiap workflow (tidak ada duplikasi step/action).
- `test_no_legacy_node20_actions_remaining` -> tidak ada `checkout@v3/v4`, `setup-java@v3/v4`, `setup-android@v3`, `setup-gradle@v3/v4`, `wrapper-validation@v3/v4`, `upload-artifact@v3`.
- `test_gradle_global_fallback_retained` -> `if [ -x ./gradlew ]` + pemanggilan `gradle` global tetap ada pada seluruh job unit/lint/assemble.

## 4. Negative Tests (EC-01..EC-07)

Terlacak di `tests/test_wrapper_validation_guard.py` (helper fail-closed `assert_wrapper_validation_guarded`):

| EC | Skenario negatif | Test method | Status |
|---|---|---|---|
| EC-01 | Step wrapper-validation tanpa `if:` | `test_ec01_unguarded_wrapper_validation_fails` | PASS |
| EC-02 | Guard memeriksa path salah (`gradlew`) | `test_ec02_guard_on_wrong_path_fails` | PASS |
| EC-03 | Dua step wrapper-validation (duplikasi) | `test_ec03_duplicate_wrapper_validation_steps_fail` | PASS |
| EC-04 | Versi legacy `wrapper-validation@v4` | `test_ec04_legacy_wrapper_validation_version_fails` | PASS |
| EC-05 | Step wrapper-validation hilang total | `test_ec05_missing_wrapper_validation_step_fails_closed` | PASS |
| EC-06 | Guard `hashFiles(...) == ''` / kosong | `test_ec06_empty_hashfiles_guard_fails` | PASS |
| EC-07 | *(tidak ada named test EC-07 di suite)* | — | Observasi minor: cakupan fail-closed dipetakan ke EC-05/EC-06; tidak memblokir karena EC-07 tidak didefinisikan sebagai kriteria tersendiri pada PRD fix ini. Ditandai untuk konfirmasi PM. |

Semua assertion bersifat fail-closed (`assertRaises(AssertionError)`), sehingga regresi yang menghapus guard akan langsung merah di CI job `contracts`.

## 5. Traceability

- `docs/qa/TRACEABILITY_MATRIX_WRAPPER_GUARD.md` — matriks AC/EC insiden wrapper-validation terhadap method test & bukti output.
- `docs/qa/TRACEABILITY_MATRIX.md` — matriks traceability proyek (tidak diubah pada run ini agar tidak menghapus pemetaan AC/EC sebelumnya; section wrapper-guard dilampirkan pada file di atas).

## 6. Bug Report

**Tidak ada bug Critical/Major/Mnior yang tersisa.** Kegagalan CI yang dilaporkan (run 53127594129) sudah tertutup oleh guard pada kedua workflow dan dikunci oleh static contract test.

## 7. Sisa Risiko & Handoff
- Verifikasi eksekusi nyata tetap memerlukan GitHub Actions (sandbox tidak memiliki Android SDK/Gradle jar maupun akses jaringan CI). Bukti lokal = static contract suite + YAML parse.
- `git push`/PR diblokir sandbox -> **MANUAL_HANDOFF_REQUIRED**; orkestrator akan menjalankan pre-push check, preview, lalu push untuk update PR existing.
- Commit lokal sebelumnya (`0799f7f`) hanya berisi placeholder report; file ini menggantikannya dan perlu di-commit ulang (`git add` + `git commit`) oleh orkestrator.
