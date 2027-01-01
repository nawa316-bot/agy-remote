# Self-Improvement Plan — R5: Traceability Gate Loop (Phantom AC/EC ID)

**Proyek:** `agy-remote` (`proj-cbcfddd5`) | **Role:** PM (instance=pm) | **State:** ESCALATION (retry=3)
**Pemicu:** gate berulang `QA traceability gate gagal: AC/EC belum terpetakan di traceability matrix: AC-09, AC-10, EC-08` tanpa delta artefak selama 3 retry.
**Sifat rencana:** perbaikan PROSES tim. Fitur release-by-tag TIDAK dikerjakan di dalam rencana ini.

---

## 1. Gejala → Akar Masalah (5 Whys)

1. **Gejala:** gate menolak karena AC-09, AC-10, EC-08 tidak punya baris bukti di `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG_R4.md`.
2. Matrix R4 (L5) menyatakan dirinya **addendum** yang hanya memetakan klaim R3 → barisnya memang hanya F-01, F-03, R-A6, EC-R3-01..EC-R3-04. AC-09 tidak pernah masuk cakupan matrix tsb.
3. **AC-10 dan EC-08 tidak terdefinisi di dokumen mana pun** di repo: `grep 'AC-10|EC-08'` pada `docs/` → NO_MATCHES (diulang 3× dengan pola berbeda, termasuk pada addendum R1..R4). AC-09 ada di `docs/PRD_RELEASE_BY_TAG.md` L68 (dokumentasi `docs/devops/RELEASE_AND_ROLLBACK.md`).
4. Daftar ID yang dituntut gate berasal dari himpunan **kanonik proyek** (PRD produk: `AC-01..AC-10`, `EC-01..EC-06` — lihat rujukan `docs/design/UI_SPEC.md`), bukan dari himpunan ID tertutup milik PRD fitur `PRD_RELEASE_BY_TAG.md`.
5. Tidak ada mekanisme *scope closure* maupun klasifikasi jenis kegagalan gate → ID hantu diperlakukan setara TODO implementasi → retry loop yang secara logis tidak mungkin sukses.

**Root cause:** (a) PRD fitur tidak pernah mendeklarasikan himpunan AC/EC **tertutup** + daftar ID di luar cakupan; (b) gate tidak membedakan `GATE_DEFECT` dari `IMPL_DEFECT`.

Pola identik dengan insiden sebelumnya (learned rule selfdev-14: `EC-07` tanpa definisi pada `PRD_CI_WRAPPER_VALIDATION_FIX.md`) → mengonfirmasi ini defek proses berulang, bukan kejadian tunggal.

---

## 2. Bukti (verbatim, tanpa asumsi)

| ID | Bukti | Sumber | Status |
|---|---|---|---|
| E-01 | `grep_search 'AC-10|EC-08'` pada `docs/` → `NO_MATCHES` | step 7 & step 8 sesi PM ini | CONFIRMED |
| E-02 | `grep_search 'AC-10|EC-08|AC-09'` pada `docs/PRD_RELEASE_BY_TAG_REPLAN_R4.md` → `NO_MATCHES` | step 7 | CONFIRMED |
| E-03 | `docs/PRD_RELEASE_BY_TAG.md` L68 mendefinisikan **AC-09** (dokumentasi `RELEASE_AND_ROLLBACK.md` memuat cara membuat release dari tag) | step 6 | CONFIRMED |
| E-04 | `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG_R4.md` L5: matrix adalah addendum, hanya memetakan klaim R3 | step 7 | CONFIRMED |
| E-05 | `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG_R4.md` L20-L21: setiap AC/EC wajib punya baris ber-exit 0; baris FAIL/PARTIAL/PENDING_REPROOF/UNIDENTIFIED/CI_CONFIRM_PENDING dihitung tanpa bukti | step 7 | CONFIRMED |
| E-06 | `grep '^#{1,3} '` pada `docs/SELF_IMPROVEMENT_PLAN.md` → `NO_MATCHES` padahal file terbaca pada read_file (L60-L65) | step 8 | EVIDENCE GAP (anomali tool grep, bandingkan episodic `ep-b8baa247`) |

> **Konsekuensi keputusan:** karena E-01/E-02 konsisten `NO_MATCHES` sementara E-03 menunjukkan ID lain memang ditemukan oleh tool yang sama, verdict yang dipakai adalah: AC-10 & EC-08 = **ID hantu (tidak terdefinisi)**, AC-09 = **terdefinisi tapi di luar cakupan matrix R4**.

---

## 3. SOP Baru (usulan, diantrikan untuk validasi human)

### SOP-6: Traceability Scope Closure (wajib ada di setiap PRD fitur)
- Setiap PRD fitur **wajib** memuat blok berikut, tepat setelah Acceptance Criteria:
  - `SCOPE_IDS = {AC-xx, ...}` + `{EC-xx, ...}` → himpunan **TERTUTUP**; hanya ID di sini yang boleh dituntut gate.
  - Tabel `OUT_OF_SCOPE_IDS`: `ID | PRD pemilik | alasan tidak berlaku | bukti tautan`.
- Gate traceability **DILARANG** menuntut ID yang tidak ada di `SCOPE_IDS` atau di tabel `OUT_OF_SCOPE_IDS`.
- Setiap baris `OUT_OF_SCOPE_IDS` harus dapat di-resolve ke definisi nyata (grep menemukan definisi) atau dinyatakan tidak berlaku untuk fitur ini.
- **Aturan anti-ID-hantu:** ID yang dituntut gate wajib dapat di-resolve ke satu baris definisi di sebuah PRD. Bila tidak → gate mengeluarkan `BLOCKED_UNDEFINED_ID: <ID>` (bukan `FAIL`), dan ID tersebut **bukan** kewajiban role pelaksana.

### SOP-7: Klasifikasi Kegagalan Gate → Kebijakan Retry
| Kelas | Contoh | Retry? | Pemilik |
|---|---|---|---|
| `IMPL_DEFECT` | guard fail-open, annotation hilang | BOLEH, maks 2 | backend/frontend/mobile/qa |
| `EVIDENCE_GAP` | test belum dijalankan, log belum dilampirkan | BOLEH, 1× dengan perintah verifikasi eksplisit | qa-tester/devops |
| `GATE_DEFECT` | ID hantu, matrix addendum dituntut lengkap, tool tidak tersedia di sandbox | **TIDAK** — 1× klarifikasi, lalu freeze + eskalasi | pm + human |

- **Aturan freeze-2:** bila pesan gate identik muncul ≥2 retry tanpa delta artefak, PM wajib menghentikan fitur, menulis rencana pengembangan diri tim, dan mengembalikan `needs_human=true` + `human_question` spesifik. Dilarang mengembalikan `approved=false` tanpa `needs_human=true` (SOP-B2).
- Setiap verdict QA wajib menyebutkan kelas kegagalan di baris pertama laporan.

### SOP-8: Registry AC/EC Tunggal
- Buat `docs/qa/AC_EC_REGISTRY.md` sebagai sumber daftar ID: `ID | PRD pemilik | status definisi | file:baris`.
- Gate membaca registry, **bukan** matrix kanonik `docs/qa/TRACEABILITY_MATRIX.md`.
- ID baru wajib didaftarkan saat PRD disetujui; ID tak terdaftar → blocker dengan pemilik = PM.
- Matrix addendum (R1..R4) wajib mencantumkan baris `Cakupan matrix: <SCOPE_IDS>` agar tidak diperlakukan sebagai matrix penuh.

---

## 4. Tindakan pencegahan agar kebuntuan tidak terulang

1. **Pre-flight Planning:** PM menuliskan `SCOPE_IDS` + `OUT_OF_SCOPE_IDS` di PRD fitur sebelum Gate #1. (Mencegah kasus AC-09.)
2. **Pre-flight Gate Review:** sebelum delegasi, PM memverifikasi setiap ID yang akan dituntut gate dapat di-resolve (grep definisi). ID tanpa definisi → ditulis sebagai `BLOCKED_UNDEFINED_ID` di PRD. (Mencegah kasus AC-10/EC-08.)
3. **Budget guard:** maksimum 2 retry untuk kelas IMPL_DEFECT dan 1 untuk EVIDENCE_GAP; freeze otomatis setelahnya.
4. **Tooling honesty:** bila grep mengembalikan NO_MATCHES untuk pola yang seharusnya ada (E-06), catat sebagai EVIDENCE GAP dan ganti bukti ke read_file slice; jangan mengarang isi.
5. **Routing gate:** permintaan perubahan logika gate hanya boleh dieksekusi oleh orkestrator/human; sub-agent tidak boleh menegosiasikan gate sendiri (boundary PM).

---

## 5. Budget Token & Risiko per Fase (rencana perbaikan proses)

| Fase | Aktivitas | Estimasi token | Risiko | Mitigasi |
|---|---|---|---|---|
| F1 | Registrasi AC/EC + scope closure di PRD | ~60k | salah daftar ID | verifikasi grep 1× per ID |
| F2 | Patch logika gate (oleh human/orkestrator) | ~80k | gate terlalu longgar | SCOPE_IDS tetap tertutup + larangan melonggarkan test yang sudah benar |
| F3 | Re-run gate 1× | ~80k | gagal karena ID lain | registry source of truth |
| F4 | Retro & pembaruan playbook | ~40k | SOP tumpang tindih | konsolidasi ≤200 baris mengikuti retrospective-protocol |

**Total perkiraan:** ≤260k token (jauh di bawah anggaran efisiensi). Proyek sudah membakar 5.34M token, sebagian besar pada 3 retry gate yang tidak berprospek — penekanan SOP-7 dimaksudkan untuk menghentikan pemborosan jenis ini.

---

## 6. Keputusan yang menunggu HUMAN (blocking)

- **H-DEC-1:** Cabut tuntutan baris bukti untuk `AC-10` dan `EC-08` (tidak terdefinisi di repo) — **atau** daftarkan definisi resminya di `docs/PRD_RELEASE_BY_TAG.md` dengan acceptance criteria terukur.
- **H-DEC-2:** Setujui scope-closure: `AC-09` dipetakan ke bukti dokumentasi (`docs/devops/RELEASE_AND_ROLLBACK.md`) tanpa menuntut matrix addendum R4 berubah menjadi matrix penuh.
- **H-DEC-3:** Setujui SOP-6/7/8 sebagai aturan tim (validasi `role_evolutions`).

Sampai H-DEC-1..3 dijawab, pekerjaan fitur release-by-tag **dibekukan** (bukan di-retry) dan tidak ada PR baru yang dibuka.
