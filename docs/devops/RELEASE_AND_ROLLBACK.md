# Release & Rollback Runbook — AGY Remote (`agy-remote`)

**Project:** `agy-remote` (`proj-41e685d5`)  
**Application ID:** `com.agy.remote`  
**Reference:** `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`

---

## 1. Standard Release Procedure

1. **Reserve Monotonic Version (PR Reviewed):**
   - Update `.github/release-versions.json` to add the new tag (e.g., `"v1.0.1": 2`) with a `versionCode` strictly greater than `lastDistributedVersionCode`.
   - Update `app/build.gradle.kts` default fallback if bumping baseline.
   - Merge PR only after `.github/workflows/build.yml` (`contracts -> unit -> lint -> assemble-debug`) is 100% green.
2. **Tag & Trigger Release Pipeline:**
   ```bash
   git tag -a v1.0.0 -m "Release AGY Remote v1.0.0"
   git push origin v1.0.0
   ```
3. **Automated Pre-Publish Gates (`release.yml`):**
   - `contracts`: runs `python3 -m unittest discover -s tests -v` and `.github/scripts/resolve_release.py`.
   - `unit`: runs `testDebugUnitTest`.
   - `lint`: runs `lintDebug` (0 errors, `NewApi` enforced as error).
   - `assemble-release`: builds R8-minified signed APK with `-Pagy.versionName` & `-Pagy.versionCode`; uploads candidate APK + `output-metadata.json` + SHA-256, and stores R8 `mapping.txt` in restricted internal artifact `agy-remote-r8-mapping-internal`.
   - `verify-metadata`: fail-closed checks on `sha256sum`, `output-metadata.json`, `apkanalyzer` (`applicationId`, `versionName`, `versionCode`), and `apksigner verify --print-certs`.
4. **Human Approval Gate #2 (`production-release` Environment):**
   - Download `agy-remote-release-candidate` APK from the workflow run.
   - Execute Physical-Device Smoke Matrix (`SM-01..SM-15` & `SM-SEC-01..SM-SEC-05`) on API 21–23 and API 33–35 devices.
   - Record APK SHA-256 and device evidence in `docs/qa/QA_REPORT.md` and `docs/devops/DEPLOYMENT_LOG.md`.
   - Approve the `production-release` environment gate in GitHub Actions to run `publish` (publishes the exact verified artifact without rebuilding).
5. **Post-Release Ledger Update:**
   - Update `lastDistributedVersionCode` in `.github/release-versions.json` via a follow-up PR so future releases enforce monotonic `versionCode`.

---

## 2. Rollback Procedure (Android-Safe)

> **Android Platform Constraint:** Android strictly forbids installing an APK with a lower `versionCode` over an existing installation (`INSTALL_FAILED_VERSION_DOWNGRADE`). Rollback therefore follows a **two-phase** protocol: immediate containment + forward-fixed monotonic rollback release.

### Phase 1: Immediate Containment (< 5 minutes)
1. Mark the faulty GitHub Release as **Pre-release / Deprecated** (or delete release assets if a critical security regression is detected) and add a prominent warning banner pointing users to the last known good release.
2. Do **not** delete the Git tag or reuse its `versionCode` in `.github/release-versions.json`.

### Phase 2: Forward-Fixed Rollback Build (Preserves User Data & Upgrade Path)
1. Revert the offending commit(s) on `main`:
   ```bash
   git revert <faulty_commit_sha>
   ```
2. Reserve the next **strictly higher** `versionCode` in `.github/release-versions.json` (e.g. `"v1.0.1": 2` if `v1.0.0` was `1`).
3. Wait for `build.yml` to pass all 4 gates (`contracts`, `unit`, `lint`, `assemble-debug`).
4. Tag `v1.0.1`, run `release.yml`, verify upgrade-over-faulty-APK on physical devices (SM-10), and approve Gate #2 to publish.
5. Verify post-rollback health:
   - Cold start on API 21 & API 35 succeeds with existing local snippets/bookmarks preserved.
   - `https://antigravity.google.com/remote` loads and connects normally.

---

## 3. Security & Secret Hygiene Rules

- Signing keys (`AGY_KEYSTORE_*`) are stored **only** in the protected GitHub Environment `release-signing` — never in repository, logs, test fixtures, or PR workflows.
- `app/build/outputs/mapping/release/mapping.txt` is retained exclusively as an internal workflow artifact (`agy-remote-r8-mapping-internal`) and is never attached to public GitHub Releases.
- Never publish an unsigned APK as a user-facing release (enforced fail-closed in `assemble-release` and `verify-metadata`).
