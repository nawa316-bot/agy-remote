# Post-Mortem & Retrospective Report — AGY Remote (`agy-remote`)

**Proyek:** `agy-remote` (`proj-41e685d5`)  
**Versi Target:** `1.0.0` (`versionCode: 1`, `applicationId: com.agy.remote`)  
**Tanggal:** 2027-01-01  
**Author:** Knowledge Curator (Meta-Learner)  
**Status:** Sandbox Verification COMPLETE (`exit=0`); CI Gradle Build & Physical-Device Gate #2 (`SM-01..SM-15`, `SM-SEC-01..SM-SEC-05`) Pending Manual Handoff

---

## 1. Ringkasan Eksekutif & Metrik Proyek

Aplikasi Android native **AGY Remote** (API 21 Lollipop – API 35 Android 15) berhasil menyelesaikan seluruh fase desain, implementasi, code review arsitektur, audit keamanan, verifikasi QA statis, dan setup CI/CD release pipeline tanpa temuan Critical/High terbuka.

| Metrik | Nilai Aktual | Bukti / Sumber |
| :--- | :--- | :--- |
| **Target Platform** | Android API 21–35 (`minSdk=21`, `compileSdk=35`, `targetSdk=35`) | `app/build.gradle.kts` |
| **Arsitektur & Desain** | 6 ADR (`ADR-001`..`ADR-006`), `ARCHITECTURE.md`, `DESIGN_TOKENS.md`, `UI_SPEC.md` | `docs/architecture/`, `docs/design/` |
| **Code Review Cycles (T-03/T-04)** | 4 putaran (Initial + R1 + R2 + R3 -> Final Sign-off) | `docs/review/ARCHITECT_REVIEW_T03_T04*.md` |
| **Code Review Findings** | 8 wajib (`CR-01`..`CR-08`: 4 P0, 4 P1) + 3 minor (`OBS-01`..`OBS-03`) — **100% CLOSED (static)** | `docs/review/ARCHITECT_REVIEW_T03_T04_FINAL.md` |
| **Security Audit Findings** | **0 Critical, 0 High**, 2 Medium (follow-up v1.1: `M-01`, `M-02`), 4 Low (`L-01`..`L-04`) | `docs/security/SECURITY_AUDIT.md`, `SECURITY_AUDIT_ADDENDUM.md` |
| **Static Contract Suite** | **PASS (`exit=0`, `duration_ms=365`)** — `15/15` DevOps + `25/25` QA + Security contracts | `python3 -m unittest discover -s tests -v` |
| **Release Resolver Smoke Check** | **PASS (`exit=0`, `duration_ms=105`)** — `v1.0.0 -> versionCode 1` | `docs/devops/DEPLOYMENT_LOG.md` |
| **QA Reject Rate (Sandbox)** | **0%** (25/25 QA contract tests lulus; 0 bug Critical/Major statis) | `docs/qa/QA_REPORT.md` |
| **GitFlow Status** | `PR:skipped` (otomatis oleh orchestrator; push/PR & CI menunggu environment eksternal) | `docs/devops/DEPLOYMENT_LOG.md` §2.2 |
| **Runtime / Device Gate #2** | **NOT RUN (Manual Handoff)** — `gradlew` absen di sandbox; 15 QA + 5 Security smoke tests pending | `docs/qa/QA_REPORT.md` §4, `DEPLOYMENT_LOG.md` §2.3 |

---

## 2. Daftar Insiden, Temuan Review & Bukti Perbaikan

### 2.1 Code Review Blockers yang Memicu `Request Changes` Berulang (R0 -> R3)
| ID | Severity | Ringkasan Masalah | Bukti & Perbaikan Final |
| :--- | :--- | :--- | :--- |
| **CR-01** | P0 | `ProductivityController` & `ConnectionWatchdog` sudah dibuat tetapi tidak diinstansiasi/dihubungkan di `MainActivity.kt`. | Diperbaiki di `MainActivity.kt` (instansiasi 1x, `applyInitialWindowPolicySync()` sebelum WebView, watchdog di `onStart`/`onStop`). |
| **CR-02** | P0 | `initialNavigationDispatched` dipulihkan dari saved state; jika restore WebView gagal, halaman kosong tanpa navigasi awal. | Diekstrak ke `StartupNavigationCoordinator` per instance WebView hidup. |
| **CR-03** | P0 | `DownloadCoordinator.sanitizeFilename("...")` menghasilkan `_.`, bertentangan dengan ekspektasi unit test (`download`). | Kandidat titik-only ditangani sebelum normalisasi traversal; diuji di `DownloadCoordinatorFilenameTest.kt`. |
| **CR-04** | P1 | Reset penuh menghapus data lokal & mematikan Privacy Shield sebelum hasil OS diketahui; di R2 lock `inProgress` bocor permanen saat OS deny. | Dipisahkan tegas lewat `SessionResetCoordinator.executeSystemReset()` / `completeSystemReset()` + single-flight lock; diuji di `SessionResetCoordinatorTest.kt` & `ActivityIntegrationAndRecoveryTest.kt`. |
| **CR-05** | P1 | `onReceivedSslError` menimpa dokumen `READY` meski error berasal dari subresource. | Tetap `handler.cancel()` unconditional dengan klasifikasi scope `MAIN_FRAME` vs subresource di `RemoteWebViewClient.kt:401–413`. |
| **CR-06** | P1 | Saved state hanya memeriksa URL aktif, tidak seluruh histori/ukuran bundle. | `WebViewStateGuard` memvalidasi seluruh histori (maks. 25 item) & ukuran (maks. 128 KiB) + `try/catch (RuntimeException)`. |
| **CR-07** | P1 | Validasi URI file picker di main thread (R0), korelasi launcher belum single-flight (R1), lalu urutan `launcher.launch()` sebelum `onLaunchStarted()` menyebabkan race sinkron (R2). | Diekstrak ke `FileChooserFlowOrchestrator` (`FileChooserCoordinator.kt:107–196`) dengan `onLaunchStarted()` sebelum `dispatchPicker()`; diuji langsung di `FileChooserLaunchGateAndCorrelationTest.kt`. |
| **CR-08** | P0 (Compile) | **Muncul di R2:** dua deklarasi identik `override fun resetAllApplicationData(): Boolean` di `MainActivity.kt:696–704` dan `772–781` (`Conflicting overloads`). | Duplikat dihapus; tinggal satu implementasi tunggal di `MainActivity.kt:770–779`. |

### 2.2 Temuan Keamanan Non-Blocker (Backlog v1.1)
- **M-01 (Medium):** `Privacy Shield` (`FLAG_SECURE`) default OFF. Keputusan Architect (`SECURITY_AUDIT_ADDENDUM.md` §4): disetujui sebagai follow-up v1.1 untuk memaksa `FLAG_SECURE` otomatis pada origin `accounts.google.com` sambil tetap menghormati preferensi user di luar auth origin.
- **M-02 (Medium):** `allowContentAccess = true` di `RemoteWebView.kt:60`. Keputusan Architect: bersyarat — baru boleh diubah ke `false` setelah QA membuktikan tidak ada regresi upload SAF/download di Gate #2 (`SM-SEC-03`).

---

## 3. Analisis Akar Masalah (5 Whys Ringkas)

### Insiden A: 4 Putaran Code Review & Compile Blocker `CR-08` (Duplicate Override)
- **Gejala:** Komponen produktivitas tidak terhubung ke `MainActivity` (`CR-01`), lalu saat perbaikan paralel di R2 muncul metode `override fun resetAllApplicationData()` ganda (`CR-08`) yang akan gagal kompilasi Kotlin.
- **Mengapa bisa lolos?**
  1. Sandbox peran `mobile` menolak biner `java` (`SANDBOX_DENIED`) dan tidak memiliki JDK 17 / Android SDK 35, sehingga tidak ada feedback compiler Kotlin lokal.
  2. Dua engineer mobile (Mobile-1 & Mobile-2) menyentuh integrasi `MainActivity.kt` tanpa *single-owner file boundary* dan tanpa pemeriksaan statis duplikasi deklarasi fungsi / simbol tak terpakai.
  3. Di R1–R2, perbaikan `CR-04` dan `CR-07` sempat menambal gejala tanpa mengekstrak state machine / orchestrator pure-Kotlin.
- **Tahap Pencegahan:** Tahap **Coding (Mobile)** & **Static Contract Testing** — terapkan *single-owner* pada file entry-point (`MainActivity.kt`) dan tambahkan pemeriksaan statis Python untuk duplikasi deklarasi `override fun` serta *dead-wiring check* (memastikan setiap controller/watchdog diinstansiasi di Activity).

### Insiden B: Unit Test Tidak Menangkap Bug Urutan Jalur Produksi (`CR-07`, `CR-04`)
- **Gejala:** `FileChooserLaunchGateAndCorrelationTest` pada R2/R3 awal menguji helper `FileChooserLaunchGate` dan `FileChooserRequestTracker` dengan menyusun ulang urutan pemanggilan secara manual di dalam test, sehingga bug urutan terbalik (`launcher.launch()` sebelum `onLaunchStarted()`) di `FileChooserCoordinator.kt` tidak gagal pada test.
- **Mengapa bisa lolos?** Karena kelas Android (`FileChooserCoordinator`) mencampur logika orkestrasi dengan `ActivityResultLauncher` Android, sehingga engineer hanya menulis unit test untuk helper kecilnya alih-alih jalur orkestrasi produksi.
- **Tahap Pencegahan:** Tahap **Design / Coding** — wajib pisahkan logika koordinasi/orkestrasi ke class pure-Kotlin (seperti `FileChooserFlowOrchestrator` dan `SessionResetCoordinator`) yang dipanggil langsung oleh kelas Android, dan pastikan unit test memanggil orchestrator produksi tersebut.

### Insiden C: Keterbatasan Toolchain Sandbox (`gradlew` Absen & Verifikasi Runtime Tertunda)
- **Gejala:** `gradlew`, `gradlew.bat`, dan `gradle-wrapper.jar` tidak ada di workspace; `./gradlew testDebugUnitTest lintDebug assembleDebug` serta pengujian perangkat Lollipop/Android 15 berstatus `NOT RUN`.
- **Mengapa terjadi?** Lingkungan sandbox terisolasi tanpa JDK 17, Android SDK 35, internet, maupun perangkat fisik (pola berulang sejak `ep-7a939c2e`, `ep-fb0deadc`, `ep-e52004da`, `ep-9f722753`).
- **Mitigasi Efektif yang Diterapkan:** DevOps menyiapkan fallback `gradle/actions/setup-gradle@v4` (Gradle 8.9) di `build.yml` dan `release.yml`, 3 suite static contract tests (`exit=0`, 365ms), serta pemisahan status transparan (`EXECUTED` vs `AUTOMATED_BY_GITFLOW` vs `MANUAL_HANDOFF_REQUIRED`) di `DEPLOYMENT_LOG.md`.

---

## 4. Klasifikasi Pelajaran & Usulan Pembaruan `team-brain/`

> **Catatan Batasan:** Semua usulan pembaruan SOP/template di bawah ini berstatus **PROPOSED (Menunggu Approval Architect / User)** — tidak di-merge langsung ke `team-brain/`.

1. **Episodic Only (`episodic_memories`):**
   - Rekap `agy-remote` v1.0.0 (`proj-41e685d5`): arsitektur zero-JS-bridge API 21–35, 0 Critical/High security findings, 40+ static contract tests PASS (`365ms`), 4-cycle review (`CR-01`..`CR-08`), follow-up v1.1 (`M-01`, `M-02`), dan handoff wajib CI Gradle + Physical-Device Gate #2 (`SM-01..SM-15`, `SM-SEC-01..SM-SEC-05`).
2. **Playbook / Role Update Proposal (Pola >= 2x / Critical):**
   - **`team-brain/playbooks/static-contract-testing.md`:** Perluas suite statis Android (saat JDK/Gradle absen di sandbox) dengan **Kotlin Static Sanity Checks**: (a) deteksi duplikasi deklarasi `override fun` / method dalam satu file (mencegah `CR-08`), dan (b) *integration wiring check* yang memastikan setiap `*Controller`/`*Watchdog` benar-benar diinstansiasi oleh `MainActivity` (mencegah `CR-01`).
   - **`team-brain/roles/mobile.md`:** Wajibkan pola **Pure-Kotlin Orchestrator Extraction** (contoh: `FileChooserFlowOrchestrator`, `SessionResetCoordinator`) agar unit test menguji jalur produksi langsung, serta **Single-Owner Entry-Point Rule** untuk `MainActivity.kt` pada pengerjaan paralel Mobile-1/Mobile-2.
3. **Template Update Proposal:**
   - **`team-brain/templates/android-ci-release-template/`:** Promosikan pola `agy-remote` sebagai boilerplate standar Android: `.github/release-versions.json` + `.github/scripts/resolve_release.py` + single-owner `tests/workflow_dag_utils.py` + fallback `gradle/actions/setup-gradle@v4` + format 3-bucket `DEPLOYMENT_LOG.md` (`EXECUTED` / `AUTOMATED_BY_GITFLOW` / `MANUAL_HANDOFF_REQUIRED`).

---

## 5. Apa yang Berjalan Sangat Baik (Keep Doing)

1. **Penerapan Proaktif Pelajaran Historis (`ep-e52004da`, `ep-9f722753`, `ep-fb0deadc`):** Version Parity Gate, larangan UA spoofing (`ADR-003`), shared `tests/workflow_dag_utils.py`, dan Physical-Device Smoke Matrix (`SM-01..SM-15`) diterapkan sejak v1.0.0 — mencegah regresi produksi berulang.
2. **Zero JS-Native Bridge & Hardening Ketat:** 0 match `@JavascriptInterface`/`evaluateJavascript`/CAPTCHA bypass, `onReceivedSslError` cancel-only, dan WCAG 2.1 AA terverifikasi terprogram.
3. **Kejujuran Epistemik Lintas Role:** Architect, QA, Security, dan DevOps konsisten memisahkan verifikasi statis (`EXECUTED`) dari verifikasi runtime/perangkat fisik (`NOT RUN / MANUAL_HANDOFF_REQUIRED`) tanpa klaim palsu.
