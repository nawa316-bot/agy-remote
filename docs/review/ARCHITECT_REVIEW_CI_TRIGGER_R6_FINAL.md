# Architect Review — CI Trigger & Publish Gate (R6 FINAL)

**Proyek:** agy-remote (`proj-80a20403`)  
**Reviewer:** System Architect  
**Status:** APPROVED (static sign-off)  
**Referensi:** `PRD_CI_PUBLISH.md`, `.github/workflows/build.yml`, `tests/workflow_dag_utils.py`, `tests/test_devops_contracts.py`, `docs/devops/PUBLISH_HANDOFF.md`, `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`

---

## 1. Verdict

**APPROVED — static contract review.** Sign-off ini TIDAK setara dengan persetujuan rilis publik; rilis tetap gated oleh (a) publish repo + run CI nyata, (b) Human/Operator Gate.

## 2. Resolusi FINAL Divergensi AC-CI-03 / AC-CI-04

| Aspek | Keputusan FINAL | Bukti |
|---|---|---|
| Push trigger | `on.push.branches: [main]` | `build.yml` L4-L5 |
| PR trigger | `on.pull_request.branches: [main]`, `types: [opened, synchronize, reopened]` | `build.yml` L6-L8 |
| `pull_request.closed` | **DILARANG** — merge ke `main` sudah tercakup oleh `push[main]`, sehingga tidak terjadi run ganda | `workflow_dag_utils.py::validate_main_only_triggers` L267-L272 |
| `pull_request_target` | **DILARANG** (risiko secret exposure) | `workflow_dag_utils.py` L250-L251 |
| Branch legacy (`develop`/`feat`/`fix`/`master`) | **DILARANG** | `workflow_dag_utils.py` L274-L277 |

**Pernyataan penutup:** divergensi AC-CI-03/04 **FINAL** pada konfigurasi di atas. Perubahan dikemudian hari (mis. menambah `closed`) wajib melalui ADR/amandemen PRD baru, bukan sekadar edit workflow.

## 3. Publish-First Gate (Manual Handoff)

Brief meminta repo dipublikasikan ke GitHub lebih dulu. Di sandbox peran tidak diizinkan (`SANDBOX_DENIED` exit 126), sehingga statusnya **MANUAL_HANDOFF_REQUIRED** sesuai `docs/devops/PUBLISH_HANDOFF.md`:

1. `gh auth login` -> `gh auth status`
2. `gh repo create <owner>/agy-remote --private --source=. --remote=origin` (Opsi B: `git remote add origin` bila repo sudah ada)
3. `git branch -M main` -> `git push -u origin main`
4. Verifikasi run pertama `Android CI Build` lalu pasang branch protection dengan `required_status_checks.contexts = ['Android CI Build']`

Tanpa langkah ini workflow tidak akan pernah dieksekusi; namun hal ini **tidak menahan** merge PR statis (kontrak sudah dapat diverifikasi offline).

## 4. ADR-to-Code Symbol Parity Check

| Simbol di ADR/Dokumen | Implementasi | Status |
|---|---|---|
| Workflow name `Android CI Build` | `build.yml` L1; dipakai di branch protection contexts | PARITY |
| DAG 4 job `contracts -> unit -> lint -> assemble-debug` | `build.yml` jobs; `workflow_dag_utils.job_needs` | PARITY |
| `concurrency.group: build-${{ github.workflow }}-${{ github.ref }}` | `build.yml` L14 | PARITY (aturan learned proj-95644965) |
| Least privilege `contents: read` | `build.yml` L10-L11; `test_devops_contracts.py` | PARITY |
| Parser tunggal trigger/DAG | `tests/workflow_dag_utils.py` | PARITY (aturan learned proj-f55f268c) |

## 5. Kondisi Approval

1. QA wajib menulis/menjalankan contract test dengan **mengimpor** `validate_main_only_triggers` dan `validate_dag` dari `tests/workflow_dag_utils.py` (bukan menyalin parser).
2. Suite `python3 -m unittest discover -s tests -v` harus hijau sebelum merge; eksekusi dilakukan QA/DevOps karena Architect tidak diizinkan menjalankan binary `python3` (`SANDBOX_DENIED` exit 126).
3. Tidak ada secret/token di repo, log, dokumen, atau workflow.
4. Setelah publish + run CI nyata hijau, update `docs/devops/DEPLOYMENT_LOG.md` dengan ID run sebagai bukti.

## 6. Follow-Up (tidak blocking)

- Commit Gradle wrapper 8.9 (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`) agar fallback `gradle/actions/setup-gradle@v4` bisa disederhanakan.
- `release.yml` tetap jalur rilis terpisah; jangan digabung ke `build.yml`.
