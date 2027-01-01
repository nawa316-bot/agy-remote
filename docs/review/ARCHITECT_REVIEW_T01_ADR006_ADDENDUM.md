# Architect Review — T-01 (Addendum ADR-006) & Pra-Review T-02..T-05

**Proyek:** `agy-remote` (`proj-cbcfddd5`) | **Role:** architect | **Retry:** 0
**Scope review:** `.github/workflows/release.yml`, `.github/scripts/resolve_release.py`, `.github/release-versions.json`, `docs/PRD_RELEASE_BY_TAG.md`
**Verdict desain:** APPROVED_FOR_IMPLEMENTATION (dengan 2 koreksi wajib: R-A6 flag-parity, R-N4 batas 400 karakter)

## 1. Checklist code-review (pra-registrasi untuk T-07)
- [x] Kesesuaian kontrak & scope: PRD T-01..T-08 tanpa siklus; Non-Goal `app/**` dihormati.
- [x] Keamanan: `contents: write` hanya di `publish`; secret signing terbatas di `assemble-release`; tidak ada hardcode secret di workflow saat ini.
- [x] Fail-closed: metadata/signature/hash parity dipertahankan; tidak ada `continue-on-error`.
- [ ] Test: 3 file contract test belum ada (T-06) — **PR tidak boleh di-approve tanpa ini**.
- [ ] Bukti CI: `CI_CONFIRM_PENDING` sampai orkestrator/human menjalankan `check_ci_status`.

## 2. Temuan (register lengkap di ADR-006 Addendum §8)
F-01 Critical (flag asymmetry resolver di `verify-metadata`), F-02..F-05 Major (G-01..G-05), F-06..F-08 Medium/Low (mapping.txt isolation, input sanitization, concurrency key), F-09 Info (paritas BuildConfig sudah terpenuhi).

## 3. Aturan approve untuk T-02..T-05
1. Full-suite `python3 -m unittest discover -s tests -v` exit 0 dilaporkan **mentah** (tanpa klaim parsial) — dijalankan qa-tester, bukan architect (binary `python3` di luar izin role).
2. Tidak ada perubahan di luar `.github/**` + `docs/**`.
3. Setiap invocasi `resolve_release.py` memakai flag identik (R-A6).
4. Aset publish tepat 3 file, tanpa `mapping.txt`, tanpa glob.
5. Publish idempoten terbukti oleh test, bukan hanya oleh klaim dokumentasi.

## 4. Catatan proses
`docs/review/REVIEW_FINDINGS.md` sengaja **tidak ditimpa** pada ronde ini untuk menjaga riwayat temuan lama; konsolidasi (append) dilakukan saat T-07. Publish repository tetap tanggung jawab orkestrator; status `MANUAL_HANDOFF_REQUIRED` bila push belum terjadi.
