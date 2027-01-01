# Deployment Log — CI Fix Node 24 R4

## Changes

- `.github/workflows/build.yml` & `.github/workflows/release.yml`: all Android/tooling actions bumped (`checkout@v7`, `setup-java@v6 temurin 17`, `setup-android@v4`, `wrapper-validation@v6`, `setup-gradle@v6`).
- Structure/DAG/permissions/trigger/concurrency/signing/fail-closed guards unchanged.
- `tests/test_devops_contracts.py`: updated release artifact contract from legacy `agy-remote-r8-mapping-internal` to merged `agy-remote-release-candidate` and mapping inclusion.

## Verification

- `python3 -m unittest discover -s tests -v` -> see command output.
- YAML syntax validation -> see command output.

## Commit

- Local commit created on `feat/agy-remote-1add1ead`; hash reported in command outputs.
- `MANUAL_HANDOFF_REQUIRED` for push/PR (orchestrator will handle after human confirmation).