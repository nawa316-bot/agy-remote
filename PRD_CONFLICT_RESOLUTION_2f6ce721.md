# PRD — Merge Conflict Resolution: feat(proj-1add1ead): agy remote → main

Project: agy-remote (proj-2f6ce721)
Version: 1.0.0
Role: Planning handoff from PM

## Background
- Feature branch `feat/agy-remote-1add1ead` and `main` are unrelated root commits (082c12b vs 0187213) as shown by `git rev-list --parents`.
- PR title `feat(proj-1add1ead): agy remote` currently reports conflict/blocked merge because GitHub cannot create merge for unrelated histories.
- No conflict markers found in codebase (`grep` for `<<<<<<<`, `=======`, `>>>>>>>` returned no matches), indicating conflict is due repository topology, not file content.

## Goal
Make the pull request mergeable to `main` safely without regressions.

## Non-Goals
- No feature/UI/security code changes.
- No force push to `main` or rewriting public main history.
- No repository re-bootstrap; use existing local branches.

## Scope & Decisions
- Preferred resolution: rebase `feat/agy-remote-1add1ead` onto `main` as a single replay (or if empty after rebase, fast-forward branch to main and preserve an empty PR note) to establish a common ancestor.
- If sandbox blocks `git remote`/`gh`, perform local resolution and produce `docs/devops/PR_HANDOFF_CONFLICT_RESOLVED.md` for manual push; do not claim remote success.
- Must preserve current working tree files; before rebase, ensure `git status --short` has only intended changes and no unrecoverable modifications.

## User Stories
| ID | Story |
|----|-------|
| US-01 | As a maintainer, I want the PR `feat(proj-1add1ead): agy remote` to be mergeable so I can merge into `main` without manual conflict resolution. |

## Acceptance Criteria
- AC-01: `git merge-base main feat/agy-remote-1add1ead` returns a non-empty commit hash (common ancestor exists).
- AC-02: Local preview `git checkout main && git merge --no-commit --no-ff feat/agy-remote-1add1ead` exits 0 and reports no conflicts.
- AC-03: `python3 -m unittest discover -s tests` passes with `exit=0` (full suite; current baseline 110 tests).
- AC-04: `python3 security/prepublish_scan.py` exits 0, reports no SECRET/HYGIENE findings, tracked_sandbox_logs=0, history_sandbox_logs_entries=0.
- AC-05: `grep -rn "<<<<<<<" .` and `grep -rn ">>>>>>>" .` return no tracked file matches.
- AC-06: `git branch --show-current` is `feat/agy-remote-1add1ead` after resolution and `git log --oneline -3` shows new commit(s) with `main` as parent (if rebase) or a documented merge commit.

## Edge Cases
- EC-01: If rebase produces an empty commit, skip it and align branch pointer to `main`; AC-01 and AC-02 still must pass.
- EC-02: If `git rebase` fails due local modifications, abort with `git rebase --abort` and choose `git merge --allow-unrelated-histories` locally only after ensuring tests pass.
- EC-03: If remote `git/gh` commands are blocked by sandbox (`SANDBOX_DENIED` exit 126), do not treat as failure; generate `docs/devops/PR_HANDOFF_CONFLICT_RESOLVED.md` with exact commands for human to push/update PR.
- EC-04: If merge preview still shows conflicts in `.gitignore` or docs, resolve by taking feature branch version for feature content but keeping main version for release/security config; rerun full suite and scan.
- EC-05: If force-push required, use `--force-with-lease` on feature branch only, never on `main`.

## Implementation Checklist (assigned devops)
1. `git status --short` snapshot; abort if unknown generated files not expected.
2. `git checkout feat/agy-remote-1add1ead`
3. `git rebase --onto main --root feat/agy-remote-1add1ead` (or alternative if EC-01/EC-02).
4. If conflicts: resolve each file, inspect `git diff --check`, ensure no markers.
5. Run full unittest and prepublish scan (AC-03/AC-04).
6. Try `git push --force-with-lease origin feat/agy-remote-1add1ead`; if blocked, write handoff doc.
7. Update PR body with evidence.

## Risk Register
| Risk | Mitigation |
|------|-----------|
| Sandbox denies `git remote`/`gh` | EC-03 handoff; do not claim remote success. |
| Unrelated root histories cause rebase empty/confusing | Use rebase or merge with explicit allow-unrelated; choose after local test. |
| Local migrations lose untracked docs | Take git status snapshot; stash/backup if needed. |
| Full suite not run before sign-off | Hard gate AC-03/AC-04; no handoff without exit=0. |

## Team Plan (dynamic)
- devops x1: resolve branch topology, run tests, attempt push/handoff
- qa-tester x1: verify AC-01..AC-06 and EC-01..EC-05, produce QA report
- architect x1: review merge safety, no scope creep, approve before sign-off
