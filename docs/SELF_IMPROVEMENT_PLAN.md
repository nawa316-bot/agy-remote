# Self-Improvement Plan — Menghentikan Kebuntuan Konflik PR (`proj-2f6ce721`)

**Status:** ESCALATION (retry > 3 / pola berulang)
**Fokus:** Perbaikan proses tim, bukan perbaikan fitur/PR langsung.

## 1. Tujuan
Menghilangkan loop retry pada PR `feat(proj-1add1ead): agy remote` dan mencegah terulangnya kebuntuan serupa.

## 2. Akar Masalah (5 Whys ringkas)
1. Gejala: PR masih conflict dengan `main` meskipun seluruh static tests lulus.
2. Why: branch fitur tidak strictly ahead dari `origin/main`, atau memuat penulisan ulang riwayat yang tidak boleh diteruskan.
3. Why: tidak ada gerbang wajib preflight topologi merge sebelum PR dibuka.
4. Why: SOP lama mengizinkan iterasi rewrite riwayat dan manual handoff tanpa checklist deterministik.
5. Why: tidak ada batas retry dan tidak ada aturan sanitasi flag terlarang pada dokumen handoff.

Sandbox juga memblokir `git push`/`gh pr create`, sehingga handoff manual menjadi titik rawan inkonsistensi.
Selain itu, sandbox menolak `python3 -m unittest discover -s tests` dari role `architect` (exit 126 SANDBOX_DENIED), membuktikan pentingnya pemetaan role-tool yang eksplisit.

## 3. Perbaikan Proses Konkret

### 3.1 Preflight Wajib Sebelum PR (DEV/OPS + ARCHITECT)
Wajib lulus semua, jika gagal STOP:
- `git fetch origin --prune`
- `git merge-base origin/main HEAD` harus sama persis dengan `git rev-parse origin/main`.
- `git diff --name-only --diff-filter=U` harus kosong.
- `git status --porcelain` harus kosong.
- Scan seluruh workspace untuk `<<<<<<<`, `=======`, `>>>>>>>` harus 0 temuan.
- Maksimal 1 commit baru sejak origin/main (strictly ahead / fast-forwardable), kecuali penambahan branch arsip yang jelas.

### 3.2 Larangan Total Force Flags di Histori Bersama
- Dilarang `--force`, `--force-with-lease`, dan ekuivalennya untuk branch yang memiliki PR terbuka.
- Untuk menyelesaikan unrelated history, gunakan jalur aman Option B: branch baru dari `origin/main`, checkout seluruh tree fitur, commit tunggal, buka PR baru; jangan menulis ulang branch lama.
- Setiap dokumen handoff harus lolos `tests/test_public_visibility_contracts.py`; literal flag terlarang otomatis memblokir commit.

### 3.3 Batas Retry Conflict Resolution
- Maksimal **1** percobaan perbaikan konflik per PR.
- Jika percobaan kedua masih gagal (retry > 1), WAJIB berhenti dan eskalasi ke PM untuk menjalankan self-improvement plan. Dilarang membuka PR ketiga dengan pendekatan yang sama.
- Setiap retry wajib dicatat di `docs/devops/DEPLOYMENT_LOG.md` dengan bukti command exit code.

### 3.4 Full-Suite Gate Truthfulness
- Klaim `python3 -m unittest discover -s tests -v` PASS hanya boleh ditulis jika seluruh suite (devops, qa, security, publish hygiene, public visibility) exit 0 dan jumlah test aktual dicantumkan.
- Dilarang mengklaim full suite lulus berdasarkan subset atau file test parsial.
- Wajib menyertakan conflict marker scan di gate PR QA, bukan hanya kelulusan static tests.

### 3.5 Review Merge Safety oleh Architect
Checklist minimal sebelum menyetujui:
- `merge-base == origin/main`
- `git rev-list --count origin/main..HEAD` bertambah linear
- `git diff --name-only --diff-filter=U` kosong
- `git diff --stat origin/feature HEAD -- app` kosong (membuktikan tidak ada perubahan aplikasi yang tak disengaja)
- Tidak ada secret / forbidden flags di dokumen handoff
- Full suite exit 0, conflict scan 0 temuan

### 3.6 Sandbox Role Permission Gate (No Cross-Role Tool Invocation)
- `python3 -m unittest discover -s tests` HANYA boleh dieksekusi oleh role yang diizinkan sandbox (saat ini qa-tester; bukan architect/PM/devops/security-engineer jika tidak diizinkan).
- Architect/PM wajib menyerahkan eksekusi test ke qa-tester melalui `ask_peer` atau handoff tertulis; dilarang mencoba `run_command` python3 dari role yang tidak diizinkan.
- Setiap percobaan `run_command` yang ditolak sandbox (exit 126 SANDBOX_DENIED) dianggap retry yang tidak produktif dan masuk hitungan batas retry.
- Sebelum mengklaim PASS, qa-tester menjalankan full-suite di branch yang sudah lolos preflight dan mencatat exit code + jumlah test.

## 4. Indikator Keberhasilan / DoD
- PR baru dibuka hanya setelah preflight lulus.
- Tidak ada retry > 1 pada konflik merge berikutnya.
- QA report mencatat jumlah test aktual dan conflict scan.
- Tidak ada command `run_command python3` yang dieksekusi dari role `architect`/`pm`; semua eksekusi test dilakukan oleh `qa-tester`.
- `docs/devops/*.md` tidak memuat literal flag terlarang.
- Setiap handoff manual berisi perintah non-force dan status environment yang jelas.

## 5. Evidence
- `docs/retrospective/POSTMORTEM_proj-1add1ead.md`
- `docs/devops/MERGE_CONFLICT_RESOLUTION_2f6ce721.md`
- `docs/qa/QA_REPORT_MERGE_CONFLICT_2f6ce721.md`
- `docs/review/ARCHITECT_REVIEW_MERGE_SAFETY_2f6ce721_R6_FINAL.md`
- Riwayat eskalsi retry: `retry > 3`, PR `feat(proj-1add1ead): agy remote`.
- Output sandbox terbaru: `python3 -m unittest discover -s tests` exit 126: SANDBOX_DENIED: Binary 'python3' is not allowed for role 'architect'.
