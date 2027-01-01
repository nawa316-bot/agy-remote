# DEPLOYMENT LOG — CI Node 24 Fix (Duplicate Upload-Artifact)

**Branch:** feat/agy-remote-1add1ead
**Workflow:** .github/workflows/release.yml
**Job:** assemble-release
**Status:** BLOCKED — unittest still red (exit 1), exact failing test truncated by sandbox output.

## 1. Perubahan
- Menghapus duplikasi step `actions/upload-artifact@v4` di job `assemble-release`.
- Menjaga artifact unik release APK dan R8 mapping tetap di-upload (rincian diff aktual ada di working tree).
- Tidak mengubah DAG, permissions, trigger, concurrency, atau guard fail-closed.

## 2. Verifikasi
- `python3 -m unittest discover -s tests -v` -> **FAILED, exit 1**.
  Output terpotong setelah `test_build_node24_action_parity`; nama test gagal belum tertangkap utuh.
- Validasi sintaks YAML build.yml/release.yml belum dapat dieksekusi karena sandbox menolak operator shell `;`.

## 3. Tindak Lanjut
- Jalankan ulang `python3 -m unittest discover -s tests -v` untuk menangkap assertion error lengkap.
- Perbaiki akar masalah tanpa mengubah test agar lulus palsu.
- Setelah hijau: `git add .github/workflows/release.yml docs/devops/DEPLOYMENT_LOG_CI_FIX_NODE24.md` lalu `git commit -m "fix(ci): remove duplicate upload-artifact step"`.
- Jangan git push/force; orkestrator menangani push/PR setelah konfirmasi human.
