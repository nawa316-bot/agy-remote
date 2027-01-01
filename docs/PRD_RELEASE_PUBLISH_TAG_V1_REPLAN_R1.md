# PRD Addendum R1 — REPLANNING (CONDITIONAL_APPROVAL / gate verify-metadata FAIL)

**Proyek:** `agy-remote` (`proj-0c5e8d5b`) | **PM:** instance=pm (mode REPLANNING)
**Memperbarui:** `docs/PRD_RELEASE_PUBLISH_TAG_V1.md` v1.0.0 → **PRD efektif v1.1.0**
**Status:** TERMINAL_CLOSED / MANUAL_HANDOFF_REQUIRED (`needs_human=true`)
**Pemicu:** feedback `[CONDITIONAL_APPROVAL] Release belum terbit. Jangan ulangi klaim sukses dari run build.yml. Perbaiki gate verify-metadata dulu.`

---

## 0. Bukti Baru (delta nyata vs ronde sebelumnya)

| ID | Bukti | Sumber | Status |
|---|---|---|---|
| E-01 | Run **53194642675**, job **164729654982** `Verify APK Metadata & Signature (Fail-Closed)` → completed/**failure** | `check_ci_status` | CONFIRMED |
| E-02 | Step `Verify checksum, output-metadata.json, apkanalyzer, and apksigner` → failure | `check_ci_status` | CONFIRMED |
| E-03 | Annotation verbatim: `Signer certificate SHA-256 tidak cocok dengan EXPECTED_CERT_SHA256.` + `Process completed with exit code 1.` | `check_ci_status` | CONFIRMED |
| E-04 | Nama job `Verify APK Metadata & Signature (Fail-Closed)` hanya ada di `release.yml`; job `build.yml` = Static Contract Suite, JVM Unit Tests, Android Lint (NewApi Guard), Assemble Debug APK | repo | INFERRED (workflow field `check_ci_status` = None → **CI_CONFIRM_PENDING** untuk tuple workflow) |
| E-05 | Run #17 `53184497682` (`build.yml`, main @ a9e4696) **tidak** dipakai sebagai bukti release | brief + ep-1ab98464 | CONFIRMED |

**Konsekuensi:** release v1.0.0 **BELUM terbit**; `RELEASE_URL=-`, `ASSETS=-`, `APK_SHA256=-`.
Gate fail-closed **bekerja benar** (menolak publish saat pin tidak cocok).

## 1. Klasifikasi & Akar Masalah (SOP-B1)

- **Kelas:** `PREREQUISITE_CERT_MISMATCH` / `RELEASE_NOT_PUBLISHED` — **NON-RETRYABLE oleh perubahan kode** (0 retry implementasi).
- Gate membandingkan signer cert SHA-256 APK dengan pinned `vars.AGY_RELEASE_CERT_SHA256`. Perbandingan gagal ⇒ nilai pin dan keystore yang menandatangani artifact tidak sinkron.
- Dua hipotesis terurut (perlu 1 langkah diagnostic untuk memilih):
  - **H1 (paling mungkin):** `vars.AGY_RELEASE_CERT_SHA256` stale/berbeda dari cert keystore aktif (rotasi/keystore tertukar).
  - **H2:** artifact yang diverifikasi bukan APK hasil signing keystore AGY (mis. unsigned/debug key) — berarti defect jalur signing di workflow/build (baru RETRYABLE bila H2 terbukti).

## 2. Decision Log

- **D-R1-01:** Tidak membuka ronde implementasi/review/QA baru; loop ditutup terminal + paket handoff (SOP-C12/C13/C14).
- **D-R1-02:** **DILARANG** melonggarkan/menghapus perbandingan cert-pin atau menurunkan gate ke warning demi meloloskan publish (gate fail-closed adalah kontrol keamanan; ep-43c10823).
- **D-R1-03:** Tag `v1.0.0` tidak boleh dipindahkan ke commit lain; re-trigger hanya via `workflow_dispatch` (input `tag=v1.0.0`) setelah prasyarat cocok.
- **D-R1-04:** Klaim status CI wajib tuple (workflow, trigger, run id, job verdict); selama field workflow belum terverifikasi, tulis **CI_CONFIRM_PENDING** (ep-1ab98464/SOP-C3).
- **D-R1-05:** Follow-up opsional (butuh approval terpisah, BUKAN sekarang): gate mencetak signer SHA aktual (bukan secret) ke log agar mismatch self-diagnosable tanpa membuka ronde baru.

## 3. Acceptance Criteria (EC)

- **EC-R1-01** Sumber mismatch ditetapkan (H1 atau H2) dengan bukti verbatim: signer SHA aktual APK artifact vs `vars.AGY_RELEASE_CERT_SHA256` + `check_release_signing` status.
- **EC-R1-02** Bila H1: `vars.AGY_RELEASE_CERT_SHA256` == cert SHA keystore penandatangan (via re-provision/update var oleh human); bila H2: defect jalur signing diperbaiki lalu ronde retry dibuka resmi.
- **EC-R1-03** Run `release.yml` baru (trigger `workflow_dispatch`/push tag `v1.0.0`) dengan tuple lengkap: workflow `Android Release` (release.yml), trigger, run id, job verdict success untuk **contracts**, **build/unit/lint**, **verify-metadata**, **publish**.
- **EC-R1-04** Aset terverifikasi di GitHub Release: `agy-remote-v1.0.0.apk`, file `.sha256`, `release-notes.md`; versionName/versionCode = v1.0.0 / 1; applicationId `com.agy.remote`; SHA APK dilaporkan verbatim. Bila belum ada run baru, status tetap `CI_CONFIRM_PENDING` (bukan hijau).

## 4. team_plan v1.1.0 (ringkas, hanya setelah prasyarat selesai)

| Role | Count | Fokus | Provider/Model | Effort |
|---|---|---|---|---|
| devops | 1 | Diagnostic 1 langkah: ekstrak signer SHA APK artifact run 53194642675 + konfirmasi keystore terpakai di job build; tidak mengubah kode | 9router / `ds/deepseek-flash` | medium |
| qa-tester | 1 | Verifikasi tuple bukti run baru + guard cert-pin tetap utuh (tidak dilonggarkan) | 9router / `openrouter/moonshotai/kimi-k3.2-flash` | medium |
| architect | 0 | Tidak ada perubahan kontrak/ADR | - | - |
| frontend / ui-ux / backend / mobile / data-engineer | 0 | Di luar scope rilis (murni workflow/repo-settings) | - | - |

## 5. Budget Token & Risiko per Fase

| Fase | Estimasi token | Risiko | Mitigasi |
|---|---|---|---|
| Diagnostic (devops) | ~30-60k | salah hipotesis H1/H2 | wajib bukti verbatim signer SHA + `check_release_signing` |
| Perbaikan prasyarat (human) | di luar token tim | var diubah ke nilai salah | bandingkan dari keystore aktif, jangan dari APK lama |
| Verifikasi rilis (qa/pm) | ~60-120k | klaim hijau tanpa tuple | tolak laporan tanpa tuple (workflow, trigger, run id, job verdict) + aset |
| Total | ~100-180k | loop berulang tanpa delta | SOP-C12/C13/C14: terminal closure, maks 1 retry setelah H2 terbukti |

## 6. Paket Handoff (SOP-C14)

1. **Repo:** `nawa316-bot/agy-remote`; **target commit:** main `a9e469683e43f394edc63558834e05ee320689bf`; **tag kandidat:** `v1.0.0` (jangan dipindahkan).
2. **Status signing:** jalankan `python3 -m orchestrator.tim_dev --signing-status --dir <repo>`; catat `ready`, `cert_expires_at`, `missing`.
3. **Bukti mismatch:** bandingkan signer SHA APK artifact run 53194642675 dengan `vars.AGY_RELEASE_CERT_SHA256`.
4. **Perbaikan (human):** re-provision keystore / perbarui variable sehingga cocok — jangan mencetak atau commit secret/keystore.
5. **Verifikasi akhir:** trigger `workflow_dispatch` (`tag=v1.0.0`) → semua job release.yml success → aset APK + `.sha256` + `release-notes.md` ada → laporkan `RELEASE_RUN_ID`, `RELEASE_URL`, `ASSETS`, `APK_SHA256`.
6. **Larangan:** jangan memakai run `build.yml` (#17 / 53184497682) sebagai bukti release; jangan melonggarkan gate cert-pin.