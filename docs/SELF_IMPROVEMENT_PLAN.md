# Self-Improvement Plan — Living SOP Tim (multi-insiden)

**Versi:** 3.5.0 (v3.4.0 → v3.5.0: tambah SOP-C13 `Terminal Closure Token & Peer-Poll Budget`; SOP-C11 digabung ke SOP-C12 (SUPERSEDED, ID dipertahankan sebagai penunjuk); v3.3.0 → v3.4.0: tambah SOP-C12 `Escalation Terminal Closure & Delta-Evidence Gate`; v3.2.0 → v3.3.0: tambah SOP-C10 `Verdict Tanpa Bukti Bukan CODE_FAILURE` dan SOP-C11 `Self-Improvement Trigger Kebuntuan`; v3.1.0 → v3.2.0: tambah SOP-C8 `Verdict Tanpa Temuan Bukan Kegagalan`; v3.0.0 → v3.1.0: tambah SOP-C7 `Escalation Re-Entry Tanpa Delta`; konsolidasi ESCALATION `proj-cbcfddd5`) — **Living document**: satu-satunya sumber rujukan SOP tim; dilarang membuat file `SELF_IMPROVEMENT_PLAN_R*.md` atau log/review baru per iterasi.
**Fokus:** Perbaikan proses tim; bukan pengerjaan fitur/PR langsung.
**Cakupan:** Part A — Konflik & handoff push (`proj-2f6ce721`) · Part B — Publish-evidence deadlock (`proj-cbcfddd5`) · Part C — `git_blocked` + tool blind spot + konflik SOP vs kebijakan orkestrator (`proj-cbcfddd5`, retry > 3).
**Changelog v3:** (1) Duplikasi ID diperbaiki: Living Handoff `SOP-6`→`SOP-9`, Prepublish Scan `SOP-7`→`SOP-10` (`SOP-6` tetap Traceability Scope Closure, `SOP-7` tetap Klasifikasi Gate). (2) `SOP-B2` & `SOP-B6` direvisi ke v2 agar selaras kebijakan publish orkestrator (v1 dinyatakan **SUPERSEDED**). (3) Tambah Part C (`SOP-C1`..`SOP-C6`).

---

## Bagian 1 — SOP Inti Merge, Handoff & Traceability (SOP-0..SOP-10)

### SOP-0: Human Takeover Gate (semua role)
Berlaku HANYA bila human secara eksplisit menyatakan mengambil alih commit/push: PM mencatat `HUMAN_TAKEOVER`, menutup task retry, dan melarang semua role menjalankan `git push`/`gh` sampai bukti push human masuk (SHA lokal, SHA remote, ahead/behind, exit code atau mergeable=CLEAN). Di luar deklarasi eksplisit ini, publish mengikuti alur orkestrator (SOP-B2 v2), bukan meminta human mengetik perintah terminal.

### SOP-1: Objective Merge Readiness Gate (devops/architect/pm)
Sebelum menyimpulkan konflik, verifikasi lokal oleh role yang memiliki `run_command`: `git merge-base --is-ancestor origin/main HEAD` dan `git merge-tree --write-tree origin/main HEAD` (catat exit code & section `CONFLICT`). Keduanya exit 0 tanpa `CONFLICT` = branch aman; banner konflik GitHub pada commit lokal yang belum ter-push bukan konflik nyata. PM tidak menjalankan shell — PM membaca bukti verbatim.

### SOP-2: Push Handoff Evidence (devops/orkestrator)
Format satu baris: `PUSH_OK|lokal=<sha>|remote=<sha>|ahead=<N>|behind=<M>|exit=0` atau `MANUAL_HANDOFF_REQUIRED|branch=<b>|local_sha=<sha>|...`. Sub-agent tidak pernah `git push`; publish dijalankan orkestrator (pre-push check → preview & konfirmasi sesi → commit/push/PR otomatis).

### SOP-3: Freeze PR & Batas Retry (pm)
Retry conflict resolution maksimal **1 kali**; manual handoff belum selesai setelah 2 percobaan → hentikan fitur, jalankan self-improvement plan, larang PR baru sampai preflight lengkap. Sign-off merge memerlukan SOP-1, SOP-2, prepublish scan exit 0, dan QA full-suite exit 0.

### SOP-4: Sandbox Role Command & Tool Allowlist (semua role)
- `pm`: tanpa shell/`run_command`; hanya `read_file`, `list_files`, `grep_search`, `edit_file`, `write_file`, `ask_peer`, `artifacts`.
- `architect`: review dokumen/diff & verdict objektif; dilarang `gh`, `git push`, operator shell `&&`/`|`, dan dilarang memanggil tool yang tidak terdaftar di sandbox-nya.
- `devops`: edit workflow/script terarah, `git add`/`git commit` lokal bila diizinkan, verifikasi lokal; **dilarang** `git push`/`gh` (diblokir sandbox, exit 126).
- `qa-tester`: menulis hanya di `tests/` dan `docs/qa/`; menjalankan suite via `python3 tests/suite_report.py` / `python3 -m unittest discover -s tests -v`; dilarang `git push`/`gh`.
- `check_ci_status`: hanya dipanggil oleh role/orkestrator yang memiliki tool tersebut di sandbox-nya (default: orkestrator).

### SOP-5: Preflight Checklist Tanda Tangan (semua role)
- [ ] `SCOPE_VERDICT` lokal PASS dengan bukti verbatim (suite exit 0 + jumlah test, review tanpa temuan terbuka pada `SCOPE_IDS`).
- [ ] `PUBLISH_VERDICT` tercatat eksplisit (`PUSH_OK` / `MANUAL_HANDOFF_REQUIRED` / `CI_CONFIRM_PENDING`) — tidak dicampur ke `SCOPE_VERDICT`.
- [ ] SOP-1 exit 0 (bila merge ke main) & tidak ada konflik marker.
- [ ] Prepublish scan exit 0 dijalankan oleh orkestrator/role berkapabilitas pada alur publish (bukan syarat untuk `SCOPE_VERDICT` lokal).
- [ ] Tidak ada retry aktif untuk blocker non-retryable (SOP-B1).

### SOP-6: Traceability Scope Closure (pm/qa-tester)
Setiap PRD fitur WAJIB memuat `SCOPE_IDS` (himpunan AC/EC **tertutup**) + tabel `OUT_OF_SCOPE_IDS` (`ID | PRD pemilik | alasan | bukti`). Gate DILARANG menuntut ID di luar `SCOPE_IDS`. ID yang tidak dapat di-resolve ke satu baris definisi PRD (verifikasi grep/read_file oleh PM sebelum delegasi) ditulis `BLOCKED_UNDEFINED_ID` di PRD — bukan diserahkan sebagai FAIL ke role pelaksana. (Bukti: `AC-10`/`EC-08` NO_MATCHES di `docs/`; `AC-09` terdefinisi di `docs/PRD_RELEASE_BY_TAG.md` L68.)

### SOP-7: Klasifikasi Kegagalan Gate & Kebijakan Retry (semua role)
Baris pertama setiap verdict QA/review wajib menyebut kelas:
- `IMPL_DEFECT` (kode/workflow salah pada artefak yang berubah) → retry BOLEH, maks **2**.
- `EVIDENCE_GAP` (test belum dijalankan/log belum dilampirkan, bukan blind spot tool) → retry **1×** dengan perintah verifikasi eksplisit.
- `GATE_DEFECT` (ID hantu, matrix addendum dituntut jadi matrix penuh, probe tool buta, tool tidak tersedia di sandbox role) → **0 retry implementasi**; 1× klarifikasi ke PM/orkestrator, lalu freeze/eskalasi sesuai SOP-B2 v2.
- **Freeze-2:** pesan gate identik ≥2 retry tanpa delta artefak → hentikan retry fitur, perbarui living SOP ini, dan jangan pernah mengembalikan `approved=false` tanpa `needs_human=true` untuk kondisi yang memang menunggu keputusan human.

### SOP-8: Registry AC/EC Tunggal & Living Matrix (qa-tester/pm)
Gate membaca `docs/qa/AC_EC_REGISTRY.md` (`ID | PRD pemilik | status definisi | file:baris`) dan **satu living matrix per fitur** (mis. `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG.md`) yang di-update in-place — bukan menuntut matrix addendum `_R3`/`_R4` menjadi lengkap. Bila addendum dipakai, wajib ada baris `Cakupan matrix: <SCOPE_IDS>`.

### SOP-9: Living Handoff Document (semua role) — *sebelumnya SOP-6 kedua*
Satu-satunya dokumen handoff push untuk insiden `proj-2f6ce721` adalah `docs/devops/MANUAL_PUSH_HANDOFF_2f6ce721.md` (tabel riwayat `Tanggal | Pemicu | SOP-1 exit | SOP-2 evidence | Prepublish scan | Keputusan`). Untuk insiden lain, gunakan living deployment log fitur yang sudah ada. Dilarang membuat file `_R10`/`_R11`/`_R5` baru per iterasi.

### SOP-10: Prepublish Scan Gate (orkestrator/devops) — *sebelumnya SOP-7 kedua*
`python3 security/prepublish_scan.py` dijalankan pada alur publish pasca-commit/push oleh orkestrator atau role yang memiliki `run_command` dan file `security/prepublish_scan.py`. Exit non-zero menahan merge publik, **bukan** alasan me-retry `git push` dari sub-agent.

---

## Bagian 2 — SOP Blocker Eksternal & Publish (SOP-B1..SOP-B6)

### SOP-B1: Blocker Taxonomy & Retry Policy (semua role)
- **RETRYABLE:** `code_review_rejected` / `qa_rejected` kelas `IMPL_DEFECT` dengan delta artefak nyata (batas SOP-3/SOP-7).
- **NON-RETRYABLE:** `git_blocked` / `git push` atau `gh` exit 126 `SANDBOX_DENIED`, `BLOCKED_QUOTA`, `BLOCKED_AUTH`, tool tidak tersedia di sandbox role, `GATE_DEFECT`. Terdeteksi **1×** → langsung berhenti mencoba operasi itu; dilarang retry ke-2 dengan penyebab sama.

### SOP-B2 (v2 — menggantikan v1 yang SUPERSEDED): Scope-PASS + Publish-Blocked (pm/semua role)
Bila `git_blocked` / push / `gh` diblokir sandbox:
1. **Jangan retry** `git push`/`gh` dan jangan tugaskan sub-agent lain mengulanginya.
2. Catat `MANUAL_HANDOFF_REQUIRED` + `PUBLISH_VERDICT=MANUAL_HANDOFF_REQUIRED` + paket handoff (SOP-B6) di `summary`/`artifacts`/living log, lalu **lanjutkan tanpa push**.
3. **JANGAN menahan `approved`/`reject` scope hanya karena push diblokir** (kebijakan Git/Publish orkestrator). `approved=false` hanya untuk temuan scope/review/QA yang nyata pada artefak.
4. `needs_human=true` hanya bila ada keputusan human yang benar-benar blocking di luar publish rutin (mis. H-DEC `GATE_DEFECT` yang hanya bisa diputus human/orkestrator). Bila dipakai, wajib sertakan paket handoff lengkap dan larang retry otomatis. *Alasan revisi: SOP-B2 v1 mewajibkan `approved=false` + instruksi push manual ke human — terbukti memicu loop eskalasi dan bertentangan dengan kebijakan orkestrator.*

### SOP-B3: Split Verdict — Scope vs Publish (architect/qa-tester/pm)
Setiap verdict memisahkan `SCOPE_VERDICT` (bukti lokal) dan `PUBLISH_VERDICT` (`NOT_REQUIRED | PUSH_OK | MANUAL_HANDOFF_REQUIRED | CI_CONFIRM_PENDING`). `MANUAL_HANDOFF_REQUIRED` dan `CI_CONFIRM_PENDING` bukan alasan menahan `SCOPE_VERDICT` dan bukan pemicu retry otomatis.

### SOP-B4: No-Delta Review Freeze (architect/qa-tester)
Sebelum review/QA ulang, bandingkan hash/isi file dalam scope sejak verdict terakhir. Tidak ada delta → kembalikan verdict sebelumnya + label `NO_DELTA` (tanpa re-review penuh, tanpa file laporan baru).

### SOP-B5: Sandbox Capability Preflight di PRD (pm)
Sejak Planning, PRD wajib memuat tabel **Kemampuan Sandbox vs Kebutuhan Brief**: ketersediaan `run_command`, `check_ci_status`, `git push`/`gh` (selalu diblokir untuk sub-agent), JDK/Android SDK, dan keberadaan `tests/`/`security/`. Ujung alur publish di PRD = `MANUAL_HANDOFF_REQUIRED` oleh orkestrator + AC paket handoff, bukan exit 0 `git push` oleh sub-agent. Estimasi token mengasumsikan 1 ronde review per delta artefak.

### SOP-B6 (v2): Handoff Packet Format (devops/pm)
Satu baris + daftar file berubah:
`MANUAL_HANDOFF_REQUIRED|branch=<branch>|local_sha=<sha>|changed_files=<n>|tests=<exit>|review=<verdict>|ci=CI_CONFIRM_PENDING`
Paket ini ditujukan ke **orkestrator** (yang menjalankan pre-push check, preview, konfirmasi sesi, dan push/PR otomatis). **Dilarang** meminta human mengetik perintah terminal. Setelah push orkestrator, konfirmasi CI memakai tuple lengkap (SOP-C3); sampai run target hijau terverifikasi, status tetap `CI_CONFIRM_PENDING`.

---

## Bagian 3 — Part C: Rencana Pengembangan Diri Tim untuk Eskalasi `git_blocked` + Tool Blind Spot

### C.1. Bukti Terverifikasi (tanpa asumsi)
| ID | Bukti | Sumber | Kesimpulan |
|---|---|---|---|
| E-C1 | Sandbox note eskalasi: `list_files(path='tests')` → `[]`; `grep_search` pada `tests/` dan `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TA` | Prompt eskalasi PM | Output tool negatif; path `..._BY_TA` terpotong/tidak lengkap |
| E-C2 | `list_files` (step 1 sesi ini) mengembalikan **14 file** di `tests/` (`test_release_r3_static_guards.py`, `suite_report.py`, `run_stdlib_suite.py`, dll.) | Tool output sesi ini | `tests/` TIDAK kosong → E-C1 adalah blind spot tool/path |
| E-C3 | Workspace File Tree memuat `docs/qa/TRACEABILITY_MATRIX_RELEASE_BY_TAG.md`, `_R3.md`, `_R4.md`; tidak ada `..._BY_TA` | Workspace File Tree | Grep pada path terpotong memang menghasilkan NO_MATCHES |
| E-C4 | `SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 EXIT=0` (PyYAML & stdlib fallback); EG-02 mencatat `list_files('tests') -> []` = "blind spot tooling, hasil tidak konklusif" | `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md` L24-L38, L75 | Suite lokal hijau; `list_files=[]` sudah dikenali tidak konklusif |
| E-C5 | `grep '^#{1,3} '` pada `docs/SELF_IMPROVEMENT_PLAN.md` → NO_MATCHES padahal `read_file` menampilkan heading; `grep 'name: '` pada `release.yml` → NO_MATCHES | R5 E-06; ep-b8baa247 | Anomali `grep_search` berulang lintas file |
| E-C6 | Log devops R4 L6 = `PATCH_NOT_APPLIED` (step budget 9/10 habis), tetapi QA R4 L50 melaporkan 2 test yang sebelumnya FAIL kini **PASS** pada 193/193 | `DEPLOYMENT_LOG_RELEASE_BY_TAG_R4.md` vs `QA_REPORT_RELEASE_BY_TAG_R4.md` | Log status basi/tidak terikat SHA tree & tidak di-update setelah delta |
| E-C7 | SOP-B2 v1 mewajibkan `approved=false` + instruksi push ke human saat `git_blocked`; kebijakan orkestrator melarang menahan approved/reject karena push diblokir & melarang meminta human mengetik perintah terminal | Living doc lama L135-L140 vs kebijakan orkestrator & prompt eskalasi | Konflik aturan internal = pemicu langsung loop eskalasi |
| E-C8 | Living doc lama memiliki dua `SOP-6` (L65, L83) dan dua `SOP-7` (L68, L89) | `read_file` living doc lama | Rujukan SOP ambigu; diperbaiki di v3 ini |

### C.2. Akar Masalah (5 Whys)
1. **Mengapa `git_blocked` memicu eskalasi berulang?** Karena SOP-B2 v1 menyuruh PM menahan `approved=false` dan meminta aksi push manual saat push memang diblokir sandbox.
2. **Mengapa itu menjadi loop tanpa delta?** Karena `git_blocked` non-retryable bagi sub-agent dan orkestrator sudah memiliki alur publish otomatis; `approved=false` tanpa perubahan artefak dibaca sebagai kegagalan yang harus diulang.
3. **Mengapa muncul tuntutan bukti tambahan yang mustahil?** Karena `list_files=[]` dan `grep NO_MATCHES` (termasuk pada path terpotong `..._BY_TA` atau anomali regex) diperlakukan sebagai bukti file/test/ID tidak ada, lalu dijadikan dasar FAIL/retry.
4. **Mengapa artefak saling bertentangan?** Karena delegasi tidak atomik (devops kehabisan step 9/10 sebelum edit), log tidak diikat SHA tree dan tidak diperbarui, serta gate memakai probe tool yang buta (grep matrix untuk `SUITE_TOTAL`, grep `path='tests'`) alih-alih sumber kebenaran.
5. **Mengapa tidak dicegah di hulu?** Karena PRD/delegasi tidak memeriksa kapabilitas tool per role, tidak ada aturan wajib cross-check bukti negatif, dan living SOP tidak memiliki kontrol keunikan ID maupun konsistensi dengan kebijakan orkestrator.

### C.3. SOP Baru Part C (SOP-C1..SOP-C6)

#### SOP-C1: Negative Tool Output Non-Conclusive (semua role)
`list_files(path=X)` → `[]` atau `grep_search` → `NO_MATCHES` **tidak pernah cukup** untuk menyatakan file/test/ID tidak ada atau menjatuhkan `IMPL_DEFECT`. Sebelum klaim ketiadaan, wajib cross-check minimal **2 cara independen**: (a) `list_files` tanpa `path` atau pada direktori parent; (b) `read_file` langsung ke path lengkap yang terdaftar di Workspace File Tree; (c) `grep_search` literal sederhana tanpa `path` dan tanpa anchor regex; (d) untuk test, `python3 -m unittest discover -s tests -p '<pola>' -v` oleh role ber-`run_command` (catat `Ran N tests` + exit code). Jika hasil bertentangan atau path tampak terpotong → label `TOOL_BLIND_SPOT` / `EVIDENCE_GAP` (bukan `IMPL_DEFECT`, **0 retry implementasi**). Dilarang mengarang isi/nomor baris saat bukti belum konklusif (ep-b8baa247).

#### SOP-C2: External Blocker Fast-Terminal & No-Push (semua role)
Begitu `git_blocked` / exit 126 `SANDBOX_DENIED` / `BLOCKED_QUOTA` / `BLOCKED_AUTH` terdeteksi: hentikan operasi remote saat itu juga, jangan coba tool/perintah alternatif untuk menembus sandbox, tulis `MANUAL_HANDOFF_REQUIRED` sesuai SOP-B2 v2 & SOP-B6 v2, dan lanjutkan pekerjaan lokal yang masih sah tanpa push.

#### SOP-C3: Tool Matching & CI Evidence Tuple (pm/architect/qa-tester)
- PM wajib mencocokkan setiap tool yang disebut instruksi delegasi dengan daftar tool dinamis sandbox role tujuan **sebelum** mengirim tugas. Dilarang menugaskan `check_ci_status` atau `git push`/`gh` ke sub-agent yang tidak memilikinya; gunakan sumber bukti alternatif (`CI_CONFIRM_PENDING` + log orkestrator, `MANUAL_HANDOFF_REQUIRED`).
- Klaim CI wajib mengikat tuple `(workflow, trigger, run id, job verdict)`. Run `Android CI Build` (`build.yml`, push branch, mis. Run #14 id 53159915088) **tidak boleh** dipakai sebagai bukti `release.yml` (trigger push tag `v*.*.*` / `workflow_dispatch`). Selama run target belum ada → `CI_CONFIRM_PENDING`, bukan FAIL kode dan bukan alasan retry.

#### SOP-C4: Gate Evidence Source Contract (qa-tester/architect/pm)
- Kebenaran hasil test = output verbatim runner (`python3 tests/suite_report.py` atau `unittest discover`: `SUITE_TOTAL/PASS/FAIL/ERROR/EXIT`), **bukan** grep `SUITE_TOTAL` di file traceability matrix.
- Kebenaran keberadaan test = `unittest discover` / `read_file`, **bukan** `grep_search(path='tests')` atau `list_files(path='tests')` semata.
- Traceability memakai `SCOPE_IDS` tertutup + `AC_EC_REGISTRY.md` + satu living matrix (SOP-6/SOP-8). Kegagalan gate akibat probe buta, path salah, atau ID di luar `SCOPE_IDS` = `GATE_DEFECT` → perbaiki kontrak gate/registry oleh PM/orkestrator, **jangan** suruh devops mengubah kode fitur.

#### SOP-C5: Atomic Patch, Step Reserve & SHA-Bound Log (devops/pm)
- Delegasi perbaikan = **1 file + 1 verifikasi** (maks 2 file bila satu kontrak tak terpisahkan). Baca slice target dengan `read_file` sebelum `edit_file`; dilarang menebak `target`.
- Sisihkan minimal **2 step terakhir** dari step budget untuk `edit_file` + verifikasi + update log. Jika budget habis sebelum edit, tulis `PATCH_NOT_APPLIED` + spec diff eksak; instance berikutnya yang berhasil mengedit **wajib** memperbarui status itu di living log yang sama.
- Setiap log status wajib mencantumkan `HEAD SHA` (atau hash file target) dan waktu verifikasi. Bila log lama bertentangan dengan hasil QA yang lebih baru pada tree yang sama, verifikasi langsung yang lebih baru menang dan PM/QA merapikan living log sekali (tanpa file `_R5` baru).

#### SOP-C6: SOP Registry Uniqueness & Supersession Hygiene (pm)
- Sebelum menambah SOP ke living doc ini, PM memeriksa keunikan ID (baca daftar heading); ID baru memakai namespace berikutnya yang belum dipakai.
- Aturan yang diganti wajib direvisi inline atau ditandai `SUPERSEDED` dengan penunjuk pengganti — tidak boleh ada dua aturan aktif yang saling bertentangan (khususnya dengan kebijakan Git/Publish orkestrator).
- Rujukan silang antar-SOP wajib memakai ID unik yang benar; total baris living doc dijaga **≤200 baris** melalui konsolidasi, bukan penumpukan file SOP baru.

#### SOP-C7: Escalation Re-Entry Tanpa Delta → Reuse Verdict (pm/semua role)
Eskalasi dapat terpicu ulang dengan retry counter ter-reset (mis. `retry=1` setelah sebelumnya >3) **tanpa delta artefak**. Dalam kondisi itu dilarang membuka ronde review/QA/implementasi baru. PM wajib: (1) membandingkan isi/hash file dalam scope + tuple CI dengan verdict terakhir; (2) bila tidak ada delta → kembalikan verdict terakhir dengan label `NO_DELTA_REUSE` (tanpa laporan/matrix/SOP baru, tanpa retry `git push`/`gh`); (3) pertahankan status yang memang belum dapat dibuktikan — `CI_CONFIRM_PENDING` untuk `release.yml` (trigger push tag `v*.*.*` / `workflow_dispatch`), karena run yang ada hanyalah `Android CI Build` (`build.yml`, mis. Run #13 id 53151748031 & Run #14 id 53159915088) — sampai orkestrator melaporkan run target hijau dengan tuple `(workflow, trigger, run id, job verdict)`; (4) hanya eskalasi yang menyertakan bukti baru (log job target gagal, SHA baru, diff) yang boleh menambah aturan/ronde baru. `(bukti: prompt eskalasi sesi ini retry=1 tanpa log/diff baru; check_ci_status → hanya workflow 'Android CI Build' Run #13/#14; SOP-C3/SOP-B3)`

### C.4. Checklist Penerapan & Metrik Keberhasilan
- [x] Living SOP dikonsolidasi ≤200 baris, duplikasi `SOP-6`/`SOP-7` dihapus, `SOP-B2`/`SOP-B6` v2 selaras kebijakan orkestrator.
- [x] Aturan konkret dikirim via `role_evolutions` (antrean validasi human/curator — tidak langsung mengubah playbook tanpa validasi).
- [x] Status publish proyek dicatat `MANUAL_HANDOFF_REQUIRED` tanpa retry push dan tanpa menahan approval rencana ini.
- [x] SOP-C7 ditambahkan (re-entry tanpa delta → `NO_DELTA_REUSE`); bukti CI sesi ini: hanya `Android CI Build`/`build.yml` Run #13 (53151748031) & Run #14 (53159915088) → `release.yml` tetap `CI_CONFIRM_PENDING`.
- [ ] PM berikutnya menyertakan tabel SOP-B5 + `SCOPE_IDS` (SOP-6) di setiap PRD/replan sebelum delegasi.

**Metrik target (baseline → target):**
- Retry akibat `git_blocked` / exit 126: ≥4 → **0**.
- `IMPL_DEFECT` / retry implementasi yang dipicu `list_files=[]` atau `grep NO_MATCHES` tanpa cross-check: terjadi (EG-02, E-C1) → **0**.
- Duplikasi ID SOP aktif di living doc: 2 pasang → **0**.
- Eskalasi re-entry tanpa delta artefak yang memicu ronde review/QA/implementasi baru: terjadi pada sesi ini (retry=1 tanpa bukti baru) → **0**.
- File log/review/matrix/SOP baru per iterasi tanpa delta: banyak (`_R2`..`_R4`, R5 terpisah) → **0**.
- Token per insiden blocker eksternal: jutaan token (proyek ini 6,32M) → turun **≥80%**.

### SOP-C8: Verdict Tanpa Temuan Bukan Kegagalan (qa-tester/architect/pm)
**Pemicu:** eskalasi `proj-cbcfddd5` dengan feedback `[UNKNOWN] Tidak ada bug Critical/Major terbuka ... Approval bersifat lokal`. Isinya approval dengan catatan batas bukti, tetapi dihitung sebagai retry.
1. Catatan batas bukti ditulis di `summary`/artefak. Field `feedback` hanya untuk defect yang harus diperbaiki; bila tidak ada, isi string kosong.
2. Reject wajib memuat kelas kegagalan, file/test yang gagal, exit code atau pesan error, dan role pemilik perbaikan. Tanpa unsur itu, PM meminta klarifikasi satu kali ke penerbit verdict dan tidak mendelegasikan implementasi.
3. Bila suite lokal EXIT=0, tidak ada bug Critical/Major, dan sisanya hanya konfirmasi CI/publish: `SCOPE_VERDICT=PASS_LOCAL`, `CI=CI_CONFIRM_PENDING`, `PUBLISH_VERDICT=MANUAL_HANDOFF_REQUIRED`, `approved=true`, `needs_human=false`.
4. `PASS_LOCAL` bukan bukti CI. `CI_CONFIRM_PENDING` untuk `release.yml` hanya lunas oleh run `release.yml` itu sendiri, bukan run `build.yml`.

**Metrik:** retry yang dipicu verdict tanpa defect: terjadi → **0**.

### C.5. Budget Token & Risiko per Fase (rencana proses)
| Fase | Aktivitas | Estimasi token | Risiko | Mitigasi |
|---|---|---|---|---|
| F1 | Konsolidasi living SOP v3 + `role_evolutions` | ~35k (sesi ini) | Aturan lama masih dirujuk dari memori | Tandai `SUPERSEDED` eksplisit + nomor SOP unik |
| F2 | Validasi `role_evolutions` oleh human/curator | ~20k | Aturan terlalu ketat/longgar | Batas retry tetap ada untuk `IMPL_DEFECT` murni (SOP-7) |
| F3 | Penerapan preflight SOP-B5/C3 pada replan berikutnya | ~30k | PM lupa mengisi tabel kapabilitas | Jadikan checklist wajib sebelum Gate #1 |
| F4 | Audit metrik setelah 1 siklus publish orkestrator | ~25k | `CI_CONFIRM_PENDING` disalahartikan sebagai gagal | Tegakkan SOP-B3 split verdict & tuple CI |

---

## SOP-C14 — External Blocker Recurrence: Single-Shot Handoff (bukan loop `approved=false`)

**Konteks (proj-0c5e8d5b, retry=1):** brief "Terbitkan release GitHub berdasarkan TAG" berulang sebagai eskalasi dengan blocker eksternal `git_blocked` + kelas `RELEASE_NOT_PUBLISHED / PREREQUISITE_SIGNING_NOT_PROVISIONED`, sementara verdict sebelumnya `approved=false`. Tidak ada retry implementasi kode; satu-satunya bukti CI adalah Run 53184497682 `build.yml` (push main), bukan `release.yml`.

**Aturan (semua role; PM sebagai pemilik verdict):**
1. Kelas external blocker (`git_blocked`/exit 126 `SANDBOX_DENIED`/`BLOCKED_QUOTA`/`BLOCKED_AUTH`/`PREREQUISITE_*_NOT_PROVISIONED`) **tidak boleh** dijawab `approved=false`. Verdict wajib: `approved=true` + `needs_human=true` + `MANUAL_HANDOFF_REQUIRED` + paket handoff (SHA lokal, file berubah, exit test verbatim, aset tertunda).
2. Handoff wajib memuat **blocked prerequisites checklist** yang dapat dipenuhi human di TUI/secret store (mis. `vars.AGY_RELEASE_CERT_SHA256`, secrets `AGY_KEYSTORE_BASE64`/`AGY_KEYSTORE_PASSWORD`/`AGY_KEY_ALIAS`/`AGY_KEY_PASSWORD`, push tag `v1.0.0`). DILARANG meminta human mengetik perintah terminal.
3. Setelah handoff ditulis, PM DILARANG membuka ronde implementasi/review/QA baru. Eskalasi ulang identik tanpa delta artefak → `NO_DELTA_REUSE` (SOP-C7/C12).
4. Bukti CI selalu ber-tuple (workflow, trigger, run id, job verdict). Run `build.yml` pada push main DILARANG diklaim sebagai bukti `release.yml`; status `release.yml` = `CI_CONFIRM_PENDING` sampai run pasca-tag ada (ep-1ab98464).
5. Living doc hanya diperbarui in-place; dilarang membuat file SOP/log/matrix baru per eskalasi (SOP-C6).

**Bukti:** brief retry=1 proj-0c5e8d5b; `docs/PRD_RELEASE_PUBLISH_TAG_V1.md` F-02/F-03/F-04 (release.yml fail-closed butuh vars+secrets); ep-2cec87c4, ep-1ab98464; SOP-B2 v2.

---

## SOP-C9 — Stale Verdict Replay Guard (verdict sudah tertutup delta)

**Konteks (proj-cbcfddd5, retry=1):** eskalasi membawa verdict `[CODE_FAILURE]` R4, sementara `docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md` §1 mencatat `SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 SKIP=0 EXIT=0` dan architect menyatakan EC-R4-01 DITERIMA. Verdict tertinggal dari artefak.

**Aturan:**
1. Sebelum replanning, PM mencocokkan verdict pemicu dengan bukti terbaru: nama test yang disebut, exit code suite (verbatim), dan verdict reviewer untuk ID EC yang sama.
2. Bila defect sudah tertutup delta: jawab `SCOPE_VERDICT=SUPERSEDED_BY_DELTA`, tutup loop, dan DILARANG mendelegasikan ronde implementasi/review/QA baru (bedakan dari SOP-C7 yang tanpa delta sama sekali).
3. Tabel delta-evidence minimal: (file berubah + SHA lokal + `SUITE_TOTAL/PASS/FAIL/ERROR/EXIT` verbatim) dan (verdict reviewer yang menyebut ID EC yang sama).
4. Verdict QA/review wajib mengikat artefak (SHA/commit + nomor suite); bila artefak berubah setelah verdict terbit, verdict otomatis SUPERSEDED, bukan CODE_FAILURE.
5. Gate keamanan artefak wajib fail-closed sebelum build (dilarang pola `if [ -n "$VAR" ]` untuk cert pin / metadata APK vs `needs.contracts.outputs.*`).
6. `CI_CONFIRM_PENDING` bukan kegagalan scoping; pelunasan hanya oleh orkestrator dengan tuple (workflow, trigger, run id, job verdict). Publish tetap `MANUAL_HANDOFF_REQUIRED`.

**Total tambahan di luar sesi ini:** ≤75k token. Tidak ada keputusan human yang blocking untuk rencana proses ini (`needs_human=false`); validasi aturan baru berjalan melalui antrean `role_evolutions`. Pekerjaan fitur release-by-tag tidak dikerjakan dalam rencana ini dan mengikuti alur normal tanpa push sub-agent.

### SOP-C10: Verdict Tanpa Bukti Bukan `CODE_FAILURE` (semua role — pm/qa-tester/architect)
Verdict yang hanya memuat checklist pre-push/instruksi generik **tanpa** (kelas kegagalan + nama test/file + exit code verbatim + SHA) **bukan** defect implementasi. PM wajib: (a) mencocokkan verdict dengan tuple bukti terakhir `(SUITE_TOTAL/PASS/FAIL/ERROR/EXIT + mode suite + SHA)` dan verdict reviewer atas `SCOPE_IDS`; (b) bila defect sudah tertutup delta → `SCOPE_VERDICT=SUPERSEDED_BY_DELTA`; bila tidak ada delta sama sekali → `NO_DELTA_REUSE`; (c) **dilarang** membuka ronde implementasi/review/QA baru, dilarang retry `git push`/`gh`, dan field `feedback` hanya diisi bila ada defect nyata; (d) `CI_CONFIRM_PENDING` untuk `release.yml` hanya lunas oleh tuple `(workflow=release.yml, trigger=push tag v*.*.*|workflow_dispatch, run id, job verdict)` dari orkestrator — run `build.yml` tidak pernah sah. `(bukti: eskalasi proj-cbcfddd5 retry=1 & retry>3 — [CODE_FAILURE] tanpa nama test/exit code; QA_REPORT_RELEASE_BY_TAG_R4 §1 SUITE_TOTAL=193 PASS=193 EXIT=0)`. **Metrik: retry dipicu verdict tanpa defect → 0.**

### SOP-C11: Self-Improvement Trigger Kebuntuan (pm) — **SUPERSEDED** oleh SOP-C12/SOP-C13 (v3.5.0): trigger `retry > 3`, larangan delegasi ulang/file baru, `role_evolutions`, dan metrik kini menyatu di SOP-C12/SOP-C13; ID dipertahankan sebagai penunjuk.

### SOP-C12: Escalation Terminal Closure & Delta-Evidence Gate (pm/semua role)
Saat `retry > 2` atau verdict penolak identik terulang ≥2× tanpa delta artefak, PM wajib menutup loop terminal (`SCOPE_VERDICT=SUPERSEDED_BY_DELTA` atau `NO_DELTA_REUSE`); dilarang membuka ronde implementasi/review/QA baru, mendelegasikan ulang, atau membuat file SOP/log/matrix baru. Hanya living doc ini boleh diperbarui (SOP-C6).
Setiap verdict penolak wajib memuat minimal satu tuple: kelas kegagalan + nama test/file + exit code verbatim + SHA. Tanpa tuple, verdict ditolak sebagai tanpa bukti (SOP-C10), bukan dasar retry. Ronde baru hanya boleh dibuka dengan tabel delta-evidence: file berubah + SHA lokal + exit suite + tuple CI `(workflow|trigger|run id|job verdict)`.
`(bukti: eskalasi proj-cbcfddd5 retry>3 membawa [CODE_FAILURE] berupa checklist pre-push tanpa test/exit aktual; docs/qa/QA_REPORT_RELEASE_BY_TAG_R4.md §1 mencatat SUITE_TOTAL=193 PASS=193 FAIL=0 ERROR=0 SKIP=0 EXIT=0 pada PyYAML dan stdlib-fallback; SOP-C7/C9/C10/C11).` **Metrik: ronde baru tanpa delta → 0; reject tanpa tuple bukti → 0.**
### SOP-C13: Terminal Closure Token & Peer-Poll Budget (pm/semua role)
1. Penutupan loop terminal WAJIB diumumkan sebagai **token satu baris di awal `summary`** agar orkestrator berhenti menghitung retry tanpa menunggu human: `TERMINAL_CLOSED|verdict=<NO_DELTA_REUSE|SUPERSEDED_BY_DELTA>|approved=true|needs_human=false|ci=CI_CONFIRM_PENDING|publish=MANUAL_HANDOFF_REQUIRED`; `feedback` dikosongkan bila tidak ada defect nyata.
2. Eskalasi berlabel `KEBUNTUAN`/'fokus perbaikan proses' TIDAK boleh memicu delegasi fitur, retry push/gh, atau file laporan baru; keluarannya hanya delta living doc ini (ID unik, ≤200 baris, SOP-C6) + `role_evolutions` (target_role, rule, evidence) + metrik target terukur — dan `artifacts` tidak boleh menimpa/memendekkan living doc.
3. Budget peer-poll: maks **1** `ask_peer` per peer per pertanyaan; bila balasan `reached max autonomous steps`/kosong, DILARANG mengulang — pakai artefak repo (QA report/deployment log/matrix) sebagai sumber kebenaran dan catat `PEER_POLL_EXHAUSTED`; re-entry tanpa tuple bukti baru → jawab `TERMINAL_CLOSED` (SOP-C12). `(bukti: 2 dari 3 ask_peer ke qa-tester sesi ini = "Sub-agent 'qa-tester' reached max autonomous steps (2)"; QA_REPORT_RELEASE_BY_TAG_R4 §1 SUITE_TOTAL=193 PASS=193 EXIT=0)` **Metrik: ronde baru tanpa tuple → 0; ask_peer duplikat → 0; file SOP/log baru per eskalasi → 0.**
