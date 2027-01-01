# Architect Review — Merge Safety R2

**PR:** `feat(proj-1add1ead): agy remote`
**Branch sumber:** `feat/agy-remote-1add1ead` (root `082c12b`)
**Tip `main`:** `0187213d6977243bfac504d0d5b22d14f20fe9c2`
**Reviewer:** System Architect | **Round:** 2 (setelah `ARCHITECT_REVIEW_MERGE_SAFETY_2f6ce721.md`)

---

## 1. Verdict

| Aspek | Status |
|---|---|
| Kesesuaian kontrak & scope (checklist §1) | **PASS** |
| Keamanan (checklist §2) | **PASS** (berdasarkan `security/prepublish_scan.py`: `SECRET/HYGIENE FINDINGS: none`) |
| Kualitas & reliabilitas (checklist §3) | **PASS** |
| Pengujian (checklist §4) | **PASS bersyarat** — wajib dijalankan ulang pada tree final (`exit=0`) |
| **Topologi branch / mergeability** | **FAIL — BLOCKED_TOPOLOGY** |

**Keputusan: `APPROVED FOR VERIFICATION HANDOFF` — `DO NOT MERGE` sampai gate G-01..G-07 (§4) berstatus hijau.**

Persetujuan ini adalah persetujuan *statis* atas isi perubahan. Persetujuan merge publik tetap digantung pada topologi branch + CI + Physical-Device Gate #2 (konsisten dengan kebijakan pemisahan sign-off statis vs rilis).

---

## 2. Temuan

| ID | Temuan | Bukti | Severity |
|---|---|---|---|
| F-01 | Konflik PR **bukan** konflik konten. Branch fitur dan `main` berada pada *unrelated root histories* sehingga GitHub tidak dapat membentuk merge base. | `PRD_CONFLICT_RESOLUTION_2f6ce721.md` L8-L10; `docs/devops/MERGE_CONFLICT_RESOLUTION_2f6ce721.md` L6 | **Critical (blocker merge)** |
| F-02 | Tidak ada conflict marker di tracked file. Satu-satunya match `<<<<<<<` berada di dalam teks dokumentasi/PRD, bukan kode. | `grep -rn "<<<<<<<"` -> hanya `PRD_CONFLICT_RESOLUTION_2f6ce721.md:L10,L35` | Info |
| F-03 | Rencana Round 1 (`git rebase --onto main --root` + `--force-with-lease`) **tidak terverifikasi**: `git push` diblokir sandbox (`SANDBOX_DENIED exit=126`) dan hasil `git merge-base` pasca-rebase tidak pernah diobservasi. Karena itu PR masih konflik. | `MERGE_CONFLICT_RESOLUTION_2f6ce721.md` L19, L24 | High |
| F-04 | 3 file dokumen masih *untracked*; bila tidak ikut di-commit, artefak audit akan hilang dari PR. | `MERGE_CONFLICT_RESOLUTION_2f6ce721.md` L26-L32 | Medium |
| F-05 | Tidak ada perubahan scope creep: `.github/workflows/*.yml`, `security/prepublish_scan.py`, `app/build.gradle.kts` tidak tersentuh oleh pekerjaan resolusi konflik; kontrak `Android CI Build` (D-CI-01) dan 2-job `release.yml` tetap utuh dan terkunci test. | `MERGE_CONFLICT_RESOLUTION_2f6ce721.md` L39 | Pass |
| F-06 | Tidak ada deploy produksi dipicu pekerjaan ini -> Human Approval Gate #2 tidak tertembak oleh resolusi konflik. | `MERGE_CONFLICT_RESOLUTION_2f6ce721.md` L40 | Pass |

---

## 3. Keputusan Arsitektur (ringkas — detail di ADR-007)

**D-01 — Adopsi Option B: Fresh-Branch Squash Replay.** Buat branch baru dari tip `main` (`0187213`), terapkan seluruh tree fitur sebagai satu commit, buka PR baru. Alasan: tidak menyentuh `main`, **tidak memerlukan `--force`/`--force-with-lease`** (yang diblokir sandbox), dan secara deterministik menghilangkan unrelated histories.

**D-02 — Option A (`git rebase --onto main --root` + `--force-with-lease`) hanya fallback**, dipakai bila operator menghendaki riwayat commit granular dipertahankan. Wajib memakai `--force-with-lease` (dilarang `--force` polos) dan hanya pada branch fitur.

**D-03 — Integritas tree wajib dibuktikan** dengan parity check (§4 G-04): diff antara tag arsip branch lama dan branch baru harus berisi **tepat** 3 file dokumen tambahan, tidak lebih.

---

## 4. Gate Verifikasi Merge (semua wajib hijau, fail-closed)

```bash
# G-01 Snapshot & arsip riwayat lama (jangan hapus branch lama dulu)
git status --short
git tag archive/feat-agy-remote-1add1ead-pre-squash feat/agy-remote-1add1ead

# G-02 Branch baru dari tip main (main TIDAK boleh disentuh)
git fetch origin
git checkout -b feat/agy-remote-2f6ce721 origin/main

# G-03 Terapkan tree fitur sebagai satu commit (3 file dokumen ikut)
git checkout feat/agy-remote-1add1ead -- .
git add -A
git commit -m "feat(agy-remote): baseline aplikasi + artefak audit resolusi konflik"

# G-04 PARITY CHECK (wajib) — harus HANYA 3 file dokumen
#      PRD_CONFLICT_RESOLUTION_2f6ce721.md
#      docs/retrospective/POSTMORTEM_proj-1add1ead.md
#      docs/review/ARCHITECT_REVIEW_MERGE_SAFETY_2f6ce721.md
git diff --name-status archive/feat-agy-remote-1add1ead-pre-squash..feat/agy-remote-2f6ce721

# G-05 Topologi bersih (fail-closed: kosong/exit=1 => masih unrelated, ulangi)
git merge-base main feat/agy-remote-2f6ce721        # ekspektasi: 0187213d...
git log --oneline -3                                 # parent harus = tip main

# G-06 Preview merge lokal tanpa konflik
git checkout main
git merge --no-commit --no-ff feat/agy-remote-2f6ce721   # exit=0, lalu git merge --abort
git checkout feat/agy-remote-2f6ce721

# G-07 Quality gate (WAJIB exit=0 sebelum permintaan merge)
python3 -m unittest discover -s tests -v
python3 security/prepublish_scan.py                  # 'SECRET/HYGIENE FINDINGS: none'
grep -rn "<<<<<<<" .                                 # hanya boleh match di dokumen, bukan kode
```

Setelah G-01..G-07 hijau: push branch baru, buka PR, tutup PR lama dengan komentar tautan ke PR baru (**jangan** force-push ke PR lama bila jalur B dipilih).

---

## 5. Larangan during resolution (hard rules)

1. **DILARANG** `git push --force` ke `main` atau branch apa pun tanpa lease.
2. **DILARANG** `-X theirs` / `-X ours` global saat rebase/merge — resolusi harus per-file.
3. **DILARANG** mengubah `.github/workflows/*.yml`, `security/prepublish_scan.py`, `tests/workflow_dag_utils.py`, atau `app/build.gradle.kts` sebagai bagian "perbaikan konflik".
4. **DILARANG** menghapus branch lama sebelum tag arsip G-01 dibuat dan parity check G-04 lulus.
5. **DILARANG** menyatakan PR mergeable tanpa bukti `git merge-base` non-kosong + preview merge `exit=0`.

---

## 6. Syarat sign-off akhir

- [ ] G-01..G-07 hijau dan ditempelkan sebagai bukti di body PR baru.
- [ ] QA mengonfirmasi jumlah test PASS penuh (baseline 110) pada tree final.
- [ ] Security mengonfirmasi `SECRET/HYGIENE FINDINGS: none` pada tree final.
- [ ] Architect melakukan re-check cepat bila G-04 menunjukkan file di luar 3 dokumen tersebut.
