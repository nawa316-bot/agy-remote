# Architect Review — Publish GitHub Release v1.0.0 Berbasis Tag

**Proyek:** `agy-remote` (`proj-0c5e8d5b`) | **Reviewer:** architect (instance=architect)
**Ronde:** R1 (retry=0) | **Mode:** review bukti & kepatuhan gate — TANPA perubahan kode
**Referensi:** `docs/PRD_RELEASE_PUBLISH_TAG_V1.md`, `.github/workflows/release.yml`, `.github/release-versions.json`
**SOP berlaku:** SOP-B3/B4 (Split Verdict, NO_DELTA), SOP-C3/C4 (CI Evidence Tuple), playbook `ci-status-triage.md`

---

## 1. Verdict (Split)

| Jenis | Nilai | Dasar |
|---|---|---|
| **SCOPE_VERDICT** | **APPROVED** | Seluruh gate rilis patuh secara statis (lihat §3); tidak ada defect implementasi yang ditemukan pada ronde ini |
| **PUBLISH_VERDICT** | **MANUAL_HANDOFF_REQUIRED** + **CI_CONFIRM_PENDING** | Tag `v1.0.0` belum ada di remote; belum pernah ada run `release.yml`; sub-agent diblokir `git push` |

Sesuai SOP-B3, `PUBLISH_VERDICT` di atas **tidak menahan** `SCOPE_VERDICT` dan **tidak** menjadi alasan re-review bila tidak ada delta artefak.

## 2. Bukti Faktual (diverifikasi sesi ini)

| ID | Klaim | Bukti (tool + lokasi) | Status |
|---|---|---|---|
| E-01 | `origin/main` = `a9e469683e43f394edc63558834e05ee320689bf` | `git fetch origin --tags` (exit 0) + `git rev-parse origin/main` | CONFIRMED |
| E-02 | **Tidak ada tag rilis di remote** (`v1.0.0` belum ada) | `git ls-remote --tags origin` → stdout kosong (exit 0) | CONFIRMED |
| E-03 | Run terbaru #17 `53184497682` = workflow **Android CI Build** (`build.yml`), event **push branch main** @ `a9e4696`, completed/success (job `164695541685` Static Contract Suite, `164695589494` JVM Unit Tests, dll.) | `check_ci_status(repo=nawa316-bot/agy-remote)` | CONFIRMED — **BUKAN bukti release** |
| E-04 | Belum ada run workflow `Android Release` (`release.yml`) | `check_ci_status` hanya menampilkan run build.yml; konsisten dengan E-02 (trigger tag/dispatch belum pernah terjadi) | CONFIRMED (absence) |
| E-05 | Rencana rilis `v1.0.0` → `versionCode 1`, `applicationId com.agy.remote` | `.github/release-versions.json` (baselineVersionCode 1) | CONFIRMED |

### Tuple bukti CI (SOP-C3)

```
(build.yml / "Android CI Build", push branch main, run 53184497682, jobs success)  -> SAH hanya untuk CI build
(release.yml / "Android Release", push tag v1.0.0 | workflow_dispatch, run NONE, job NONE) -> CI_CONFIRM_PENDING
```

**Klaim "release terbit" DITOLAK** sampai tuple baris kedua terisi lengkap dan aset terverifikasi.

## 3. Kepatuhan Gate Rilis (static review `release.yml`)

| Gate | Lokasi | Hasil |
|---|---|---|
| Trigger hanya tag `v[0-9]+.[0-9]+.[0-9]+` / `workflow_dispatch` input `tag` | L3–L12 | PASS |
| `RELEASE_TAG` diturunkan dari `inputs.tag` atau `github.ref_name` (bukan SHA branch) | L22 | PASS |
| Semua `actions/checkout` terkunci `ref: refs/tags/<tag>` | L39, L77, L119, L158, L289, + checkout job publish | PASS (tag-bound, tidak ada checkout branch pemicu) |
| `RELEASE_SHA` dari objek tag: `git rev-parse --verify "${TAG}^{commit}"` | L57 | PASS |
| Cross-assert SHA tag di job publish (`EXPECTED=$(git rev-parse --verify "${TAG}^{commit}")`) | L427 | PASS |
| Guard keberadaan tag remote fail-closed: `git ls-remote --tags origin "refs/tags/${TAG}"` | L442 | PASS |
| `gh release create --verify-tag` (mencegah tag sintetis di HEAD) | L492 | PASS |
| Gate identitas signer **fail-closed** (`-z` → `::error::` + `exit 1`), bukan fail-open `-n` | L183 (build), L369 (verify-metadata) | PASS |
| Validasi format SHA256 `^[0-9a-fA-F]{64}$` | L187, L373 | PASS |
| Satu blok `outputs:` pada job `contracts` (tidak ada duplicate key) | L28–L35 | PASS |
| Verifikasi hasil publish (`gh release view --json tagName,assets`) | L496 | PASS |
| `permissions` default least-privilege `contents: read` di level workflow | L14–L15 | PASS |

Prasyarat eksternal (bukan defect kode, wajib dipenuhi sebelum push tag): `vars.AGY_RELEASE_CERT_SHA256` (64 hex) dan secrets `AGY_KEYSTORE_BASE64`, `AGY_KEYSTORE_PASSWORD`, `AGY_KEY_ALIAS`, `AGY_KEY_PASSWORD`. Tanpa ini, gate fail-closed **akan** menggagalkan job build/verify-metadata — perilaku yang benar dan diinginkan.

## 4. Temuan

Lihat `docs/review/REVIEW_FINDINGS.md`. Ringkas: 0 Critical, 0 High, 1 Medium (proses publish belum dieksekusi), 1 Low (evidence gap verifikasi ulang elevasi `permissions: contents: write` pada job publish di ronde ini).

## 5. Laporan Field Wajib

| Field | Nilai |
|---|---|
| TAG | `v1.0.0` — **BELUM ADA di remote** (rencana, target `a9e469683e43f394edc63558834e05ee320689bf`) |
| RELEASE_RUN_ID | `NONE` (belum ada run `release.yml`) |
| RELEASE_STATUS | `NOT_STARTED` / `CI_CONFIRM_PENDING` |
| RELEASE_URL | `NONE` (GitHub Releases masih kosong) |
| ASSETS | `NONE` (expected: `agy-remote-v1.0.0.apk`, `agy-remote-v1.0.0.apk.sha256`, `release-notes.md`) |
| APK_SHA256 | `UNAVAILABLE` (artefak belum diproduksi) |

## 6. Handoff (orkestrator / devops)

1. Pastikan `vars.AGY_RELEASE_CERT_SHA256` + 4 secrets keystore tersedia.
2. Buat **annotated tag** `v1.0.0` pada `a9e469683e43f394edc63558834e05ee320689bf`; **jangan** memindahkan tag bila sudah ada.
3. Push tag ke `origin` (atau `workflow_dispatch` `tag=v1.0.0`). Sub-agent diblokir push → `MANUAL_HANDOFF_REQUIRED`.
4. Pantau run **`Android Release` (`release.yml`)** sampai semua job sukses: contracts → build/unit/lint → verify-metadata → publish.
5. Verifikasi aset, `versionName 1.0.0` / `versionCode 1` / `applicationId com.agy.remote`, dan SHA256 APK; catat tuple bukti CI di `docs/devops/DEPLOYMENT_LOG*`.
6. Jangan membuka ronde review baru tanpa delta file (SOP-B4 `NO_DELTA_REUSE`).

**Catatan:** review ini tidak mengubah kode/workflow apa pun; hanya menambah dua dokumen review.
