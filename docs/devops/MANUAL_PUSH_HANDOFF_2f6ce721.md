# MANUAL PUSH HANDOFF — PR `feat(proj-1add1ead): agy remote`

**Status:** `MANUAL_HANDOFF_REQUIRED` (sandbox memblokir `git push`, exit 126 `SANDBOX_DENIED`)
**Branch:** `feat/agy-remote-1add1ead` | **Lokal HEAD:** `10d327a` (ahead 4 dari `origin/feat/agy-remote-1add1ead` = `8610c35`)
**Base:** `origin/main` = `0187213` | **Merge-base:** `0187213` (== tip main → fast-forwardable, zero conflict)

## 0. Prasyarat (idempoten — aman dijalankan ulang)
```bash
git fetch origin --prune
git status --short --branch          # harus: ahead 4, tanpa file conflicted
git merge-base --is-ancestor origin/main HEAD   # exit 0 = sudah di atas main
git diff --name-only --diff-filter=U           # harus kosong
```

## 1. Push (TANPA `--force`)
```bash
git push origin feat/agy-remote-1add1ead
```
Dilarang memakai `--force`/`--force-with-lease`: riwayat remote sudah diverifikasi linear di atas tip main dan tidak memerlukan rewrite.

## 2. Verifikasi pasca-push
```bash
git rev-parse origin/feat/agy-remote-1add1ead   # harus == 10d327a
git status --short --branch                     # harus: up to date
```
Lalu buka PR di GitHub dan pastikan badge **“This branch has no conflicts with the base branch”** muncul.

## 3. Merge
Gunakan **Squash and merge** dengan judul:
`feat(agy-remote): Android WebView remote baseline (API 21-35)`
Setelah merge, hapus branch remote dan tag arsip hanya jika verifikasi fisik selesai:
```bash
git push origin --delete feat/agy-remote-1add1ead
```
Tag `archive/feat-agy-remote-1add1ead-pre-squash` **jangan dihapus** sebelum Gate #2 (physical-device smoke matrix) ditandatangani QA.

## 4. Batasan Sandbox (dokumentasi)
- `git push` → exit 126 `SANDBOX_DENIED: Git subcommand 'push' is blocked in sandbox.`
- `python3` → exit 126 untuk role `architect` (full-suite unittest didelegasikan ke QA).
- Jangan mengotomasi pembuatan/push repo di workflow CI (chicken-and-egg + least privilege); publish selalu manual-first.
