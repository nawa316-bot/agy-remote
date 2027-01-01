# PRD — Publish GitHub Release v1.0.0 Berdasarkan Tag (agy-remote, proj-0c5e8d5b)

**Versi:** 1.0.0 (PLANNING) | **Pemilik:** PM (instance=pm) | **Status:** APPROVED_LOCAL — siap delegasi ke devops/qa/architect
**Brief:** Terbitkan release GitHub untuk nawa316-bot/agy-remote berdasarkan TAG.
**Referensi bukti:** `.github/workflows/release.yml` (L14, L178-L197, L277-L280, L350-L357, L387), `.github/release-versions.json`, `docs/devops/RELEASE_AND_ROLLBACK.md`, run #17 `53184497682` (build.yml, main @ a9e4696).

---

## 1. Fakta Terverifikasi (sesi PLANNING ini)

| ID | Fakta | Bukti | Implikasi |
|---|---|---|---|
| F-01 | main = `a9e469683e43f394edc63558834e05ee320689bf` (PR #6 merged) | brief + run #17 head | commit target tag |
| F-02 | Run #17 `53184497682` = workflow **Android CI Build** (build.yml), event push main | `check_ci_status` | **BUKAN** bukti release.yml (ep-1ab98464) |
| F-03 | `release.yml` fail-closed: butuh `vars.AGY_RELEASE_CERT_SHA256` (64 hex) | release.yml L178-L190 | tanpa var -> job build gagal |
| F-04 | `release.yml` butuh secrets `AGY_KEYSTORE_BASE64`, `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD` | release.yml L192-L197 | tanpa secrets -> materialize keystore gagal |
| F-05 | grep `AGY_KEYSTORE|AGY_RELEASE_CERT_SHA256` di `docs/` & `.github/` = NO_MATCHES | grep sesi ini | signing belum pernah diprovision |
| F-06 | `.github/release-versions.json` memuat `v1.0.0 -> 1` | file | versionCode 1, versionName 1.0.0 |
| F-07 | Belum ada tag rilis & Releases kosong | brief | tag v1.0.0 harus dibuat |

## 2. Scope

**In scope:** provisioning signing (keystore + secrets/vars) via `gh` CLI; annotated tag `v1.0.0` pada `a9e4696`; push tag / `workflow_dispatch tag=v1.0.0`; pemantauan run **Android Release** (release.yml); verifikasi aset & metadata release; laporan tuple bukti.
**Non-goals (OUT_OF_SCOPE_IDS):** perubahan kode aplikasi/fitur; perubahan workflow selain perbaikan blocker rilis; rilis versi selain v1.0.0; pemindahan tag yang sudah ada; penggunaan build.yml sebagai bukti rilis.

## 3. User Stories & Acceptance Criteria (uji objektif QA)

- **US-1** Sebagai maintainer, saya ingin tag `v1.0.0` menunjuk commit main tervalidasi sehingga rilis reproducible.
  - **AC-01** `git ls-remote --tags origin v1.0.0` mengembalikan tepat 1 tag annotated yang `^{commit}` = `a9e469683e43f394edc63558834e05ee320689bf`.
  - **AC-02** Jika tag sudah ada sebelumnya, tag TIDAK dipindahkan (SHA tetap) dan dipakai apa adanya.
- **US-2** Sebagai maintainer, saya ingin workflow **Android Release** berjalan sukses penuh.
  - **AC-03** Ada run dengan `workflow = Android Release` (`.github/workflows/release.yml`), event `push` tag `v1.0.0` atau `workflow_dispatch` input `tag=v1.0.0`; run id & job id dilaporkan.
  - **AC-04** Semua job `contracts`, build/unit/lint, `verify-metadata`, `publish` berstatus success (tuple: workflow, trigger, run id, job verdict).
  - **AC-05** DILARANG mengklaim hijau memakai run build.yml (F-02).
- **US-3** Sebagai pengguna, saya ingin aset rilis lengkap & benar.
  - **AC-06** Release `v1.0.0` ada di https://github.com/nawa316-bot/agy-remote/releases dengan aset: `agy-remote-v1.0.0.apk`, file `.sha256`, `release-notes.md`.
  - **AC-07** `APK_SHA256` dilaporkan verbatim dan cocok dengan isi file `.sha256`.
  - **AC-08** Metadata APK: `applicationId=com.agy.remote`, `versionName=1.0.0`, `versionCode=1` (sesuai `release-versions.json`).
- **US-4** Sebagai tim, saya ingin kegagalan ditangani berbasis bukti.
  - **AC-09** Jika workflow gagal: baca annotation/log job gagal via `check_ci_status`/`gh run view --log-failed`, perbaiki akar masalah, commit+push ke main bila perlu, ulangi publish; tidak ada klaim rilis sebelum bukti ada.
  - **AC-10** Bila run release.yml belum ada, status ditulis `CI_CONFIRM_PENDING` / `RELEASE_NOT_PUBLISHED` (bukan hijau).

## 4. Rencana Eksekusi (urut, tanpa dependensi sirkular)

1. **devops** — verifikasi `git fetch origin --tags`; pastikan `a9e4696` ada di origin/main; cek keberadaan tag `v1.0.0`.
2. **devops** — provisioning signing: buat/ambil release keystore, hitung cert SHA-256, set `vars.AGY_RELEASE_CERT_SHA256` + 4 secrets via `gh` CLI (token dari `.env`, JANGAN dicetak). Verifikasi dengan `gh secret list` / `gh variable list` (hanya nama, bukan nilai).
3. **devops** — buat annotated tag `v1.0.0` di `a9e4696` (jika belum ada) dan push tag; atau `gh workflow run release.yml -f tag=v1.0.0`.
4. **devops** — pantau run **Android Release** sampai selesai; catat run id, job id, verdict per job di `docs/devops/DEPLOYMENT_LOG_RELEASE_V1_0_0.md`.
5. **qa-tester** — verifikasi aset & metadata (AC-06..AC-08), tulis `docs/qa/QA_REPORT_RELEASE_V1_0_0.md` dengan tuple bukti verbatim.
6. **architect** — review bukti rilis (checklist code-review + gate rilis), tulis `docs/review/ARCHITECT_REVIEW_RELEASE_V1_0_0.md`.

## 5. team_plan (v1.0.0)

| Role | Count | Fokus | Provider/Model | Effort |
|---|---|---|---|---|
| devops | 1 | provisioning signing (secrets/vars), tag+push, dispatch, monitor release.yml, log bukti | 9router / `ds/deepseek-flash` | medium |
| qa-tester | 1 | verifikasi aset (APK, .sha256, release-notes.md), metadata APK, tuple bukti | 9router / `openrouter/moonshotai/kimi-k3.2-flash` | medium |
| architect | 1 | review bukti rilis & kepatuhan gate (tanpa ubah kode) | antigravity / `Claude Sonnet 5.5 (High)` | high |

Fallback: bila kuota Antigravity Claude 5h habis, architect memakai `openrouter/anthropic/claude-sonnet-5.6` [9router].

## 6. Budget Token & Risiko per Fase

| Fase | Estimasi token | Risiko | Mitigasi |
|---|---|---|---|
| Provisioning signing (devops) | ~25k | secrets/vars belum ada -> build gagal (F-03/F-04) | set via `gh` CLI sebelum push tag; verifikasi daftar nama secret |
| Tag & dispatch (devops) | ~15k | tag sudah ada / salah commit | cek `ls-remote`; jangan pindahkan tag; kunci ke `a9e4696` |
| Monitor release.yml (devops) | ~30k | run lama/ workflow salah (build.yml) | verifikasi nama workflow = Android Release; catat run id |
| Verifikasi aset (qa) | ~25k | aset tidak lengkap / SHA mismatch | bandingkan SHA APK vs file .sha256; cek 3 aset wajib |
| Review bukti (architect) | ~30k | klaim tanpa bukti | wajib tuple (workflow, trigger, run id, job verdict) |
| **Total** | **~125k** | risiko utama: signing belum siap | eskalasi hanya bila API secret diblokir sandbox |

## 7. Risiko dari Proyek Sebelumnya (relevan)

- **ep-1ab98464 / ep-2cec87c4:** run build.yml tidak boleh dipakai sebagai bukti release.yml; klaim CI wajib tuple lengkap.
- **ep-2783dd49:** seluruh checkout/derivasi SHA/publish harus terikat objek tag (`refs/tags/<tag>`, `--verify-tag`) — sudah dikunci di release.yml; QA wajib memverifikasi tidak ada regresi.
- **ep-a076ad15:** gate fail-open dilarang; kegagalan harus fail-closed dan dilaporkan verbatim.
- **SOP-C10/C12:** verdict penolak tanpa tuple bukti (nama test/file/exit code/SHA) tidak sah; jangan buka ronde baru tanpa delta artefak.

## 8. Format Laporan Wajib

`TAG`, `RELEASE_RUN_ID`, `RELEASE_STATUS`, `RELEASE_URL`, `ASSETS`, `APK_SHA256` — masing-masing dengan sumber bukti (perintah/endpoint + nilai verbatim). Jika belum terbit: tulis `RELEASE_STATUS=NOT_PUBLISHED` + `CI_CONFIRM_PENDING` beserta blocker konkretnya.
