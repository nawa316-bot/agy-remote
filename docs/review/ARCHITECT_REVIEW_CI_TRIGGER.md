# Architect Review — CI Trigger Refinement & Repository Publish (proj-80a20403)

**Reviewer:** System Architect  
**Scope:** Perubahan `on:` pada `.github/workflows/build.yml` + keputusan "publish repository ke GitHub dulu"  
**Referensi:** ADR-006 §1–§3, PRD_CI_PUBLISH.md, Brief trigger push main / merge PR ke main  
**Verdict:** **APPROVED (DESIGN — STATIC)** dengan checklist implementasi wajib di §5

---

## 1. Analisis Semantik Trigger (Push main vs Merge PR ke main)

GitHub Actions mengeksekusi `push` pada branch target setiap kali PR di-**merge** (merge commit, squash, maupun rebase) karena hasil merge menjadi commit baru di branch tersebut. Karena itu:

- `push` ke `main` = **sudah mencakup** "build ketika merge pull request ke main".
- `pull_request` ke `main` = validasi **sebelum merge** (status check PR).
- `pull_request: closed` **tidak diperlukan** (akan duplikat dengan `push`, dan event `closed` juga terpicu saat PR ditutup tanpa merge).
- `pull_request_target` **DILARANG** (ADR-006 §2: menjalankan kode tidak tepercaya dengan konteks token base repo).

### Kontrak trigger final (terkunci)

```yaml
on:
  push:
    branches: [main]
  pull_request:
    branches: [main]
    types: [opened, synchronize, reopened]
```

Catatan normatif:

1. `push` **di-scope ke `main`** (bukan `**`) agar tidak ada run ganda untuk branch feature yang sudah punya `pull_request`, dan agar kuota CI tidak terbakar.
2. **Jangan menambahkan `paths:`/`paths-ignore:`** pada workflow yang job `contracts/unit/lint/assemble-debug`-nya dijadikan *required status checks*: check yang di-skip akibat `paths` filter berstatus pending dan dapat memblokir merge. Bila efisiensi diperlukan, gunakan `paths` hanya untuk job opsional baru di masa depan.
3. `types` dibatasi ke `[opened, synchronize, reopened]` — deterministik dan tidak terpicu oleh `labeled`/`edited` yang tidak mengubah kode.
4. Default branch repository **wajib** bernama `main` (ditetapkan saat bootstrap repo, lihat §3).

---

## 2. Verifikasi DAG & Least-Privilege terhadap ADR-006

| Item ADR-006 | Kontrak | Status desain |
|---|---|---|
| §1 DAG build | `contracts -> unit -> lint -> assemble-debug` | **TIDAK BERUBAH** — tidak ada job ditambah/digabung |
| §2 concurrency | `build-${{ github.workflow }}-${{ github.ref }}`, `cancel-in-progress: true` | **TIDAK BERUBAH** |
| §2 permissions | workflow & seluruh 4 job = `contents: read`; default deny; tanpa `write-all`; tanpa `secrets.` di build | **TIDAK BERUBAH** |
| §2 release | `release.yml` tetap tag-triggered; hanya job `publish` = `contents: write` + environment `production-release` | **TIDAK BERUBAH** |
| §3 gates | `python3 -m unittest discover -s tests -v` tetap gate pertama sebelum `testDebugUnitTest`, `lintDebug`, `assembleDebug` | **TIDAK BERUBAH** |
| §3 helper | `tests/workflow_dag_utils.py` tetap single-owner DevOps | **TIDAK BERUBAH** |

Kesimpulan: perubahan trigger **tidak menyentuh** DAG maupun permission matrix. Tidak ada temuan blocking.

---

## 3. Keputusan: "Publish repo ke GitHub dulu" (Bootstrap Publish)

**Verdict: BOOTSTRAP MANUAL OPERATOR — tidak diotomatiskan di `build.yml`.**

Alasan arsitektur:

1. **Chicken-and-egg:** workflow hanya bisa berjalan setelah repository ada di GitHub dan berisi commit `.github/workflows/build.yml`. Workflow tidak dapat menjadi prasyarat keberadaan dirinya sendiri.
2. **Least-privilege (ADR-006 §2):** publish repo memerlukan hak pembuatan repo (`admin:org` / `contents: write`). Menaruh izin itu di `build.yml` berarti kode tidak tepercaya dari PR dapat dieksekusi pada konteks berizin tulis → regresi keamanan langsung.
3. **Satu kali saja (idempotent bootstrapping):** membuat repo dan mendorong branch `main` awal adalah operasi operator tunggal, bukan pipeline berulang.

Urutan resmi:

```text
[1] Operator bootstrap (di luar CI)
      gh repo create <owner>/agy-remote --private|--public --source=. --remote=origin
      git checkout -b main        # pastikan default branch = main
      git push -u origin main
[2] Verifikasi run pertama push-main pada tab Actions
[3] Aktifkan branch protection main: required check = workflow build (bila tersedia)
[4] Tag SemVer v1.0.0 -> release.yml (Gate #2 environment production-release)
```

Opsi ditunda (di luar persetujuan siklus ini): menambahkan workflow terpisah `bootstrap-publish.yml` dengan `on: workflow_dispatch`, `environment: repository-bootstrap`, `permissions: { contents: write }` **hanya pada job-nya**, tanpa `pull_request`. Ini hanya boleh ditambahkan bila benar-benar dibutuhkan dan memerlukan update ADR-006 §2 (baris workflow baru).

---

## 4. Kondisi yang Tetap Berlaku untuk `release.yml`

Tidak ada perubahan: tag SemVer ketat `vMAJOR.MINOR.PATCH`, version parity (`-Pagy.versionName`/`-Pagy.versionCode`), `verify-metadata` fail-closed, `publish` di belakang environment `production-release`, R8 mapping tidak pernah dilampirkan ke `gh release create`. Trigger `push.tags` **tidak boleh** diperluas ke `branches`.

---

## 5. Checklist Implementasi Wajib untuk DevOps (gate approval implementasi)

- [ ] `.github/workflows/build.yml` blok `on:` persis sesuai kontrak §1.
- [ ] Tidak ada perubahan DAG: job tetap `contracts`, `unit`, `lint`, `assemble-debug`;
      `needs`: `unit<-contracts`, `lint<-unit`, `assemble-debug<-lint`.
- [ ] `concurrency.group: build-${{ github.workflow }}-${{ github.ref }}`, `cancel-in-progress: true`.
- [ ] Workflow-level dan seluruh job-level `permissions: { contents: read }`; tidak ada `write-all`, `pull_request_target`, `continue-on-error`, maupun `secrets.` di `build.yml`.
- [ ] `tests/test_devops_contracts.py::test_build_triggers_concurrency_and_least_privilege` diperkuat: assert `triggers['push']['branches'] == ['main']`, `triggers['pull_request']['branches'] == ['main']`, dan `pull_request_target` tidak ada (gunakan `tests/workflow_dag_utils.py` sebagai single-owner parser).
- [ ] `python3 -m unittest discover -s tests -v` PASS termasuk `test_qa_contracts.py` dan `test_security_contracts.py`.
- [ ] Catatan bootstrap publish (repo owner/URL, default branch `main`, tanggal, langkah manual) ditulis di `docs/devops/DEPLOYMENT_LOG.md`, terpisah dari bukti perilisan APK (Gate #2 tetap gated).
- [ ] PR tidak memasukkan kredensial/token atau signing material (ADR-006 §4 poin 10).

---

## 6. ADR-to-Code Symbol Parity Check

| Simbol / Kunci | ADR-006 | Kode | Status |
|---|---|---|---|
| `build-${{ github.workflow }}-${{ github.ref }}` | §2 tabel concurrency | `build.yml` `concurrency.group` | selaras (tidak berubah) |
| `release-${{ github.workflow }}-${{ github.ref }}` | §2 | `release.yml` | selaras |
| `contracts -> unit -> lint -> assemble-debug` | §1 diagram | `build.yml` jobs | selaras |
| `contents: read` (4 job build) | §2 per-job matrix | `build.yml` | selaras |
| `environment: production-release` | §2 | `release.yml` job `publish` | selaras |
| `main` sebagai default branch | **belum tertulis** di ADR-006 | implisit dari trigger baru | **action**: tambahkan satu kalimat di ADR-006 §1 bahwa `build.yml` di-scope ke `main` dan default branch wajib `main`.

---

**Kesimpulan:** desain trigger final **disetujui secara statis**; implementasi tetap menunggu PR DevOps yang memenuhi checklist §5. Persetujuan ini bukan sign-off rilis publik (tetap gated oleh CI Gradle + Physical-Device Gate #2).