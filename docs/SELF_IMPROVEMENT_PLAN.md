# Self-Improvement Plan — Stop PR Conflict Deadlock (proj-2f6ce721)

**Status:** ESCALATION (retry > 3, repeated loop)
**Version:** 2.0
**Focus:** Process improvement. Not a feature PR fix.

## 1. Root Causes Identified
1. **Sandbox Role Command Permission Mismatch:** Architect attempted `gh pr view` (binary not allowed for role `architect`) and `git grep` with `>>` pattern (shell operator blocked). These exit 126 errors generated noisy verification failures, not actual PR conflicts.
2. **Missing One-Shot Push Evidence:** DevOps repeatedly asked clarifying questions instead of executing the prescribed `git add` + `git commit` + `git push` sequence and reporting per-step exit codes. This delayed push proof required by PM signoff.
3. **No Local Mergeable Evidence Path:** Since `gh` is unavailable to architect and shell operators are blocked, the team lacked an approved local equivalent for `mergeable=CLEAN`, causing deadlock.
4. **Retry Limit Exceeded:** More than 3 conflict-resolution retries occurred without freezing the PR and updating process; safe ceiling should have stopped at retry 1 for conflict resolution per learned rule proj-2f6ce721.

## 2. New Team SOPs (Concrete Rules)

### SOP-1: Sandbox Role Command Allowlist
- **Architect:** Allowed `git status`, `git diff --name-only`, `git diff --check`, `git rev-parse`, `read_file`. Forbidden: `gh`, `python3`, shell redirection operators (`>`, `>>`, `|`, `&&`), and any command containing `>>` even inside regex/string.
- **QA-Tester:** Allowed `python3 -m unittest discover -s tests -v`. May also run static contract suites.
- **DevOps:** Allowed `git add`, `git commit`, `git push` (non-force), `git rev-parse`, `git merge-tree`. May run `gh` only if project has granted explicit permission; otherwise use SOP-3 local mergeable evidence.
- **No role may impersonate another role's commands.** If a command returns exit 126, stop immediately and record in DEPLOYMENT_LOG; do not retry with the same role.

### SOP-2: One-Shot Push Evidence Protocol (DevOps)
1. Run exactly:
   - `git status --porcelain`
   - `git add -A`
   - `git commit -m "fix(proj-1add1ead): resolve conflict for merge safety"`
   - `git push origin feat/agy-remote-1add1ead` (NO `--force`)
2. After each command, DevOps reports its exit code in `docs/devops/DEPLOYMENT_LOG.md` **per step** (e.g., `git add` exit=0, `git commit` exit=0, `git push` exit=...).
3. If `git push` exits with 0, capture `git rev-parse HEAD` and mark `PUSH_OK`.
4. If `git push` is denied (exit 126/128) or network/remote blocked, record `MANUAL_PUSH_NEEDED` in `docs/devops/MANUAL_PUSH_HANDOFF_2f6ce721.md` with the exact exit code. Do NOT ask "should I push?" again; proceed to SOP-3.

### SOP-3: Mergeable Evidence without `gh` (DevOps + QA)
1. **Local merge simulation:** DevOps runs `git merge-tree --write-tree origin/main feat/agy-remote-1add1ead` (or `git merge-tree $(git merge-base HEAD origin/main) HEAD origin/main` if --write-tree unsupported). Exit 0 = CLEAN; exit 1 = conflicts.
2. **Conflict-marker scan:** QA-Tester runs `python3 -m unittest discover -s tests -v` (existing static contract suite includes conflict-marker and CI hygiene checks). Full-suite exit 0 is a necessary condition.
3. **No `gh` required.** If both evidence items are clean, DevOps/QA create `docs/devops/MERGE_CONFLICT_RESOLUTION_2f6ce721.md` with timestamps and exit codes.
4. Architect reviews these documents only; architect must not execute `gh` or shell-operator commands.

### SOP-4: Preflight Checklist & Retry Ceiling (All Roles)
Before any PR is opened or retried:
- [ ] Conflict-marker scan: full suite `python3 -m unittest discover -s tests -v` exit 0 (QA-Tester, timestamped).
- [ ] Push evidence: `PUSH_OK` exit 0 with SHA OR approved `MANUAL_PUSH_NEEDED` with exit code (DevOps).
- [ ] Mergeable evidence: local `git merge-tree` exit 0 (DevOps).
- [ ] Architect sign-off based solely on QA/DevOps evidence (no independent `gh`).
- [ ] PM merge signoff only after all above are satisfied.

**Retry ceiling:** conflict-resolution retries > 1 or overall deadlock retries > 3 trigger immediate PR freeze and update of this self-improvement plan. No new PR/Push until checklist signed.

## 3. Role Responsibilities (RACI)
| Role | Responsible | Accountable | Consulted | Informed |
|---|---|---|---|---|
| DevOps | Push sequence, per-step exit codes, merge-tree evidence | PM signoff gate | Architect | QA |
| QA-Tester | Full unittest suite, conflict-marker scan | QA report truthfulness | DevOps | PM |
| Architect | Review merge safety docs only; no gh/shell-operator commands | Architectural approval | QA/DevOps | PM |
| PM | Hold merge signoff until evidence; freeze on retry ceiling | Final merge signoff | Architect/DevOps/QA | All |

## 4. Exit Criteria for This Escalation
- `docs/devops/DEPLOYMENT_LOG.md` contains per-step push exit codes (including push result).
- `docs/devops/MERGE_CONFLICT_RESOLUTION_2f6ce721.md` / `MANUAL_PUSH_HANDOFF_2f6ce721.md` updated with merge-tree exit 0.
- QA Report states full suite exit 0 with timestamp.
- Architect review R10 (or next) confirms merge safety without violating SOP-1.
- PM issues `PM_FINAL_SIGNOFF_2f6ce721.md` once all above proven.
