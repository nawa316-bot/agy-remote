# Release & Rollback Plan — AGY Remote (`agy-remote`)

**Versi:** 2.0.0 (Release-by-Tag lengkap) | **Pemilik:** DevOps | **Gate:** Human Approval Gate #2 wajib sebelum publish produksi.
**Referensi:** `docs/PRD_RELEASE_BY_TAG.md`, `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`, `docs/architecture/ADR-006-ADDENDUM-A-VERSIONCODE-ALLOCATION.md`.

---

## 1. Alur Rilis Berdasarkan Tag

```
push tag vMAJOR.MINOR.PATCH  (atau workflow_dispatch input tag)
  -> contracts   : static contract tests + resolve_release.py (--tag --auto-allocate)
  -> unit        : testDebugUnitTest
  -> lint        : lintDebug (NewApi guard)
  -> assemble-release : APK signed + output-metadata.json + SHA-256 (mapping.txt = artefak internal)
  -> verify-metadata  : sha256sum -c, resolve_release.py --verify-metadata, apkanalyzer, apksigner cert pin
  -> publish     : generate_release_notes.py -> gh release (idempoten) [Gate #2: environment production-release]
```

Aset yang dipublikasikan: `agy-remote-v<VERSION>.apk`, `agy-remote-v<VERSION>.apk.sha256`, `release-notes.md`.
`mapping.txt` **tidak pernah** dipublikasikan (hanya artefak internal `agy-remote-r8-mapping`, retensi 90 hari).

## 2. Kontrak versionCode

| Aturan | Perilaku |
|--------|----------|
| Reservasi | Entri di `.github/release-versions.json` selalu diprioritaskan (`version_code_source=reserved`). |
| Auto-alokasi | `--auto-allocate` memakai `max(lastDistributedVersionCode, semua reservasi) + 1` (`version_code_source=auto-allocated`). |
| Kolisi / batas | Kandidat yang menabrak reservasi atau melebihi `maxVersionCode` => **fail-closed exit 1**. |
| Flag parity (R-A6) | Semua invocasi `resolve_release.py` di workflow memakai flag identik (`--tag ... --auto-allocate`). |

## 3. Checklist CI/CD sebelum Gate #2

- [ ] `python3 -m unittest discover -s tests -v` exit 0 (full suite, bukan subset).
- [ ] Tag sudah direservasi **atau** auto-alokasi tercatat di log job `contracts`.
- [ ] `output-metadata.json` versionName/versionCode == nilai tag & manifest.
- [ ] `sha256sum -c` lolos di job `verify-metadata`.
- [ ] `apkanalyzer` applicationId/versionName/versionCode cocok; `apksigner verify --print-certs` cocok dengan `vars.AGY_RELEASE_CERT_SHA256`.
- [ ] `release-notes.md` ter-render (changelog Conventional Commits tidak kosong).
- [ ] Environment `production-release` di-approve manusia (Gate #2).

## 4. Health Check Pasca-Rilis

1. `gh release view <tag> --json tagName,assets` — 3 aset hadir.
2. Unduh APK + `.sha256`, jalankan `sha256sum -c` lokal.
3. Install di 1 perangkat fisik API 21 dan 1 perangkat API 35; verifikasi splash, WebView load, Quick Control.
4. Cek `versionCode` terpasang via `adb shell dumpsys package com.agy.remote | grep versionCode`.

## 5. Prosedur Rollback

| Skenario | Tindakan |
|----------|----------|
| Publish gagal sebagian (aset kurang) | Perbaiki lalu jalankan ulang workflow via `workflow_dispatch` dengan tag sama — publish idempoten (`gh release view` -> `edit` + `upload --clobber`). |
| APK rusak / regresi kritis | `gh release delete <tag> --yes` lalu hapus tag remote `git tag -d <tag>` + `git push origin :refs/tags/<tag>` (butuh izin manusia), perbaiki di branch, tag ulang versi baru. Jangan pernah menimpa APK dengan versionCode sama. |
| versionCode salah alokasi | Tambah reservasi eksplisit di `release-versions.json` via PR, lalu rilis ulang dengan tag baru (versionCode tidak boleh turun/reuse). |
| Signing secret bocor | Rotasi keystore, cabut environment `release-signing`, delete release terdampak, terbitkan hotfix versionCode baru. |

## 6. Status Publish

`MANUAL_HANDOFF_REQUIRED` — sandbox sub-agent memblokir `git push`/`gh`. Commit lokal + push + PR dieksekusi orkestrator setelah pre-push check dan konfirmasi manusia.
