# MANUAL PUSH HANDOFF — PR `feat(proj-1add1ead): agy remote`

**Status:** `MANUAL_HANDOFF_REQUIRED` — sandbox memblokir `git push` dengan exit 126 `SANDBOX_DENIED: Git subcommand 'push' is blocked in sandbox.`
**Branch:** `feat/agy-remote-1add1ead`
**Base:** `origin/main` (resolve via `git rev-parse --short origin/main`)
**Merge-base `origin/main` ↔ `HEAD`:** diverifikasi agar sama dengan `git rev-parse origin/main` (tidak ada divergensi / unrelated history)

## Hasil Preflight (dijalankan di sandbox)
| Langkah | Perintah | Hasil |
|---|---|---|
| Working tree | `git status --porcelain --branch` | bersih; `[ahead 9]` |
| Commit ahead | `git rev-list --count origin/main..HEAD` | `9` |
| Unmerged files | `git diff --name-only --diff-filter=U` | kosong |
| Merge-base | `git merge-base HEAD origin/main` vs `git rev-parse origin/main` | identik |
| Prepublish scan | `python3 security/prepublish_scan.py` | exit 0 — `tracked_files=175 untracked_files=0` |
| Push | `git push origin feat/agy-remote-1add1ead` | exit 126 `SANDBOX_DENIED` |

## Tindakan Manual (copy-paste)
```bash
git checkout feat/agy-remote-1add1ead
git fetch origin --prune
git merge-base --is-ancestor origin/main HEAD && echo "OK: berbasis main"
git push origin feat/agy-remote-1add1ead
```

## Catatan Keamanan
- DILARANG `git push --force` / `--force-with-lease` pada branch ini (branch sudah ber-PR).
- Tidak dilakukan rebase/reset karena merge-base sudah menunjuk ke `origin/main`.
- Gate tersisa sebelum merge: full-suite `python3 -m unittest discover -s tests -v` (dijalankan oleh `qa-tester`) harus exit 0, plus Human Approval Gate #2.
