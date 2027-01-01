# REVIEW_FINDINGS — Round CODE_REVIEW (Publish Release v1.0.0, proj-0c5e8d5b)

**Reviewer:** architect | **Commit:** `a9e469683e43f394edc63558834e05ee320689bf` | **Tag:** `v1.0.0`
**Bukti utama:** release.yml run `53196970412`, job `164737112277` (failure) + `check_release_signing` (ready=true)
**Ronde sebelumnya (tidak diulang tanpa bukti baru):** `docs/review/ARCHITECT_REVIEW_CI_TRIGGER*.md`, `docs/review/ARCHITECT_REVIEW_RELEASE_BY_TAG*.md`, `docs/devops/DEPLOYMENT_LOG_RELEASE_V1_0_0.md`.

| Severity | File | Finding | Recommendation | Status |
|---|---|---|---|---|
| Blocker (eksternal, NON-CODE) | repo vars/secrets signing (`vars.AGY_RELEASE_CERT_SHA256` vs `AGY_KEYSTORE_*`) | Gate fail-closed `verify-metadata` menolak publish: `Signer certificate SHA-256 tidak cocok dengan EXPECTED_CERT_SHA256` (run 53196970412, job 164737112277). Pin dan keystore tidak sinkron; bukan defect workflow. | Human menyamakan pin dengan cert keystore aktif **atau** provisikan ulang secrets; lalu `workflow_dispatch release.yml tag=v1.0.0`. Jangan longgarkan gate. | OPEN — MANUAL_HANDOFF_REQUIRED (SOP-B1 non-retryable) |
| Medium | `.github/workflows/release.yml` (step verify-metadata, ~L322-L360) | Mismatch cert tidak dapat didiagnosis dari log karena SHA-256 signer aktual tidak dicetak (hanya exit 1 + pesan generik). | Follow-up (bukan blocker rilis): cetak SHA-256 signer aktual (nilai sertifikat = non-secret) bersama EXPECTED_CERT_SHA256 di log, tetap fail-closed. | OPEN — follow-up, tidak menahan publish |

**SCOPE_VERDICT:** WORKFLOW_GATE_CORRECT_FAIL_CLOSED. **PUBLISH_VERDICT:** MANUAL_HANDOFF_REQUIRED.
**Release:** TAG=v1.0.0; RUN=53196970412; STATUS=RELEASE_BLOCKED_PREREQUISITE; URL=NONE; ASSETS=NONE; APK_SHA256=NONE.
