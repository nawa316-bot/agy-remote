# Acceptance Traceability Matrix — proj-bb10f596 (CI Node 24 Fix)

| ID | Acceptance Criteria | Bukti Verifikasi | Status |
|---|---|---|---|
| AC-01 | Build workflow action parity (5 action target) | grep `uses:` di build.yml; test `test_build_node24_action_parity` (belum tereksekusi penuh pada run terakhir karena suite gagal, namun data grep mendukung) | ✅ Terpenuhi (structural) |
| AC-02 | Release workflow action parity (5 action target) | grep `uses:` di release.yml; test `test_release_node24_action_parity`; **namun duplicate upload-artifact@v4** | ⚠️ Gagal sebagian |
| AC-03 | Zero structural & security regression | Tests: `ReleaseWorkflowContractTest`, DAG validation | ❌ Belum diverifikasi lengkap (suite fail) |
| AC-04 | Static contract tests & negative tests | `test_no_duplicate_steps_in_any_job`, `test_legacy_action_negative_fails_closed`, `test_duplicate_step_detection_negative` | ❌ Gagal (duplicate detected) |
| AC-05 | Local verification exit 0 | Perintah `python3 -m unittest discover -s tests -v` | ❌ Exit=1 |
| AC-06 | Deployment log & local commit | `docs/devops/DEPLOYMENT_LOG.md` + commit lokal | ❌ Belum valid (test belum pass) |
| EC-01 | Sisa legacy action gagal | grep/tests `assert_no_legacy_actions` | ✅ Tidak ditemukan legacy (NO_MATCHES) |
| EC-02 | Duplikasi step gagal | `test_no_duplicate_steps_in_any_job` | ❌ Gagal: `assemble-release: duplicate uses actions/upload-artifact@v4` |
| EC-03 | Regresi parameter JDK/Gradle/SDK | Tests di `Node24ActionContractTest` & contract tests | ✅ Tidak ada bukti regresi parameter (berdasarkan grep/structural) |
| EC-04 | Regresi fail-closed guard/permissions | `ReleaseWorkflowContractTest` | ❌ Belum tereksekusi penuh |
| EC-05 | Pelanggaran hygiene & push boundary | `test_public_visibility_contracts.py`, status manual handoff | ✅ Tidak ada bukti pelanggaran; push diblokir sandbox |

**Kesimpulan:** AC-04 dan AC-05 tidak terpenuhi, EC-02 gagal; sign-off QA belum dapat diberikan.
