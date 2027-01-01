# QA REPORT — Verifikasi GitHub Release v1.0.0 (`agy-remote`, proj-0c5e8d5b)

**Role:** qa-tester (instance=qa-tester) | **State:** QA_VERIFICATION | **Retry count:** 0
**Tanggal verifikasi:** sesi QA_VERIFICATION ini (live GitHub REST API + `git ls-remote`)
**Target commit (`origin/main`):** `a9e469683e43f394edc63558834e05ee320689bf`
**Verdict:** `approved=false` — **RELEASE_NOT_PUBLISHED / PREREQUISITE_SIGNING_NOT_PROVISIONED** (BUKAN `CODE_FAILURE`)

---

## 1. Ringkasan Hasil Wajib (LAPORKAN)

| Field | Nilai terverifikasi |
|---|---|
| `TAG` | `v1.0.0` — **BELUM ADA di remote** (`git ls-remote` kosong; REST `git/refs/tags/v1.0.0` = **404 Not Found**) |
| `RELEASE_RUN_ID` | **NONE** — `actions/workflows/release.yml/runs` mengembalikan `RUNS: 200 []` (`RELEASE_RUNS_COUNT: 0`) |
| `RELEASE_STATUS` | **NOT_PUBLISHED** (`BLOCKED_SIGNING_NOT_PROVISIONED`); REST `releases/tags/v1.0.0` = **404 Not Found** |
| `RELEASE_URL` | **NONE (belum terbit)** — URL target `https://github.com/nawa316-bot/agy-remote/releases/tag/v1.0.0` belum tersedia (404) |
| `ASSETS` | **0/3 tersedia**: `agy-remote-v1.0.0.apk` = ABSENT; file `.sha256` = ABSENT; `release-notes.md` = ABSENT |
| `APK_SHA256` | **UNAVAILABLE** — tidak ada APK maupun file `.sha256` untuk dibandingkan; **tidak ada klaim SHA cocok** |

---

## 2. Bukti Verifikasi Live (verbatim, read-only)

Perintah dijalankan via `python3` (membaca `GITHUB_TOKEN` dari `/home/nawa316/ai-dev-team/.env` tanpa pernah mencetak token) dan `git ls-remote`:

```text
LS_REMOTE_MAIN: a9e469683e43f394edc63558834e05ee320689bf	refs/heads/main
LS_REMOTE_TAG: 
TAG_REF: 404 {"message":"Not Found","documentation_url":"https://docs.github.com/rest/git/refs#get-a-reference","status":"404"}
RELEASE: 404 {"message":"Not Found","documentation_url":"https://docs.github.com/rest/releases/releases#get-a-release-by-tag-name","status":"404"}
RELEASE_RUNS_COUNT: 0
TAG: (404, '{"message":"Not Found","documentation_url":"https://docs.github.com/rest/git/refs#get-a-reference","status":"404"}')
REL: (404, '{"message":"Not Found","documentation_url":"https://docs.github.com/rest/releases/releases#get-a-release-by-tag-name","status":"404"}')
RUNS: 200 []
```

Exit code `run_command` = **0**. Suite unittest lokal tidak dijalankan ulang untuk verifikasi objek rilis remote ini (`SUITE_TOTAL/PASS/FAIL/ERROR/SKIP = N/A`, tidak dikarang; 0 traceback ERROR).

---

## 3. Checklist Verifikasi Objektif (Specific Focus)

| # | Item verifikasi | Hasil | Bukti konkret |
|---|---|---|---|
| 1 | Commit target ada di `origin/main` (`a9e469683e43f394edc63558834e05ee320689bf`) | **PASS** | `LS_REMOTE_MAIN: a9e469683e43f394edc63558834e05ee320689bf refs/heads/main` |
| 2 | Tag `v1.0.0` ada di remote | **FAIL / ABSENT** | `LS_REMOTE_TAG` kosong; `TAG_REF` = 404 |
| 3 | Release GitHub `v1.0.0` ada | **FAIL / ABSENT** | `RELEASE` = 404 |
| 4 | Aset wajib `agy-remote-v1.0.0.apk` | **ABSENT** | Release 404 → daftar aset kosong/tidak ada |
| 5 | Aset wajib file `.sha256` | **ABSENT** | Release 404 → tidak ada file checksum |
| 6 | Aset wajib `release-notes.md` | **ABSENT** | Release 404 → tidak ada aset release notes |
| 7 | `APK_SHA256` verbatim == isi file `.sha256` | **NOT VERIFIABLE (UNAVAILABLE)** | Kedua artefak belum ada; dilarang mengarang/mengklaim kecocokan |
| 8 | Metadata APK `applicationId=com.agy.remote`, `versionName=1.0.0`, `versionCode=1` | **STATIC CONTRACT ONLY / BINARY UNVERIFIED** | Kontrak statis `.github/release-versions.json` memuat rencana `v1.0.0` (`applicationId` `com.agy.remote`, `baselineVersionCode` 1). Namun APK rilis belum ada dan job `verify-metadata` belum pernah berjalan (0 run), sehingga metadata biner APK **belum terbukti** |
| 9 | Tuple bukti CI rilis: `(workflow='Android Release', trigger, run id, job verdict)` | **BELUM ADA** | `workflow` = `Android Release` (`.github/workflows/release.yml`, L1 `name: Android Release`); `trigger` = belum terjadi (push tag `v[0-9]+.[0-9]+.[0-9]+` atau `workflow_dispatch` input `tag`); `run id` = NONE; `job verdict` = NONE untuk `contracts`, build/unit/lint, `verify-metadata`, `publish` |

### Penolakan bukti CI yang salah (sesuai brief & ep-1ab98464)
- Run `53184497682` / job `164696585274` adalah workflow **`Android CI Build` (`build.yml`)**, trigger push branch `main` — **DITOLAK** sebagai bukti rilis. Run ini tidak membuktikan `release.yml` pernah berjalan.

---

## 4. Akar Penyebab & Klasifikasi (Mengapa Rilis Belum Terbit)

1. **Signing belum diprovisikan (prasyarat eksternal):** `docs/devops/DEPLOYMENT_LOG_RELEASE_V1_0_0.md` L4 mencatat verbatim: `Status: BLOCKED_SIGNING_NOT_PROVISIONED — release belum terbit (tanpa klaim palsu)`.
2. **Kontrak fail-closed `release.yml`:** sesuai `docs/PRD_RELEASE_PUBLISH_TAG_V1.md` F-03/F-04 dan `.github/workflows/release.yml`, job build mewajibkan:
   - Repository variable `vars.AGY_RELEASE_CERT_SHA256` (64 hex) — tanpa ini step guard gagal (`exit 1`).
   - Secrets `AGY_KEYSTORE_BASE64`, `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD`.
3. **Tag sengaja tidak dibuat oleh QA pada kondisi ini:** mendorong tag `v1.0.0` sekarang hanya akan memicu run `release.yml` yang gagal di guard signing (fail-closed) dan meninggalkan tag rilis gagal yang tidak boleh dipindahkan sembarangan (brief: *jika tag sudah ada, jangan pindahkan tag*). Selain itu QA tidak memiliki kewenangan menyediakan keystore produksi.
4. **Klasifikasi:** `RELEASE_NOT_PUBLISHED` / `PREREQUISITE_SIGNING_NOT_PROVISIONED` — **bukan `CODE_FAILURE`**, tidak ada test kode yang gagal, dan **tidak boleh memicu ronde retry implementasi kode** (SOP-C8 / selfdev-99).

---

## 5. Traceability AC/EC & Cakupan PRD

- PRD fitur rilis ini (`docs/PRD_RELEASE_PUBLISH_TAG_V1.md`) tidak mendefinisikan ID `AC-*`/`EC-*`/`SCOPE_IDS` (hasil `grep_search` untuk pola `AC-|EC-|SCOPE_IDS` = `NO_MATCHES`).
- Seluruh fakta/item verifikasi rilis (F-01..F-04 dan checklist publish pada brief) dipetakan satu per satu ke bukti konkret pada `docs/qa/TRACEABILITY_MATRIX_RELEASE_V1_0_0.md`. Tidak ada item verifikasi rilis yang diberi status PASS tanpa bukti.
- `docs/qa/TRACEABILITY_MATRIX.md` kanonis **tidak ditimpa** agar pemetaan AC/EC fitur sebelumnya (PRD.md dsb.) tidak terhapus.

---

## 6. Rekomendasi Tindak Lanjut (berurutan)

1. **Human / pemilik repo** memprovisikan 4 Actions secrets keystore + 1 Actions variable `AGY_RELEASE_CERT_SHA256` di `nawa316-bot/agy-remote` (lihat `human_action`). Jangan menulis nilai secret/token ke log atau artefak.
2. Setelah signing terkonfirmasi tersedia, buat **annotated tag** `v1.0.0` pada `a9e469683e43f394edc63558834e05ee320689bf` dan push ke `origin` (memicu `release.yml` via push tag), atau `workflow_dispatch` dengan `tag=v1.0.0` untuk tag yang sudah ada di remote.
3. Pantau run **`Android Release` (`release.yml`)** hingga seluruh job (`contracts`, build/unit/lint, `verify-metadata`, `publish`) `success`.
4. QA menjalankan ulang verifikasi objektif: unduh ketiga aset, hitung `sha256sum agy-remote-v1.0.0.apk` dan bandingkan verbatim dengan isi file `.sha256`, verifikasi metadata APK (`applicationId=com.agy.remote`, `versionName=1.0.0`, `versionCode=1`) serta catat tuple lengkap `(workflow='Android Release', trigger, run id, job id + verdict)` dan URL release.
