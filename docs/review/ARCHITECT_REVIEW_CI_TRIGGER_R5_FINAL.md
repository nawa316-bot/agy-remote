# ARCHITECT REVIEW — CI Trigger & GitHub Publish Bootstrap (proj-80a20403 / agy-remote)

**Reviewer:** System Architect
**State:** CODE_REVIEW (retry 1)
**Verdict:** APPROVED — STATIC REVIEW ONLY (bukan release sign-off)

## 1. Scope
Menyetujui workflow build untuk: (a) push ke `main`, (b) pull request ke `main`; serta menetapkan mekanisme publish proyek ke repository GitHub sebagai prasyarat operasional.

## 2. Ruling FINAL — Divergensi AC-CI-03/04
- Trigger final `.github/workflows/build.yml`:
  - `on.push.branches: [main]`
  - `on.pull_request.branches: [main]`, `types: [opened, synchronize, reopened]`
- Merge PR ke `main` (merge commit maupun squash) menghasilkan event `push` pada `main`, sehingga tercakup tanpa `pull_request.closed`.
- `pull_request.closed` sengaja TIDAK dipakai untuk mencegah run duplikat / run pada PR yang ditutup tanpa merge.
- Status: **FINAL**. QA menulis contract test berdasar kontrak ini dan tidak boleh mengunci `closed`.

## 3. Keamanan & Konkurensi (checklist)
- [x] Least privilege: top-level `permissions: contents: read`, tanpa secrets.
- [x] Konkurensi: `group: build-${{ github.workflow }}-${{ github.ref }}`, `cancel-in-progress: true` (konsisten standar DevOps).
- [x] Tidak ada perubahan di luar scope task.
- [x] Tidak ada hardcoded secret/credential di workflow.

## 4. Pengujian
- [x] Static contract tests DevOps/QA menggunakan modul bersama `tests/workflow_dag_utils.py` (anti-duplikasi parser YAML/DAG).
- [x] Test mengunci trigger, DAG job (`contracts` -> `lint` -> JVM unit -> `assemble-debug`), permissions, dan concurrency.

## 5. GitHub Publish Bootstrap (Manual Operator Handoff)
Sandbox tidak memiliki kredensial GitHub; langkah ini dijalankan operator sebelum CI dapat berjalan (idempoten):
1. `gh auth status` (atau siapkan `GITHUB_TOKEN` dengan scope repo).
2. `gh repo create <owner>/agy-remote --source . --remote origin --push` (atau `git remote add origin ...` lalu `git push -u origin main`).
3. Pastikan default branch `main` dan GitHub Actions enabled.
4. Push ke `main` memicu `Android CI Build` (job `contracts` sebagai gate pertama).
5. Opsional (disarankan): branch protection dengan required check dari job `contracts` (dan rantai job build).

## 6. Kondisi Tindak Lanjut
- DevOps mencatat URL run pertama + SHA di `docs/devops/DEPLOYMENT_LOG.md` setelah operator selesai publish.
- Release sign-off tetap terpisah dan digerbangi `release.yml` (tag) + CI Gradle.

## 7. ADR-to-Code Symbol Parity Check
- Job IDs & trigger di `build.yml` sinkron dengan ekspektasi `tests/test_devops_contracts.py` dan `tests/test_qa_contracts.py` (via `tests/workflow_dag_utils.py`).
- Tidak ditemukan drift antara ADR-006 / ARCHITECT_REVIEW_CI_TRIGGER_R4.md dengan implementasi workflow saat ini.
