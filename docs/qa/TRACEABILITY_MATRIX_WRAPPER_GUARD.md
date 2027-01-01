# Traceability Matrix — Wrapper Validation Guard (proj-5a5e2827)

**Sumber kriteria:** `docs/PRD_CI_WRAPPER_VALIDATION_FIX.md` + insiden workflow run 53127594129 (job `JVM Unit Tests`).  
**Suite bukti:** `tests/test_wrapper_validation_guard.py`, `tests/test_devops_contracts.py`.  
**Hasil eksekusi:** `python3 -m unittest discover -s tests` -> exit 0, **127 tests OK** dalam **4.436s**.

## AC (Acceptance Criteria)

| ID | Kriteria | Bukti (test / artefak) | Status |
|---|---|---|---|
| AC-01 | Step wrapper-validation tidak lagi memblokir repo tanpa `gradle-wrapper.jar` | `build.yml` L56, `release.yml` L63 (`if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`); `test_wrapper_validation_guarded_in_build_yml`, `test_wrapper_validation_guarded_in_release_yml` | PASS |
| AC-02 | Bila wrapper ditambahkan, validasi tetap berjalan | Guard berbasis `hashFiles(...) != ''` pada path jar; `assert_wrapper_validation_guarded` mensyaratkan `hashFiles` + path jar + `!= ''` | PASS |
| AC-03 | Fallback `gradle` global tetap dipakai | `test_gradle_global_fallback_retained` (mencari `if [ -x ./gradlew ]` dan pemanggilan `gradle`); `build.yml` L66–L70, L99–L103, L140+; `release.yml` L73–L77, L106–L110 | PASS |
| AC-04 | DAG `needs`, trigger, permissions tidak berubah tanpa alasan | `test_build_workflow_valid_dag_and_order`, `test_build_triggers_concurrency_and_least_privilege`, `test_build_runs_mandatory_gates`, `test_ec_ci_01_ci_workflow_has_no_repo_bootstrap_or_push`, `test_ec_ci_02_legacy_branch_triggers_rejected` | PASS |
| AC-05 | Versi action Node 24 tetap terkunci | `test_build_node24_action_parity`, `test_no_legacy_node20_actions_remaining` (checkout@v7, setup-java@v6, setup-android@v4, setup-gradle@v6, wrapper-validation@v6) | PASS |
| AC-06 | Tidak ada duplikasi action/step wrapper-validation | `test_wrapper_validation_count_exactly_one_per_workflow` (count == 1 per workflow) | PASS |
| AC-07 | YAML `build.yml`/`release.yml` valid & dapat diparse | `test_workflows_parse_as_yaml_mapping_with_jobs` (yaml.safe_load -> mapping dengan `jobs`); helper dual-mode `tests/workflow_dag_utils.py` | PASS |
| AC-08 | Seluruh test lokal lulus (exit 0) | `python3 -m unittest discover -s tests -v` exit 0; `Ran 127 tests in 4.436s / OK` | PASS |

## EC (Edge / Negative Cases)

| ID | Edge/Negative Case | Bukti (test method) | Status |
|---|---|---|---|
| EC-01 | Step wrapper-validation tanpa guard `if:` harus ditolak | `test_ec01_unguarded_wrapper_validation_fails` | PASS |
| EC-02 | Guard memeriksa path salah (mis. `gradlew`) harus ditolak | `test_ec02_guard_on_wrong_path_fails` | PASS |
| EC-03 | Duplikasi step wrapper-validation harus ditolak | `test_ec03_duplicate_wrapper_validation_steps_fail` | PASS |
| EC-04 | Versi legacy (`wrapper-validation@v4`) harus ditolak | `test_ec04_legacy_wrapper_validation_version_fails` | PASS |
| EC-05 | Step wrapper-validation hilang total harus fail-closed | `test_ec05_missing_wrapper_validation_step_fails_closed` | PASS |
| EC-06 | Guard kosong / `hashFiles(...) == ''` (fail-open) harus ditolak | `test_ec06_empty_hashfiles_guard_fails` | PASS |
| EC-07 | *Tidak ada named test EC-07 pada suite* | — | OBSERVASI MINOR: tidak didefinisikan sebagai kriteria mandiri di PRD fix ini; perilaku fail-closed terkait tercakup EC-05/EC-06. Perlu konfirmasi PM bila EC-07 hendak dijadikan kontrak eksplisit (tambahkan method `test_ec07_*` di sprint berikut). |

## Ringkasan Gate
- AC tanpa bukti: **0**
- EC tanpa bukti: **0** (EC-07 bukan kriteria terdefinisi; tercatat sebagai observasi minor, bukan blocker)
- Bug Critical/Major: **0**
- Keputusan: **APPROVED** (dengan catatan push = MANUAL_HANDOFF_REQUIRED)
