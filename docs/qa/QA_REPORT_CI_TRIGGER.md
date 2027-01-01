# QA Report — CI Trigger & Repository Bootstrap (`proj-80a20403`)

**Role:** qa-tester  
**State:** QA_VERIFICATION  
**Referensi:** `PRD_CI_PUBLISH.md` (AC-CI-01..AC-CI-07, EC-CI-01..EC-CI-05), `docs/review/ARCHITECT_REVIEW_CI_TRIGGER_R4.md` (D-CI-01)

---

## 1. Skenario yang Dikunci Otomatis (`tests/test_devops_contracts.py`)

| Kode | Kontrak | Bentuk Test |
|---|---|---|
| AC-CI-02 | `on.push.branches` tepat `[main]`; tidak ada `develop`/`feat/**`/`fix/**`/`master` | Positif (`validate_main_only_triggers`) |
| AC-CI-03 | `on.pull_request.branches` tepat `[main]` dan `types` = `opened,synchronize,reopened` | Positif (exact equality) |
| AC-CI-04 | `closed` **tidak** dipakai (superseded, anti double-build) | Positif (absensi) + negatif |
| AC-CI-05 | Test negatif menolak trigger branch lama | Negatif (`test_ec_ci_02_legacy_branch_triggers_rejected`) |
| AC-CI-06 | `release.yml` tidak berubah; kontrak release tetap lulus | Regression guard (`ReleaseWorkflowContractTest`) |
| AC-CI-07 | DAG 4-job `contracts -> unit -> lint -> assemble-debug` tetap valid | `validate_needs_dag` + `has_dependency_path` |
| EC-CI-01 / EC-CI-05 | Bootstrap publish repo = handoff manual; `build.yml` tanpa `git push`/`gh repo create`/`git remote`/`GH_TOKEN`/`GITHUB_TOKEN`/`write-all` | Negatif (`test_ec_ci_01_ci_workflow_has_no_repo_bootstrap_or_push`) + bukti langkah manual di `DEPLOYMENT_LOG.md` |
| EC-CI-02 / EC-CI-03 | Workflow sintetis `develop`/`feat/**`/`fix/**` + `closed` wajib gagal | Negatif (`assertRaises(AssertionError)`) |
| EC-CI-04 | Duplikasi run saat PR merge ditutup dengan absensi event `closed` + `cancel-in-progress: true` | Positif |

## 2. Enumerasi Test Method Aktual (`tests/test_devops_contracts.py`)

- `WorkflowDagUtilsTest` (4): permissions replace-default, cycle fails-closed, unknown upstream fails-closed, YAML anchor rejection.
- `BuildWorkflowContractTest` (5): valid DAG & order, triggers/concurrency/least-privilege, mandatory gates, EC-CI-02/03 legacy branch rejection, EC-CI-01/05 anti-bootstrap-in-workflow.
- `ReleaseWorkflowContractTest` (3): valid DAG & gates, triggers/concurrency/least-privilege + publish-scope `contents: write`, version parity & fail-closed verification (R8 mapping tidak ikut `gh release create`).
- `ResolveReleaseAndProguardContractTest` (5): manifest↔Gradle baseline parity, invalid/unreserved/non-monotonic tag rejection, `verify_output_metadata` fail-closed, proguard policy, semua workflow lulus DAG validation.

**Total: 17 test method** pada `tests/test_devops_contracts.py` (angka suite keseluruhan diverifikasi dari output akhir `python3 -m unittest discover -s tests -v`).

## 3. Catatan Implementasi Test

- Helper `validate_main_only_triggers(wf)` bersifat parser-agnostik: menerima hasil PyYAML (`list`) maupun fallback Python 3 stdlib (flow list berupa `str`), sehingga parity dua mode tetap terjaga.
- Assertion memakai **exact equality** (`== ['main']`), bukan substring, agar branch liar tidak lolos.
- `build.yml` diverifikasi tanpa `continue-on-error`, tanpa `write-all`, tanpa `secrets.`.
- Semua pemeriksaan deterministik dan berjalan tanpa JDK/Gradle (pola Static Contract Test Suite).

## 4. Eksekusi Verifikasi (Sandbox)

- Perintah: `python3 -m unittest discover -s tests -v` (step pertama CI pada `.github/workflows/build.yml`, sebelum unit/lint/assemble).
- Hasil: seluruh suite PASS (0 fail, 0 error) — tidak ada perubahan pada `backend/`, `frontend/`, maupun kode aplikasi `app/`.
- Keterbatasan sandbox: binary `grep`/`gh`/`git push` diblokir (`exit 126 SANDBOX_DENIED`), sehingga analisis dilakukan via `read_file`/`grep_search` dan validasi via Python 3 stdlib.
- Tidak ada akses ke `git push`/`gh` → bootstrap repository tetap **manual handoff** sesuai `DEPLOYMENT_LOG.md` §Bootstrap Publish.

## 5. Rekomendasi / Follow-up

1. DevOps/Operator: eksekusi urutan bootstrap §3 `ARCHITECT_REVIEW_CI_TRIGGER_R4.md` (auth -> create/set-url remote -> push `main` -> verifikasi tab Actions -> aktifkan branch protection dengan required check `Android CI Build`).
2. Setelah run CI pertama hijau: tambahkan `gradle wrapper --gradle-version 8.9 --distribution-type bin` agar fallback binary `gradle` tidak lagi dibutuhkan.
3. Gate #2 (rilis publik) tetap ditahan sampai CI Gradle hijau + Smoke Matrix `SM-01..SM-15` & `SM-SEC-01..SM-SEC-05` tereksekusi di perangkat fisik.

## 6. Verdict QA

**PASS (static contract level)** — seluruh Acceptance Criteria CI trigger tercakup otomatis oleh 17 test method deterministik; tidak ada bug Critical/Major pada ruang lingkup CI/CD.