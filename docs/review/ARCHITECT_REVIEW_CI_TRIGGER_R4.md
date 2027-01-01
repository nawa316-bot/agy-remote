# Architect Code Review — CI Trigger & Repository Bootstrap (Final)

**Proyek:** `agy-remote` (`proj-80a20403`)  
**Tahap:** `CODE_REVIEW`  
**Reviewer:** System Architect  
**Verdict:** `APPROVED FOR STATIC HANDOFF` (release publik tetap gated oleh CI Gradle + Physical-Device Gate #2)  
**Referensi:** `PRD_CI_PUBLISH.md` (AC-CI-02..AC-CI-05), `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md` §1-§3, `docs/review/ARCHITECT_REVIEW_CI_TRIGGER.md`, `docs/devops/DEPLOYMENT_LOG.md` §2.3.C

---

## 1. Scope yang Direview

| Artefak | Status | Catatan |
|---|---|---|
| `.github/workflows/build.yml` | REVIEWED | Trigger, concurrency, permissions, DAG 4-job |
| `tests/test_devops_contracts.py` | REVIEWED | Kontrak trigger/concurrency/least-privilege (L143-L166) |
| `tests/workflow_dag_utils.py` | REVIEWED | Helper tunggal (single-owner) |
| `docs/devops/DEPLOYMENT_LOG.md` §2.3.C | REVIEWED | Bootstrap publish repo GitHub (manual handoff) |
| `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md` | REVIEWED | §1-§2 (DAG, concurrency, permissions matrix) |

---

## 2. Keputusan D-CI-01 — Kontrak Trigger `build.yml` (FINAL)

**Implementasi yang disetujui (sudah ada di `.github/workflows/build.yml` L1-L16):**

```yaml
on:
  push:
    branches: [main]
  pull_request:
    branches: [main]
    types: [opened, synchronize, reopened]
```

**Resolusi divergensi PRD AC-CI-03/AC-CI-04 (FINAL, tidak dibuka kembali):**

1. **AC-CI-03 (build saat merge PR ke `main`) terpenuhi oleh `push.branches=[main]`.** Merge PR ke `main` selalu menghasilkan event `push` pada `main`, sehingga build berjalan setelah merge.
2. **AC-CI-04 (`pull_request` `types` termasuk `closed` + guard `merged == true`) DISUPERSEDED.** Alasan:
   - `closed` tanpa guard akan memicu build pada PR yang ditutup tanpa merge (waste + false signal).
   - `closed` dengan guard `merged == true` akan membangun commit merge **dua kali** (sekali oleh `pull_request.closed`, sekali oleh `push` main) — melanggar efisiensi concurrency dan biaya runner.
   - `pull_request_target` tetap dilarang (eksekusi kode tidak tepercaya dengan token).
3. **AC-CI-02:** branch `develop`, `feat/**`, `fix/**` tetap dihapus — tidak ada di filter trigger.
4. **Konstanta yang tidak boleh berubah:** `concurrency.group: build-${{ github.workflow }}-${{ github.ref }}`, `cancel-in-progress: true`, `permissions: contents: read` (workflow + 4 job), DAG `contracts -> unit -> lint -> assemble-debug`, tanpa `write-all` / `continue-on-error` / `secrets.` / `pull_request_target`.
5. **Kewajiban QA (T3):** kunci kontrak di `tests/test_devops_contracts.py`:
   - `triggers['push']['branches'] == ['main']`
   - `triggers['pull_request']['branches'] == ['main']`
   - `triggers['pull_request']['types'] == ['opened', 'synchronize', 'reopened']`
   - `'closed' not in types` dan `'pull_request_target' not in triggers`
   - tidak ada `develop`/`feat`/`fix` di filter branch
6. **Kewajiban DevOps (dokumentasi):** perbarui kalimat ADR-006 §1 agar eksplisit: `build.yml` memverifikasi **push ke `main` (termasuk hasil merge PR)** dan **pull request ke `main`**; `pull_request.closed` sengaja tidak dipakai untuk mencegah build ganda.

**Trade-off yang diterima:** event `pull_request.closed` tidak ada, sehingga status check tidak muncul terpisah pada PR yang di-close tanpa merge; hal ini disengaja (tidak ada artefak yang perlu divalidasi pada PR yang tidak di-merge).

---

## 3. Bootstrap Publish ke GitHub — Urutan Wajib dan Batasan

**Keputusan:** bootstrap pembuatan repository GitHub adalah **manual operator handoff**, bukan job di `build.yml`.

Alasan: (a) chicken-and-egg — workflow hanya berjalan setelah repo & push pertama ada; (b) least-privilege — tidak boleh ada token berizin `repo`/`write` tertanam di workflow; (c) sandbox menolak `git push`/`gh` (exit=126), jadi tidak dapat dieksekusi otomatis di sini.

**Urutan idempoten (EC-CI-02):**

1. Operator auth: `gh auth login` atau SSH key/PAT berhak owner repo (kredensial tidak pernah disimpan di repo).
2. `gh repo create <owner>/agy-remote --private --source=. --remote=origin` (atau `git remote set-url origin https://github.com/<owner>/agy-remote.git` bila `origin` sudah ada — jangan hapus riwayat).
3. Pastikan default branch `main`.
4. `git push -u origin main` -> memicu run pertama `Android CI Build` (`contracts -> unit -> lint -> assemble-debug`).
5. Verifikasi di tab **Actions** bahwa `Android CI Build` berjalan pada `push` main.
6. Setelah run pertama terdaftar, aktifkan branch protection `main` dengan required status check `Android CI Build`.
7. Opsional (setelah Gate #2 terpenuhi): `git push origin --tags` untuk memicu `release.yml`.

Branch/commit/push rutin setelah bootstrap tetap `AUTOMATED_BY_GITFLOW` sesuai `DEPLOYMENT_LOG.md` §2.2.

---

## 4. Code Review Checklist

| Bagian | Hasil | Bukti |
|---|---|---|
| Kesesuaian kontrak & scope | PASS | Trigger sesuai D-CI-01; DAG 4-job sesuai ADR-006 §1; job ID & permissions matrix sesuai ADR-006 §2 |
| Keamanan | PASS | `contents: read` di workflow + semua job; tidak ada `write-all`, `pull_request_target`, `secrets.`; bootstrap di luar workflow |
| Kualitas & reliabilitas | PASS | `concurrency` dengan `github.workflow` + `cancel-in-progress: true`; tidak ada `continue-on-error`; fallback `./gradlew` -> `gradle` 8.9 terdokumentasi |
| Pengujian | PASS dengan catatan | Suite kontrak ada; QA wajib menambah assertion exact trigger list (lihat §2.5) |

---

## 5. ADR-to-Code Symbol Parity Check

| Simbol ADR-006 §2 | Implementasi | Status |
|---|---|---|
| `contracts` -> `unit` -> `lint` -> `assemble-debug` | `.github/workflows/build.yml` job IDs & `needs` | MATCH |
| `build-${{ github.workflow }}-${{ github.ref }}` | `build.yml` L14 | MATCH |
| `contents: read` (workflow + 4 job) | `build.yml` L10-L11 + per-job | MATCH |
| `release.yml` trigger tag & `contents: write` hanya `publish` | `release.yml` (tidak diubah review ini) | MATCH |
| Kalimat ADR-006 §1 "push dan pull request" | Perlu penyelarasan ke `push[main]` + `pull_request[main]` | FOLLOW-UP (DevOps) |

---

## 6. Kondisi & Tindak Lanjut

1. **QA (T3):** tambahkan assertion kontrak trigger exact list di `tests/test_devops_contracts.py::test_build_triggers_concurrency_and_least_privilege` dan jalankan `python3 -m unittest discover -s tests -v`.
2. **DevOps:** sinkronkan kalimat ADR-006 §1 (dan bila relevan baris tabel trigger di `DEPLOYMENT_LOG.md`) dengan D-CI-01.
3. **DevOps/Operator:** Bootstrap publish repo GitHub dieksekusi manual sesuai §3 (butuh kredensial human).
4. **Gradle wrapper:** `gradlew`/`gradlew.bat`/`gradle-wrapper.jar` belum ada di workspace; handoff lokal `gradle wrapper --gradle-version 8.9 --distribution-type bin` tetap berlaku, CI memakai fallback `gradle` 8.9.
5. **Gate #2:** approval release publik tetap ditahan sampai CI Gradle hijau + Smoke Matrix `SM-01..SM-15` & `SM-SEC-01..SM-SEC-05` terbukti di perangkat fisik.

**Persetujuan ini bersifat statis.** Tidak ada klaim bahwa CI Gradle atau publish rilis telah dieksekusi.
