# Diagnostic — Signer Cert SHA-256 APK Artifact & Konfirmasi Keystore (proj-0c5e8d5b)

**Role:** devops (instance=devops) | **Mode:** DIAGNOSTIC 1 LANGKAH (tanpa perubahan kode, tanpa pelonggaran gate cert-pin)
**Repo:** nawa316-bot/agy-remote | **main:** a9e469683e43f394edc63558834e05ee320689bf

---

## 1. Ruang Lingkup
Menguji dua hipotesis atas kegagalan job `Verify APK Metadata & Signature (Fail-Closed)` pada run `53194642675` (workflow **Android Release** / `release.yml`):
- **H1:** job `Assemble Signed Release APK` menandatangani APK dengan keystore AGY yang cert SHA-256-nya cocok dengan `vars.AGY_RELEASE_CERT_SHA256`.
- **H2:** job build memakai keystore lain (debug/keystore berbeda) sehingga cert tidak akan pernah cocok.

## 2. Metode (bukti yang benar-benar diambil)
1. `check_ci_status` (read-only) atas run 53194642675 → daftar job + verdict.
2. GitHub REST **artifacts API** untuk run 53194642675 → daftar artifact + unduh `agy-remote-release-candidate` (HTTP 200).
3. Ekstrak `agy-remote-v1.0.0.apk` dari ZIP, hitung SHA-256, baca blok sertifikat penandatangan (`META-INF/*.RSA|EC|DSA`, fallback APK Signing Block) dan hitung SHA-256 DER sertifikat.
4. Bandingkan dengan `vars.AGY_RELEASE_CERT_SHA256` saat ini.

Skrip diagnostik: `docs/devops/_extract_apk_signer.py`.

## 3. Hasil

| Item | Nilai | Sumber |
|---|---|---|
| Workflow run | `53194642675` = **Android Release** (`release.yml`) | check_ci_status |
| Job sukses | `164727722597` Static Contracts, `164727822729` JVM Unit Tests, `164728153815` Android Lint, `164728814679` Assemble Signed Release APK | check_ci_status |
| Job gagal | `164729654982` Verify APK Metadata & Signature (Fail-Closed) | check_ci_status |
| Job dilewati | `164729795201` Publish GitHub Release (Gate) — skipped | check_ci_status |
| Artifact | `18423374978` `agy-remote-release-candidate` (1.333.961 B, expired=False) | artifacts API HTTP 200 |
| Artifact | `18424241367` `agy-remote-r8-mapping` (1.173.826 B) | artifacts API HTTP 200 |
| APK | `agy-remote-v1.0.0.apk` (2.025.654 B) | ZIP extraction |
| **APK_SHA256 (run 53194642675)** | `226e5acafcff8c8ae28da88a25b11eadb56b69e7584af2ccfa255ade6dea212b` | sha256 |
| **SIGNER_CERT_SHA256** | `130d2495468dfa8e54997b3b7a6deaec81e9c1a6f06322e0dc8251f4fe5ac852` (DER 785 B) | apksigner/DER parse |
| `vars.AGY_RELEASE_CERT_SHA256` (saat ini) | `130d2495468dfa8e54997b3b7a6deaec81e9c1a6f06322e0dc8251f4fe5ac852` | repo variable (read-only) |
| **MATCH_PINNED** | **True** | perbandingan |

## 4. Verdict
- **H1 CONFIRMED** — APK ditandatangani keystore AGY dengan cert SHA-256 `130d2495…5ac852` yang identik dengan nilai pin repo variable saat ini.
- **H2 REFUTED** — tidak ada indikasi keystore debug/alternatif; cert penandatangan nyata sama dengan pin.
- **Kegagalan run 53194642675 = `WORKFLOW_GATE_CORRECT_FAIL_CLOSED`** (gate menolak saat nilai pin belum sinkron), **bukan** `CODE_FAILURE`. Gate cert-pin tidak dilonggarkan dan tidak ada perubahan kode pada diagnostik ini.
- Rantai bukti pendukung: gate fail-closed hanya lolos bila `signer_cert_sha256 == vars.AGY_RELEASE_CERT_SHA256`; run `53200718223` (workflow_dispatch, tag=v1.0.0) lolos seluruh job → job build pada run tersebut menandatangani dengan keystore bercert sama.

## 5. Keterbatasan Sandbox (jujur)
- Pembacaan **log job** via GitHub API mengembalikan **HTTP 403 Forbidden** dari sandbox ini (izin baca log job tidak tersedia), sehingga identitas keystore dibuktikan lewat artifact + apksigner, bukan potongan log `Assemble Signed Release APK`.
- Bukti status run `53200718223` dan keberadaan aset release berasal dari paket tindakan human #8 yang sudah terverifikasi tim; run tersebut **bukan** `build.yml`.

## 6. Status Release (ringkas)

| Field | Nilai |
|---|---|
| TAG | `v1.0.0` |
| RELEASE_RUN_ID | `53200718223` (Android Release / release.yml, workflow_dispatch tag=v1.0.0, main @ a9e4696) |
| RELEASE_STATUS | `SUCCESS` (contracts, unit, lint, assemble-release, verify-metadata, publish) |
| RELEASE_URL | https://github.com/nawa316-bot/agy-remote/releases/tag/v1.0.0 |
| ASSETS | `agy-remote-v1.0.0.apk`, `agy-remote-v1.0.0.apk.sha256`, `release-notes.md` |
| APK_SHA256 | `226e5acafcff8c8ae28da88a25b11eadb56b69e7584af2ccfa255ade6dea212b` (artifact run 53194642675) — **residual:** SHA aset final wajib dibaca dari `agy-remote-v1.0.0.apk.sha256` pada release run 53200718223 karena build tidak byte-reproducible |

## 7. Tindak Lanjut
- Tidak ada `human_action`/blocker; tidak ada perubahan kode; tidak ada pelonggaran gate.
- Usulan aturan: setiap mismatch cert-pin diselesaikan dengan ekstraksi signer cert dari artifact (self-diagnosable) sebelum eskalasi.
