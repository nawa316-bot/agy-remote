# PRD Addendum — Repository Visibility Private -> Public

**Proyek:** agy-remote (`proj-1add1ead`)
**Versi:** 1.0.0
**Status:** PLANNING — siap eksekusi DevOps/QA/Security
**Ruang Lingkup:** DevOps / CI/CD (bukan perubahan fitur aplikasi)

---

## 1. Ringkasan Perubahan

Repository `agy-remote` yang sebelumnya direncanakan sebagai `private` kini harus dipublikasikan sebagai `public`. Semua perintah bootstrap dan dokumen handoff yang menggunakan flag `--private` wajib diubah menjadi `--public`.

Perintah publikasi yang benar:
```bash
gh repo create <owner>/agy-remote --public --source=. --remote=origin --description "AGY Remote — Android WebView client"
```
Alternatif bila repo sudah ada:
```bash
gh repo edit <owner>/agy-remote --visibility public
# atau bila remote origin sudah ada namun repo baru dibuat manual:
git remote set-url origin https://github.com/<owner>/agy-remote.git
```

## 2. Acceptance Criteria

- **AC-PUB-01:** Tidak ada lagi instruksi `gh repo create ... --private` pada dokumen operasional (`docs/devops/PUBLISH_HANDOFF.md` dan `docs/devops/DEPLOYMENT_LOG.md`).
- **AC-PUB-02:** Dokumentasi final menyebut tipe `public` dan tidak menyisakan `--private` pada perintah siap-salin.
- **AC-PUB-03:** Static contract tests (`tests/test_devops_contracts.py`, `tests/test_qa_contracts.py`) tetap lulus 100% dan tidak ada assertion yang gagal akibat perubahan visibility.
- **AC-PUB-04:** Branch protection `main` tetap dipertahankan dengan required status check `Android CI Build` setelah repo menjadi public.

## 3. Edge Cases / Negative Scenarios

- **EC-PUB-01:** Repo `agy-remote` sudah ada sebagai private pada owner yang sama. Jangan membuat repo baru; gunakan `gh repo edit <owner>/agy-remote --visibility public` agar history dan star tetap terjaga.
- **EC-PUB-02:** Remote origin sudah terpasang ke URL private. Gunakan `git remote set-url origin https://github.com/<owner>/agy-remote.git` dan jangan hapus riwayat git.
- **EC-PUB-03:** Tidak boleh ada secret, API key, private key, atau credential yang ter-commit sebelum repository diubah menjadi public. Security Engineer wajib memverifikasi tidak ada kebocoran di history maupun working tree.
- **EC-PUB-04:** Branch protection `main` tidak boleh dinonaktifkan saat visibility menjadi public; required checks harus tetap aktif.
- **EC-PUB-05:** Jika sandbox masih memblokir `gh`/`git push`, langkah publikasi tetap berstatus `MANUAL_HANDOFF_REQUIRED` dengan perintah `--public` yang sudah benar.

## 4. Dampak Keamanan

Repository public berarti seluruh kode, riwayat commit, issue, dan workflow dapat diakses publik. Security Engineer harus memastikan:
- Tidak ada hardcoded secret/API key di kode atau dokumen.
- Tidak ada data pengguna atau endpoint internal yang bocor.
- `gradle.properties` dan file lain tidak mengandung kredensial.
- Branch protection tetap aktif untuk mencegah perubahan tidak sah.

## 5. Team Plan

| Role | Count | Focus | Effort | Timeout |
|---|---|---|---|---|
| devops | 1 | Update seluruh dokumen handoff dan perintah bootstrap dari `--private` ke `--public`; verifikasi konsistensi | low | 600s |
| qa-tester | 1 | Jalankan static contract tests; tinjau assertion visibility; pastikan 100% PASS | low | 600s |
| security-engineer | 1 | Audit repository sebelum go-public; pastikan tidak ada secret/hardcoded credential | low | 600s |
