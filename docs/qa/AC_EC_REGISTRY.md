# AC/EC Registry — `agy-remote` (proj-cbcfddd5)

**Status:** USULAN (menunggu validasi human; lihat `docs/SELF_IMPROVEMENT_PLAN_R5_TRACEABILITY_GATE.md` SOP-8)
**Fungsi:** sumber tunggal daftar ID Acceptance Criteria / Edge Case yang boleh dituntut gate traceability. Gate **tidak** boleh menuntut ID di luar `SCOPE_IDS` PRD fitur terkait.

| ID | PRD pemilik | Status definisi | File:baris |
|---|---|---|---|
| AC-01..AC-09 | `docs/PRD_RELEASE_BY_TAG.md` | TERDEFINISI (AC-09 terverifikasi) | AC-09: `docs/PRD_RELEASE_BY_TAG.md` L68 |
| AC-10 | — | **TIDAK TERDEFINISI** (grep `docs/` = NO_MATCHES) | — |
| EC-08 | — | **TIDAK TERDEFINISI** (grep `docs/` = NO_MATCHES) | — |
| EC-R1-01..08, EC-R3-01..04 | addendum R1/R3 | TERDEFINISI | `docs/PRD_RELEASE_BY_TAG_REPLAN_R1.md`, `..._R3.md` |

## Aturan
1. ID yang tidak ada di tabel ini **wajib** dikeluarkan gate sebagai `BLOCKED_UNDEFINED_ID`, bukan `FAIL`.
2. Rujukan `AC-01..AC-10` / `EC-01..EC-06` pada `docs/design/UI_SPEC.md` adalah milik **PRD produk** (proj-41e685d5) dan tidak otomatis berlaku untuk PRD fitur release-by-tag.
3. Setiap ID baru didaftarkan oleh PM saat PRD disetujui, disertai verifikasi grep 1×.
