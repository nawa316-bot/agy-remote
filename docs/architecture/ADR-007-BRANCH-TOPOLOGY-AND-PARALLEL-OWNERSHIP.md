# ADR-007 — Branch Topology Strategy & Parallel File Ownership Matrix

**Status:** Accepted
**Tanggal:** sesi `proj-2f6ce721` (CODE_REVIEW, round 2)
**Konteks terkait:** `PRD_CONFLICT_RESOLUTION_2f6ce721.md`, `docs/devops/MERGE_CONFLICT_RESOLUTION_2f6ce721.md`, `docs/review/ARCHITECT_REVIEW_MERGE_SAFETY_2f6ce721_R2.md`

---

## 1. Context

PR `feat(proj-1add1ead): agy remote` terus dilaporkan **conflict dengan `main`** meskipun:

- tidak ada conflict marker di tracked file;
- seluruh static contract suite dan prepublish scan lulus;
- tidak ada perubahan pada konfigurasi CI/CD maupun build.

Investigasi menunjukkan penyebabnya adalah **topologi**, bukan konten: branch fitur memiliki *root commit* sendiri (`082c12b`) yang tidak berhubungan dengan root commit `main` (`0187213`). GitHub menolak membuat merge untuk *unrelated histories*.

Penyebab sistemik: beberapa agen (devops, mobile, qa, security, architect) masing-masing memulai pekerjaan dari snapshot workspace terpisah sehingga menghasilkan akar riwayat berbeda. Rencana perbaikan Round 1 (rebase + `--force-with-lease`) gagal dieksekusi karena sandbox memblokir `git push` (`SANDBOX_DENIED exit=126`) dan hasilnya tidak pernah diverifikasi.

## 2. Decision

### D-01 — Jalur utama: Fresh-Branch Squash Replay (Option B)

1. Tag arsip branch bermasalah: `git tag archive/<branch-lama> <branch-lama>`.
2. Buat branch baru dari `origin/main`.
3. Terapkan seluruh tree fitur sebagai **satu commit** (`git checkout <branch-lama> -- . && git add -A && git commit`).
4. Buka PR baru dari branch tersebut; tutup PR lama dengan tautan.

**Mengapa:** tidak menyentuh `main`, tidak memerlukan operasi `--force` sama sekali (menghindari blokir sandbox), dan menjamin existence merge base secara konstruktif.

### D-02 — Fallback: Rebase replay (Option A)

`git rebase --onto main --root <branch>` lalu `git push --force-with-lease origin <branch>`. Dipakai hanya bila riwayat commit granular harus dipertahankan. `--force` polos dilarang keras; `main` tidak pernah di-force-push.

### D-03 — Parity check wajib (integritas review)

Tree hasil replay/squash harus dibuktikan setara dengan tree yang sudah direview:

```bash
git diff --name-status archive/<branch-lama>..<branch-baru>
```

Untuk kasus ini hasilnya **harus** tepat 3 file dokumen (`PRD_CONFLICT_RESOLUTION_2f6ce721.md`, `docs/retrospective/POSTMORTEM_proj-1add1ead.md`, `docs/review/ARCHITECT_REVIEW_MERGE_SAFETY_2f6ce721.md`). Setiap file kode yang muncul berarti review harus diulang.

### D-04 — Parallel File Ownership Matrix (anti-unrelated-histories & anti-merge-conflict)

Satu PR = satu branch = satu pemilik topologi. Agen lain mengirim perubahan melalui handoff/patch ke branch yang sama, **tidak** dengan membuat root commit baru.

| Domain file | Owner | Catatan |
|---|---|---|
| `.github/**`, `security/prepublish_scan.py`, `tests/workflow_dag_utils.py`, `tests/test_devops_contracts.py` | devops | Kontrak CI/CD & helper parser bersama |
| `app/src/main/**`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `gradle/**` | mobile | Termasuk `-Pagy.versionName` / `-Pagy.versionCode` |
| `docs/qa/**`, `tests/test_qa_contracts.py` | qa-tester | |
| `docs/security/**`, `tests/test_security_*.py` | security-engineer | |
| `docs/architecture/**`, `docs/design/**`, `docs/review/**` | architect | |
| `PRD*.md`, `docs/retrospective/**`, `docs/devops/PUBLISH_HANDOFF.md` | pm | |
| `tests/test_public_visibility_contracts.py` | pm + devops | Perubahan wajib lewat handoff tertulis |

Aturan turunan:
1. Sebelum mulai, setiap agen wajib menjalankan `git rev-parse --abbrev-ref HEAD` dan memastikan berada di branch PR yang sama.
2. Bila menemukan `git merge-base` kosong terhadap `main`, pekerjaan dianggap **BLOCKED_TOPOLOGY** dan dieskalasi ke architect sebelum menulis kode baru.
3. Perubahan lintas domain hanya boleh melalui catatan handoff di `docs/devops/`, bukan edit diam-diam.

## 3. Alternatives Considered

| Opsi | Kelebihan | Kekurangan | Verdict |
|---|---|---|---|
| A. `rebase --onto main --root` + `--force-with-lease` | Riwayat commit granular terjaga | Butuh force-push (diblokir sandbox); risiko kehilangan commit bila abort separuh jalan | Fallback |
| B. Fresh-branch squash replay | Tanpa force-push; deterministik; aman untuk `main` | Riwayat granular hilang | **Dipilih** |
| C. `git merge --allow-unrelated-histories` ke `main` | Sederhana | Menuliskan riwayat aneh ke `main`; sulit di-audit; berisiko bagi semua consumer | Ditolak |
| D. Menutup PR dan mulai ulang tanpa arsip | Bersih | Kehilangan jejak audit & bukti review | Ditolak |

## 4. Trade-offs

- Kehilangan granularitas commit dikompensasi dengan tag arsip (`archive/*`) yang menyimpan riwayat asli serta daftar commit yang didokumentasikan di body PR baru.
- Squash tunggal memperbesar diff PR, tetapi dapat diterima karena basisnya adalah bootstrap aplikasi (greenfield) dan seluruh kontrak sudah terkunci static contract tests.

## 5. Consequences

- Insiden "PR conflict padahal tidak ada konflik konten" tidak boleh terulang: diagnosis wajib memeriksa `git merge-base` sebelum menyentuh konten.
- Setiap PR baru wajib menyertakan baris bukti `git merge-base <base>..<head>` non-kosong.
- Follow-up: promote aturan ini ke `team-brain/playbooks/static-contract-testing.md` sebagai gerbang topologi (usulan untuk Knowledge Curator).
