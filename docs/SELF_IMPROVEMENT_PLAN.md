# Self-Improvement Plan — Objektif Verifikasi Konflik & Handoff Push (`proj-2f6ce721`)

**Status:** ESCALATION (retry > 3 / pola berulang) — **Living document**: satu-satunya sumber rujukan SOP; dilarang membuat dokumen handoff/review baru per iterasi.
**Fokus:** Perbaikan proses tim; bukan pengerjaan fitur/PR langsung.

## 1. Tujuan
Menghentikan loop retry PR `feat(proj-1add1ead): agy remote` dan mencegah kebuntuan serupa dengan:
- verifikasi konflik objektif lokal,
- handoff push transparan lewat satu living document,
- gate prepublish_scan pasca-push,
- penghentian operasi sandbox saat human mengambil alih push.

## 2. Akar Masalah
- Menyimpulkan konflik dari banner GitHub tanpa verifikasi lokal (melanggar SOP-1).
- Commit lokal belum ter-push; branch tertinggal, bukan konflik nyata.
- Handoff push tanpa SHA lokal vs remote; ahead/behind tidak terlihat.
- Dokumen handoff/review baru setiap iterasi menumpuk untracked file dan berisiko konflik working tree.
- Tidak ada gate `prepublish_scan.py` pasca-push sebelum merge publik.
- Human telah memutuskan mengambil alih commit/push; tim masih mencoba operasi git/gh di sandbox.

## 3. Aturan SOP Baru

### SOP-0: Human Takeover Gate (semua role)
Jika human menyatakan akan commit/push sendiri:
1. PM mencatat status `HUMAN_TAKEOVER` dan menutup task retry/conflict resolution.
2. Semua role dilarang menjalankan `git push`, `gh pr`, atau operator shell di sandbox terkait PR ini sampai human memberikan bukti push.
3. Bukti push human wajib berupa: SHA lokal, SHA remote, ahead/behind count, exit code (atau tautan GitHub yang menunjukkan mergeable=CLEAN).
4. Tim menunggu bukti tersebut sebelum melanjutkan review/QA; tidak ada PR baru sampai evidence masuk.

### SOP-1: Objective Merge Readiness Gate (DevOps/Architect/PM)
Sebelum menyimpulkan konflik, jalankan lokal:
1. `git fetch origin`
2. `git merge-base --is-ancestor origin/main HEAD` -> catat exit code.
3. `git merge-tree --write-tree origin/main HEAD` -> catat exit code & pastikan tidak ada section `CONFLICT`.

Interpretasi:
- Keduanya exit 0 & tidak ada `CONFLICT` -> branch aman; jika GitHub masih konflik, akar masalahnya adalah commit lokal belum ter-push, bukan konflik nyata.
- Salah satu exit != 0 atau ada `CONFLICT` -> konflik nyata; lanjut SOP-3.

### SOP-2: Push Handoff Evidence
Setiap handoff push (termasuk human) wajib mencantumkan:
- `git rev-parse HEAD`
- `git rev-parse origin/feat/agy-remote-1add1ead` (setelah fetch)
- `git rev-list --left-right --count origin/feat/agy-remote-1add1ead...HEAD`
- exit code push; jika sandbox menolak catat `MANUAL_PUSH_NEEDED` beserta exit code.
Format satu baris:
`PUSH_OK|lokal=<sha>|remote=<sha>|ahead=<N>|behind=<M>|exit=0`
atau `MANUAL_PUSH_NEEDED|...|exit=<n>`

### SOP-3: Freeze PR & Batas Retry (PM)
- Retry conflict resolution maksimal **1 kali**. Jika gagal atau manual handoff belum selesai setelah 2 percobaan, hentikan pengerjaan fitur, jalankan self-improvement plan, dan jangan izinkan PR baru sampai preflight checklist lengkap.
- Sign-off merge hanya diberikan bila SOP-1 & SOP-2 terpenuhi, prepublish_scan exit 0, dan QA full-suite exit 0.

### SOP-4: Sandbox Role Command Allowlist
- `architect`: hanya review dokumen & approval objektif; dilarang `gh`, `git push`, operator shell `&&`/`|`.
- `devops`: hanya `git add`, `git commit`, `git fetch`, `git merge-base`, `git merge-tree`, `python3 security/prepublish_scan.py`; dilarang `gh` dan operator shell.
- `qa-tester`: hanya `python3 -m unittest discover -s tests -v`, `python3 security/prepublish_scan.py`, dan laporan.
- `pm`: hanya `read_file`, `write_file`, `edit_file`, `ask_peer`; tidak menjalankan command shell.

### SOP-5: Preflight Checklist Tanda Tangan (semua role)
Sebelum merge:
- [ ] DevOps/human: `PUSH_OK` atau `MANUAL_PUSH_NEEDED` + evidence SOP-2.
- [ ] DevOps: SOP-1 exit 0 keduanya.
- [ ] DevOps/QA: `python3 security/prepublish_scan.py` exit 0 setelah push (gate terakhir sebelum merge publik).
- [ ] QA: full-suite exit 0.
- [ ] Architect: review tidak berubah sejak R-final; tahan approval sampai SOP-1 & SOP-2 hijau dan prepublish_scan hijau.
- [ ] PM: sign-off final hanya setelah semua kotak tercentang.

### SOP-6: Living Handoff Document (semua role, wajib)
- Satu-satunya dokumen handoff: `docs/devops/MANUAL_PUSH_HANDOFF_2f6ce721.md`.
- Wajib berisi tabel riwayat: `Tanggal | Pemicu | SOP-1 exit | SOP-2 evidence | Prepublish scan | Keputusan`.
- Setiap iterasi cukup update/append baris pada living doc; **dilarang** membuat file `R10/R11` atau dokumen review baru.
- File lama dianggap snapshot usang; semua rujukan wajib menunjuk living doc.

### SOP-7: Prepublish Scan Gate (pasca-push)
- Setelah terbukti `PUSH_OK` atau `MANUAL_PUSH_NEEDED` dengan evidence lengkap, jalankan `python3 security/prepublish_scan.py`.
- Exit 0 wajib sebelum Architect memberikan approval merge publik.
- Jika non-zero, tahan merge sampai diperbaiki; jangan andalkan commit lokal yang belum ter-scan.

## 4. Perubahan Alur setelah Keputusan Human
- Human mengambil alih commit & push sebagai penyelesaian sementara.
- Tim tidak lagi mencoba push/PR di sandbox untuk PR ini.
- Perbaikan flow sistem oleh human akan menghapus keterbatasan sandbox git/gh di masa depan; sampai saat itu sandbox dianggap hanya verifikasi lokal/read-only + prepublish_scan.

## 5. Bukti & Referensi
- Living doc: `docs/devops/MANUAL_PUSH_HANDOFF_2f6ce721.md` (tabel riwayat, satu-satunya sumber handoff)
- `docs/devops/DEPLOYMENT_LOG.md`
- `security/prepublish_scan.py`
- `docs/review/PM_FINAL_SIGNOFF_CI_PUBLISH.md`
- `docs/SELF_IMPROVEMENT_PLAN.md` (living document ini)
