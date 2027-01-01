# Architect Review — Release APK Lengkap Berdasarkan Tag (`proj-cbcfddd5`)

**Reviewer:** architect  
**Verdict:** REJECTED / CHANGES REQUIRED  
**Tanggal:** 2026-01-01 (sesi CODE_REVIEW R0)

## 1. Ringkasan Keputusan
Perubahan workflow untuk menerbitkan APK lengkap beserta keterangan rilis sudah mengarah ke desain yang benar (resolver fail-closed, generator release notes, publish idempoten, mapping internal). Namun implementasi **belum dapat disetujui** karena terdapat 3 temuan High yang berpotensi menghasilkan rilis dari commit/tag yang salah atau membuat tag liar, serta belum adanya bukti kontrak test/full-suite/CI yang hijau.

## 2. Keselarasan dengan ADR
- **ADR-006 §4 (Version Parity Gate):** resolver dan verifikasi metadata tetap dipakai; flag parity `--auto-allocate` harus identik di seluruh invokasi (R-A6).
- **ADR-006 Addendum A (VersionCode Allocation):** alokasi otomatis wajib deterministik, monoton, dan fail-closed; perlu bukti bahwa tidak terjadi kolisi tanpa persistensi.
- **Kontrak downstream in-app updater:** 400 karakter pertama release notes wajib memuat identitas versi + warning auto-allocation; perlu test prefix.
- **Gate #2:** publish tetap di environment `production-release`; `--verify-tag` wajib untuk mencegah tag sintetis.

## 3. Temuan Wajib (High)
1. **Workflow dispatch tidak terikat ke tag:** `workflow_dispatch` input `tag` harus mengatur checkout `ref: refs/tags/<tag>` dan `RELEASE_SHA` harus diturunkan dari tag (`git rev-parse <tag>^{commit}`), bukan `github.sha` milik branch pemicu. Tanpa ini, retry manual dapat membangun source branch HEAD.
2. **Publish tanpa `--verify-tag`:** `gh release create` dapat membuat tag baru pada HEAD jika tag tidak ada. Tambahkan `--verify-tag` dan fail-closed.
3. **Belum ada bukti test/CI:** DEPLOYMENT_LOG mengakui kontrak test lama belum disesuaikan dan full-suite berpotensi exit=1. Wajib ada full-suite exit 0 dan run CI baru yang tercatat.

## 4. Temuan Medium yang Perlu Ditutup
- Derivasi `PREV_TAG` harus reachable/predecessor dari `RELEASE_SHA`.
- Bukti determinisme unik versionCode auto-allocate (kolisi/monoton).
- Contract test prefix 400 karakter release notes.

## 5. Syarat Re-Review
Kembalikan ke architect dengan:
1. Diff `.github/workflows/release.yml` yang menutup High #1 dan #2.
2. Diff kontrak test yang mengunci perilaku baru.
3. Output ringkas full-suite `python3 -m unittest discover -s tests -v` exit 0 (dari QA/DevOps).
4. Run id/status GitHub Actions pasca-push dari `check_ci_status`.

Setelah bukti di atas lengkap, review dapat dinaikkan ke conditional approval untuk Gate #2.
