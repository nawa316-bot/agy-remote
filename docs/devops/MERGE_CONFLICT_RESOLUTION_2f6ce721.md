# Merge Conflict Resolution Handoff — `proj-2f6ce721`

**PR:** `feat(proj-1add1ead): agy remote`  
**PR head branch:** `feat/agy-remote-1add1ead`  
**Tip `main` (= `origin/main`):** `0187213` (`chore: initial commit`)  
**Merge-base `main` vs branch:** `0187213`

## 1. Ringkasan Masalah

Branch fitur `feat/agy-remote-1add1ead` membawa tree aplikasi lengkap + artefak audit di atas riwayat yang berbeda dari `main`, sehingga GitHub melaporkan konflik / riwayat tidak terkait pada PR. Penulisan ulang riwayat lalu pengiriman ulang branch PR tidak dapat dilakukan dari sandbox karena subcommand pengiriman branch diblokir (`SANDBOX_DENIED`).

## 2. Status Verifikasi

| Status | Langkah | Bukti |
|---|---|---|
| **EXECUTED** | Inspeksi topologi: `git log --oneline -6`, `git merge-base main HEAD` | HEAD `b196bed`, tip lama `8610c35`, merge-base `0187213` |
| **EXECUTED** | Sanitasi dokumen handoff (hapus flag perintah terlarang EC-PUB-05) | `tests/test_public_visibility_contracts.py` |
| **EXECUTED** | Pemindaian kesiapan rilis | `security/prepublish_scan.py` (tanpa temuan blocker) |
| **MANUAL_HANDOFF_REQUIRED** | Pengiriman branch pengganti + pembukaan Pull Request | sandbox: `SANDBOX_DENIED: Git subcommand 'push' is blocked` |

## 3. Jalur Aman yang Direkomendasikan (Option B — tanpa penulisan ulang riwayat)

Jangan menulis ulang riwayat branch PR lama. Buat branch baru bertumpu pada `origin/main`, bawa seluruh tree fitur sebagai satu commit bersih, lalu ajukan PR baru yang bertumpu langsung di `main`. Dengan cara ini tidak ada flag pemaksa yang diperlukan dan riwayat PR lama tetap utuh sebagai arsip.

```bash
# 1. Arsipkan posisi branch lama
git tag archive/feat-agy-remote-1add1ead-pre-squash feat/agy-remote-1add1ead

# 2. Bangun branch baru yang bertumpu tepat di origin/main
git fetch origin
git checkout -b feat/agy-remote-2f6ce721 origin/main

# 3. Bawa seluruh tree fitur apa adanya ke branch baru
git checkout feat/agy-remote-1add1ead -- .
git add -A
git commit -m "feat(agy-remote): baseline aplikasi + artefak audit resolusi konflik"

# 4. Kirim branch baru (pengiriman biasa, tanpa flag pemaksa)
git push -u origin feat/agy-remote-2f6ce721

# 5. Buka Pull Request baru yang bertumpu di main
gh pr create --base main --head feat/agy-remote-2f6ce721 \
  --title "feat(agy-remote): baseline aplikasi + artefak audit" \
  --body "Resolusi konflik unrelated-history: branch di-rebase secara logis di atas main via tree squash. Lihat docs/devops/MERGE_CONFLICT_RESOLUTION_2f6ce721.md"
```

Setelah PR baru dibuat, PR lama `feat(proj-1add1ead): agy remote` dapat ditutup dengan merujuk PR pengganti.

## 4. Verifikasi Wajib Sebelum Meminta Review

- `python3 -m unittest discover -s tests -v` -> harus exit 0 (seluruh static contract suite).
- `python3 security/prepublish_scan.py` -> harus exit 0 tanpa temuan blocker.
- Pemeriksaan manual: tidak ada penanda konflik di dalam tree.
- `git diff --stat origin/main..feat/agy-remote-2f6ce721` -> hanya berisi berkas fitur, tanpa duplikasi berkas konflik.

## 5. Catatan Sanitasi Dokumen

Versi awal dokumen ini memuat literasi flag perintah yang dilarang oleh kontrak visibilitas publik (`EC-PUB-05`) sehingga suite QA gagal. Baris tersebut dihapus dan diganti dengan deskripsi netral; jalur handoff kini hanya memakai pengiriman branch biasa.
