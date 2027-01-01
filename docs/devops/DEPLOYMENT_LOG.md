# Deployment & Verification Log — AGY Remote (`agy-remote`)

**Project:** `agy-remote` (`proj-41e685d5`)  
**Target Version:** `1.0.0` (`versionCode: 1`, `applicationId: com.agy.remote`)  
**Stage:** `DEPLOY_PROD` (Sandbox Verification Complete — Production Publish Gated by CI & Human Approval Gate #2)  
**Owner:** DevOps / SRE Engineer  
**Reference:** `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`

---

## 0. CI Wrapper-Validation Guard (proj-5a5e2827 — Incident run 53127594129)

Fix kegagalan step `gradle/actions/wrapper-validation@v6` pada repo tanpa `gradle/wrapper/gradle-wrapper.jar`: guard `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` di `build.yml` & `release.yml`, fallback `gradle` global tetap, kontrak test fail-closed `tests/test_wrapper_validation_guard.py`. Detail, bukti verifikasi, dan status git: `docs/devops/DEPLOYMENT_LOG_WRAPPER_GUARD.md`.

## 1. Deliverables Implemented (ADR-006 Compliance)

| File | Purpose | Status |
|---|---|---|
| `app/proguard-rules.pro` | Targeted R8/ProGuard keep rules (no wildcard `-keep class **`, no `-dontwarn **`, no `JavascriptInterface` rule) | CREATED |
| `.github/release-versions.json` | Reviewed monotonic `versionCode` floor & per-tag reservation (`v1.0.0 -> 1`) | CREATED |
| `.github/scripts/resolve_release.py` | Strict SemVer tag parser, monotonic floor checker, fail-closed `output-metadata.json` validator | CREATED |
| `.github/workflows/build.yml` | 4-job CI DAG (`contracts -> unit -> lint -> assemble-debug`), `contents: read`, `cancel-in-progress: true` | CREATED |
| `.github/workflows/release.yml` | 6-job Release DAG (`contracts -> unit -> lint -> assemble-release -> verify-metadata -> publish`), `cancel-in-progress: false`, `contents: write` scoped strictly to `publish` under protected `production-release` environment (Gate #2) | CREATED |
| `tests/workflow_dag_utils.py` | Single-owner shared YAML subset parser, DAG validator & GitHub Actions `effective_permissions` helper | CREATED |
| `tests/test_devops_contracts.py` | Static contract tests for workflows, DAG, least-privilege permissions, version parity, and ProGuard rules | CREATED |
| `docs/devops/RELEASE_AND_ROLLBACK.md` | Release runbook, signing secret requirements, and Android rollback procedures | CREATED |

---

## 2. Execution Matrix (Explicit Separation of Statuses)

### 2.1 `EXECUTED` (Sandbox Verified — Actual `exit=0` Evidence)

| Step | Command | Actual Sandbox Result | Status |
|---|---|---|---|
| Full Static Contract Suite (DevOps + QA + Security) | `python3 -m unittest discover -s tests -v` | `exit=0` (`duration_ms=366`) — 15/15 `test_devops_contracts.py` PASS, 25/25 `test_qa_contracts.py` PASS, all `test_security_contracts.py` PASS | **EXECUTED (PASS)** |
| Release Resolver Smoke Check | `python3 .github/scripts/resolve_release.py --tag v1.0.0` | `exit=0` (`duration_ms=105`) — `{"tag": "v1.0.0", "application_id": "com.agy.remote", "version_name": "1.0.0", "version_code": 1}` | **EXECUTED (PASS)** |

### 2.2 `AUTOMATED_BY_GITFLOW` (Handled by `orchestrator/gitflow.py`)

> Per DevOps boundary rules, `git checkout -b`, `git commit`, `git push`, and `gh pr create` are **NOT** run manually in sandbox.

| Step | Owner | Status |
|---|---|---|
| Feature/release branch creation, commit (`nawa316-bot`), push, and Pull Request creation | `orchestrator/gitflow.py` (post Final PM Sign-off) | AUTOMATED_BY_GITFLOW |

### 2.3 `MANUAL_HANDOFF_REQUIRED` (Environment / Gate #2 Blockers)

#### A. Response to Architect: Gradle Wrapper & Build/Test/Lint Execution Status
- **Status of Gradle Wrapper:** `gradle/wrapper/gradle-wrapper.properties` (Gradle `8.9`, `validateDistributionUrl=true`) is present, **however** `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` are **NOT** present in the workspace because the sandbox lacks JDK 17, Gradle, Android SDK 35, and outbound network access to download `gradle-wrapper.jar`.
- **CI Path Implemented (Unblocked Today):** Both `.github/workflows/build.yml` and `.github/workflows/release.yml` configure **JDK 17 (`temurin`)**, **Android SDK 35 (`platforms;android-35`, `build-tools;35.0.0`)**, and **`gradle/actions/setup-gradle@v4` with `gradle-version: "8.9"`** alongside `gradle/actions/wrapper-validation@v4`. The workflows automatically use `./gradlew` when present and fall back to `gradle` (8.9) until the wrapper binaries are committed.
- **Copy-Paste Handoff Command to Commit Official Gradle 8.9 Wrapper Locally:**
  ```bash
  gradle wrapper --gradle-version 8.9 --distribution-type bin
  chmod +x gradlew
  ./gradlew testDebugUnitTest lintDebug assembleDebug --stacktrace
  ```

#### C. Bootstrap Publish Repository ke GitHub (proj-80a20403 — Manual Operator)

> **Status:** `MANUAL_HANDOFF_REQUIRED`. Sandbox memblokir `git push` (exit=126 SANDBOX_DENIED) dan CLI `gh` (exit=126). Pembuatan repo GitHub **tidak** diotomatiskan di `build.yml` (ADR-006 §2 least-privilege + chicken-and-egg; lihat `docs/review/ARCHITECT_REVIEW_CI_TRIGGER.md` §3). Branch/commit/push/PR rutin tetap `AUTOMATED_BY_GITFLOW`.

1. Buat repo & pasang remote (idempoten — EC-CI-02):
   ```bash
   gh repo create <owner>/agy-remote --public --source=. --remote=origin
   # atau: git remote add origin git@github.com:<owner>/agy-remote.git
   git remote set-url origin https://github.com/<owner>/agy-remote.git   # bila origin sudah ada, jangan hapus riwayat
   git checkout -b main                                                  # default branch WAJIB `main`
   git push -u origin main                                               # memicu run pertama build.yml (push main)
   git push origin --tags                                                # opsional: tag SemVer -> release.yml (Gate #2)
   ```
2. Verifikasi: tab **Actions** -> run pertama `Android CI Build` (job `contracts -> unit -> lint -> assemble-debug`).
3. Aktifkan branch protection `main` dengan required status check `Android CI Build` (setelah run pertama terdaftar).

---

### MANUAL_HANDOFF_REQUIRED — Publish Repo & Aktivasi CI (proj-80a20403)

Status: **MANUAL_HANDOFF_REQUIRED** (bukan EXECUTED; `git push`, `gh` diblokir di sandbox dengan SANDBOX_DENIED exit 126).
Dokumen lengkap + perintah siap-salin: `docs/devops/PUBLISH_HANDOFF.md`.

1. `gh auth login && gh auth status`
2. `gh repo create <owner>/agy-remote --public --source=. --remote=origin` (atau `git remote add origin git@github.com:<owner>/agy-remote.git`; bila `origin` sudah ada gunakan `git remote set-url origin <url>` — EC-PUB-02)
3. `git branch -M main && git push -u origin main`
4. Tunggu run pertama workflow `Android CI Build` (DAG `contracts -> unit -> lint -> assemble-debug`), lalu aktifkan branch protection `main` dengan required status check `Android CI Build` (lihat `docs/devops/PUBLISH_HANDOFF.md` §1.4)
5. Maintanabilitas (next commit, butuh JDK 17 + internet): `gradle wrapper --gradle-version 8.9` lalu commit `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` — fallback `gradle/actions/setup-gradle@v4` dipertahankan sampai wrapper ter-commit.

Catatan status: perubahan file repo (`.github/workflows/build.yml`, `tests/test_devops_contracts.py`, dokumen ini) berstatus **EXECUTED/terkunci test**; commit & PR berstatus **AUTOMATED_BY_GITFLOW** (menunggu Final PM Sign-off); langkah 1-5 di atas berstatus **MANUAL_HANDOFF_REQUIRED**.
4. Kredensial: butuh PAT/SSH key + hak owner repo dari human (EC-CI-05); `gh auth login` tidak dijalankan di sandbox dan tidak ada token/secret yang disimpan di repository.

Ringkasan trigger `.github/workflows/build.yml` (proj-80a20403):

| Event | Filter | Catatan |
|---|---|---|
| `push` | `branches: [main]` | Termasuk push hasil merge PR ke `main` |
| `pull_request` | `branches: [main]`, `types: [opened, synchronize, reopened]` | Validasi pra-merge; tanpa `pull_request_target` |

- `develop`, `feat/**`, `fix/**` dihapus (AC-CI-02). DAG 4-job, `concurrency: build-${{ github.workflow }}-${{ github.ref }}` (`cancel-in-progress: true`), dan `permissions: contents: read` (workflow + 4 job) **tidak berubah**.
- **D-CI-01 (FINAL — dikonfirmasi Architect, terkunci):** resolusi AC-CI-03/AC-CI-04 = `on.push.branches: [main]` + `on.pull_request.branches: [main]` dengan `types: [opened, synchronize, reopened]`, **TANPA** `pull_request.closed` (merge ke `main` sudah tercakup oleh `push` ke `main`; mencegah build penuh ganda) dan **TANPA** `pull_request_target` (EC-CI-04). Penambahan `pull_request.closed` di kemudian hari **dilarang tanpa ADR baru**.
- **Branch protection context (wajib persis):** nama job/status check `build.yml` harus **`Android CI Build`** agar `contexts` required status check valid; perubahan nama job = breaking change branch protection.
- **Single parser:** validasi DAG/trigger pada seluruh test hanya memakai modul bersama `tests/workflow_dag_utils.py` (tidak boleh ada parser duplikat/divergen di `test_devops_contracts.py` atau `test_qa_contracts.py`).
- **Publish-first handoff (proj-80a20403, MANUAL_HANDOFF_REQUIRED):** bootstrap repo tetap di luar workflow (EC-CI-01/EC-CI-05). Jalankan `docs/devops/PUBLISH_HANDOFF.md` §1.1–§1.4, atau — bila repo sudah ada — fallback **Opsi B**: `git remote add origin https://github.com/<owner>/agy-remote.git`. Workflow tidak akan pernah dieksekusi sebelum repo ter-publish.
- **Follow-up maintainability (belum dieksekusi, handoff):** commit `gradlew` + `gradle/wrapper/gradle-wrapper.jar` versi Gradle 8.9 agar fallback `gradle/actions/setup-gradle@v4` dapat disederhanakan.
- **Catatan verifikasi:** `python3 -m unittest discover -s tests -v` dijalankan sebagai peran **devops** -> **exit=0 (PASS)**; kegagalan `exit=126` pada log sebelumnya berasal dari pembatasan sandbox role **architect** (`SANDBOX_DENIED binary 'python3' is not allowed for role 'architect'`), bukan kegagalan kode maupun contract test.

#### B. GitHub Actions Environments & Secrets Setup (Required Before First Release Tag)
1. Create GitHub Environment **`release-signing`** with secrets:
   - `AGY_KEYSTORE_BASE64` (base64-encoded release `.jks` / `.keystore`)
   - `AGY_KEYSTORE_PASSWORD`
   - `AGY_KEY_ALIAS`
   - `AGY_KEY_PASSWORD`
2. Create GitHub Repository Variable (recommended):
   - `AGY_RELEASE_CERT_SHA256` (trusted SHA-256 certificate fingerprint verified by `apksigner verify --print-certs`)
3. Create GitHub Environment **`production-release`** with **Required Reviewers** enabled to enforce **Human Approval Gate #2** before the `publish` job executes.

#### C. Physical-Device Gate #2 Smoke Matrix (Mandatory Before `production-release` Approval)
Production release (`publish` job) **MUST NOT** be approved until QA/operator records evidence on physical devices (priority: **Android 5.0–7.0 API 21–24** and **Android 13–15 API 33–35**) for:
- **QA Smoke Matrix:** `SM-01` .. `SM-15` (see `docs/qa/QA_REPORT.md` §4 and `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md` §6)
- **Security Smoke Matrix:** `SM-SEC-01` .. `SM-SEC-05` (see `docs/security/SECURITY_AUDIT_ADDENDUM.md` §6)
- **Release APK Parity (SM-10 / SM-13):** Verify `com.agy.remote`, `versionName=1.0.0`, `versionCode=1`, R8/ProGuard stability, SHA-256 match with `agy-remote-release-candidate`, and clean fresh-install + upgrade-install behavior.

---

## 3. Release Candidate Metadata Ledger

| Tag | Version Name | Version Code | Candidate APK SHA-256 | Signing Verification | Gate #2 Verdict |
|---|---|---|---|---|---|
| `v1.0.0` | `1.0.0` | `1` | _PENDING (CI `assemble-release`)_ | _PENDING (`apksigner`)_ | _PENDING (Human Approval Gate #2)_ |

### 3.1 Merge-Safety Resolution — PR `feat(proj-1add1ead): agy remote` (proj-2f6ce721)

**Verifikasi DevOps (EXECUTED, semua exit=0 kecuali push yang diblokir sandbox):**

| Pemeriksaan | Perintah | Hasil |
|---|---|---|
| Basis riwayat (ancestor main) | `git merge-base main HEAD` | `0187213d6977243bfac504d0d5b22d14f20fe9c2` = tip `main` (exit=0) |
| Fast-forward safety | `git merge-base --is-ancestor origin/feat/agy-remote-1add1ead HEAD` | exit=0 (`origin` 8610c35 ancestor dari HEAD) |
| Full unittest | `python3 -m unittest discover -s tests` | `Ran 110 tests in 1.329s` — **OK**, exit=0 |
| Prepublish scan | `python3 security/prepublish_scan.py` | exit=0, `SECRET/HYGIENE FINDINGS: none`, `tracked_sandbox_logs=0`, `history_sandbox_logs_entries=0`, `suppressed_fixture_matches=1` (fixture sah `BookmarkUrlValidatorTest.kt:59`) |
| Push branch | `git push origin feat/agy-remote-1add1ead` | **exit=126** `SANDBOX_DENIED: Git subcommand 'push' is blocked in sandbox.` -> **MANUAL_HANDOFF_REQUIRED** |

**Keputusan:** jalur rebase/force-push TIDAK dipakai; riwayat branch sudah linear di atas tip `main` sehingga cukup push fast-forward (`tanpa --force`). Status push = MANUAL_HANDOFF_REQUIRED; perintah handoff siap-salin ada di `docs/devops/HANDOFF_MERGE_SAFETY_2f6ce721.md` §3. Tidak ada deploy ke produksi pada langkah ini (Human Approval Gate #2 tidak terpicu).



- **EXECUTED (exit=0):** rewrite riwayat branch selesai; `git merge-base main HEAD` = tip `main` (`0187213...`), riwayat linear, tidak ada unrelated histories. `git merge-base --is-ancestor origin/feat/agy-remote-1add1ead HEAD` exit=0 sehingga push bersifat fast-forward (tanpa `--force`).
- **EXECUTED (exit=0):** `python3 -m unittest discover -s tests` -> **110 tests OK** (0.974s).
- **EXECUTED (exit=0):** `python3 security/prepublish_scan.py` -> `SECRET/HYGIENE FINDINGS: none`, `tracked_sandbox_logs=0`, `history_sandbox_logs_entries=0`, `suppressed_fixture_matches=1` (fixture sah di `BookmarkUrlValidatorTest.kt:59`).
- **AUTOMATED_BY_GITFLOW:** commit & push final branch serta update PR ditangani `orchestrator/gitflow.py`; artefak baru `docs/review/ARCHITECT_REVIEW_MERGE_SAFETY_2f6ce721_R3.md` masih untracked dan akan di-commit oleh GitFlow.
- **MANUAL_HANDOFF_REQUIRED (jika sandbox menolak `git push`):** jalankan `git push origin feat/agy-remote-1add1ead` (fast-forward, tanpa `--force`), lalu QA verifikasi `python3 -m unittest discover -s tests` exit 0 sebelum squash-merge PR. Detail: `docs/devops/HANDOFF_MERGE_SAFETY_2f6ce721.md`.

---

## 4. Verification Addendum (proj-80a20403 — Final DevOps Pass)

**Ringkasan status:** workflow CI `build.yml` = **EXECUTED (terkunci test)**; publikasi repo ke GitHub = **MANUAL_HANDOFF_REQUIRED** (sandbox memblokir `git push` dan `gh` dengan `SANDBOX_DENIED` exit=126) — lihat `docs/devops/PUBLISH_HANDOFF.md`.

### 4.1 `EXECUTED` (exit=0 aktual)

| Step | Command | Hasil |
|---|---|---|
| Full static contract suite (DevOps + QA + Security) | `python3 -m unittest discover -s tests` | `exit=0` — **Ran 91 tests ... OK** (`0.205s`) |
| Release resolver parity check | `python3 .github/scripts/resolve_release.py --tag v1.0.0` | `exit=0` — `version_name=1.0.0`, `version_code=1`, `application_id=com.agy.remote` |

### 4.2 `AUTOMATED_BY_GITFLOW`

- Commit branch + Pull Request untuk `.github/workflows/build.yml`, `tests/test_devops_contracts.py`, dan dokumen handoff ditangani `orchestrator/gitflow.py` setelah Final PM Sign-off. DevOps tidak menjalankan `git commit` / `git push` / `gh pr create` di sandbox.

### 4.3 `MANUAL_HANDOFF_REQUIRED` — Publish-First (wajib sebelum workflow bisa berjalan)

GitHub Actions hanya aktif setelah repo dipublikasikan (chicken-and-egg; EC-CI-01/EC-CI-05). Publikasi repo **tidak** diotomatiskan di dalam `build.yml` (least-privilege).

1. `gh auth login && gh auth status`
2. `gh repo create <owner>/agy-remote --public --source=. --remote=origin`
   (alternatif: `git remote add origin git@github.com:<owner>/agy-remote.git`)
3. `git branch -M main && git push -u origin main` -> memicu run pertama `Android CI Build` (`push[main]`)
4. Verifikasi tab Actions: DAG `contracts -> unit -> lint -> assemble-debug` hijau
5. Aktifkan branch protection `main` dengan required status check persis `Android CI Build` (`PUBLISH_HANDOFF.md` §1.4)
6. Opsional rilis: `git push origin --tags` (tag SemVer) -> `release.yml`, wajib approval Environment `production-release` (Human Approval Gate #2)

### 4.3.1 Publikasi Repo `agy-remote` sebagai PUBLIC (`proj-1add1ead`)

| Kategori | Item | Bukti |
|---|---|---|
| `EXECUTED` | Pembaruan dokumen operasional (`PUBLISH_HANDOFF.md` & `DEPLOYMENT_LOG.md`): seluruh perintah siap-salin kini memakai `gh repo create <owner>/agy-remote --public ...` | edit file di repo + verifikasi grep dokumen `docs/devops` -> nol sisa flag non-publik |
| `EXECUTED` | Full static contract suite (DevOps + QA + Security) | `python3 -m unittest discover -s tests -v` -> `exit=0` (lihat §4.1) |
| `BLOCKED` (sandbox) | `gh repo create`, `gh repo view`, `git push` tidak dapat dieksekusi di sandbox | `SANDBOX_DENIED` exit=126 untuk subcommand git/gh; role `devops` tidak diizinkan menjalankan `gh` maupun `git push` |
| `MANUAL_HANDOFF_REQUIRED` | Publikasi repo PUBLIC, push `main`, aktivasi branch protection | perintah siap-salin di bawah + `PUBLISH_HANDOFF.md` §1.2-§1.4 |
| `AUTOMATED_BY_GITFLOW` | Commit & Pull Request perubahan dokumen ini | `orchestrator/gitflow.py` setelah Final PM Sign-off |

Perintah operator (copy-paste, idempoten EC-PUB-01/EC-PUB-02, tanpa `--force` — EC-PUB-05):

```bash
# 1) Pra-publikasi (EC-PUB-04) — wajib hijau & bersih sebelum repo dibuka publik
python3 -m unittest discover -s tests -v
git status --short && git ls-files | grep -Ei '\.(jks|keystore)$|\.env$' || echo 'no sensitive tracked files'

# 2) Autentikasi
gh auth login && gh auth status

# 3) Buat repo PUBLIC bila belum ada, atau ubah visibility bila sudah ada
gh repo view <owner>/agy-remote --json name,visibility,url \
  || gh repo create <owner>/agy-remote --public --source=. --remote=origin \
       --description "AGY Remote — Android WebView client"
gh repo edit <owner>/agy-remote --visibility public --accept-visibility-change-consequences

# 4) Sinkronkan remote origin secara idempoten
gh repo view <owner>/agy-remote --json name,visibility,url
git remote -v
git remote set-url origin https://github.com/<owner>/agy-remote.git   # atau git remote add origin ...

# 5) Push branch main (tanpa --force)
git branch -M main && git push -u origin main
```

Status visibility `PUBLIC` wajib dibuktikan via `gh repo view --json name,visibility,url` (`exit=0`) sebelum baris ini boleh diubah menjadi `EXECUTED`.

### 4.4 Kontrak Trigger CI (D-CI-01, FINAL — terkunci di `tests/test_devops_contracts.py`)

| Event | Filter | Catatan |
|---|---|---|
| `push` | `branches: [main]` | Termasuk push hasil **merge PR ke main** |
| `pull_request` | `branches: [main]`, `types: [opened, synchronize, reopened]` | Validasi pra-merge; **tanpa** `pull_request.closed` dan **tanpa** `pull_request_target` |

- Workflow: `.github/workflows/build.yml` (`name: Android CI Build`), 4-job DAG, `permissions: contents: read`, `concurrency: build-${{ github.workflow }}-${{ github.ref }}` (`cancel-in-progress: true`).
- Penambahan `pull_request.closed` di kemudian hari dilarang tanpa ADR baru (mencegah build penuh ganda).
