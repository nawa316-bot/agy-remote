# Architecture Code Review — Final Sign-Off (T-03 & T-04)

**Project:** AGY Remote (`proj-41e685d5`)  
**Scope:** T-03 Android Foundation & Core Engine, T-04 Productivity & JVM Tests  
**Decision:** **APPROVED FOR VERIFICATION HANDOFF (Static Code Review PASS — Release & Merge Gated by T-05/T-06/T-07)**  
**Previous reviews:** `ARCHITECT_REVIEW_T03_T04.md`, `ARCHITECT_REVIEW_T03_T04_R1.md`, `ARCHITECT_REVIEW_T03_T04_R2.md`, `ARCHITECT_REVIEW_T03_T04_R3.md`  
**Method:** Inspeksi kode statis dan ADR-to-Code Symbol Parity Check terhadap snapshot terkini. Tidak ada klaim eksekusi Gradle, JVM unit tests, Android Lint, atau perangkat fisik pada tahap ini.

---

## 1. Executive Summary

Seluruh delapan temuan Code Review (**CR-01..CR-08**) dan tiga observasi non-blocking (**OBS-01..OBS-03**) dari siklus review sebelumnya telah ditangani secara bersih dan konsisten pada source code serta dilengkapi regression tests jalur produksi (JVM). Tidak ditemukan lagi blocker implementasi pada cakupan Mobile (T-03 dan T-04).

**Keputusan:** Menyetujui tahap `CODE_REVIEW` untuk membuka handoff resmi ke **T-05 (Security Audit)**, **T-06 (DevOps: Gradle wrapper, ProGuard, CI/CD, build/test/lint execution)**, dan **T-07 (QA: static contracts, Activity harness, Physical-Device Gate #2)**. Persetujuan ini **bukan** persetujuan rilis publik; seluruh gate ADR-006 tetap wajib dipenuhi sebelum distribusi.

---

## 2. Rekap Penutupan Seluruh Temuan (CR-01..CR-08 & OBS-01..OBS-03)

| ID | Prioritas | Status Final (Static) | Bukti Verifikasi Kode |
|---|---|---|---|
| CR-01 | P0 | **CLOSED — static** | `MainActivity.kt` menginstansiasi `DefaultLocalStateRepository`, `ProductivityController`, `ConnectionWatchdog`, dan memanggil `applyInitialWindowPolicySync()` sinkron sebelum membuat WebView. |
| CR-02 | P0 | **CLOSED — static** | `StartupNavigationCoordinator` memisahkan keputusan navigasi awal per instance WebView tanpa bergantung pada flag Activity usang. |
| CR-03 | P0 | **CLOSED — static** | `DownloadCoordinator.sanitizeFilename` menolak kandidat titik-only sebelum normalisasi traversal; regression test tersedia. |
| CR-04 | P1 | **CLOSED — static** | `MainActivity.resetAllApplicationData()` (tunggal di baris `770–779`) mendelegasikan ke `SessionResetCoordinator.executeSystemReset()`. OS denial melepaskan lock dan mengembalikan `FAILED` tanpa mengubah data lokal/Privacy Shield; OS acceptance menjaga single-flight lock hingga `cancelOnDestroy()`. Copy konfirmasi (`productivity_strings.xml:115`) menjelaskan penghentian proses aplikasi oleh sistem. Feedback kegagalan dimiliki tunggal oleh `ProductivityController` dan `clearCache()` oleh `SettingsBottomSheet` (bebas Snackbar duplikat). Regression tests jalur produksi tersedia di `ActivityIntegrationAndRecoveryTest.kt:158–235` dan `SessionResetCoordinatorTest.kt`. |
| CR-05 | P1 | **CLOSED — static** | `RemoteWebViewClient.onReceivedSslError` membatalkan SSL tanpa pengecualian (`handler.cancel()`) dan mengisolasi subresource/stale agar tidak menimpa dokumen `READY`. |
| CR-06 | P1 | **CLOSED — static** | `WebViewStateGuard` memvalidasi seluruh histori (maks. 25 item) dan ukuran bundle (maks. 128 KiB); `MainActivity.kt:241–251, 845–859` membungkus `restoreState`/`saveState`/`copyBackForwardList` dengan guard `RuntimeException`. |
| CR-07 | P1 | **CLOSED — static** | `FileChooserFlowOrchestrator` (`FileChooserCoordinator.kt:107–196`) digunakan langsung oleh `FileChooserCoordinator`, memanggil `launchGate.onLaunchStarted(generation)` **sebelum** `dispatchPicker(payload)`. `FileChooserLaunchGateAndCorrelationTest.kt` menguji langsung jalur produksi untuk re-entrancy sinkron, delivery hasil sinkron di dalam `dispatchPicker()`, late result, unreadable selection, Activity destroyed, launch exception, dan stray result. |
| CR-08 | P0 | **CLOSED — static** | Konflik overload `override fun resetAllApplicationData()` telah dihapus; tepat satu implementasi di `MainActivity.kt:770`. |
| OBS-01 | Minor | **CLOSED — static** | `MainActivity.goForward()` (`MainActivity.kt:648–652`) kini melindungi `copyBackForwardList()` dengan `try/catch (RuntimeException)` setara `goBack()`. |
| OBS-02 | Minor | **CLOSED — static** | Penangkapan exception dipersempit ke exception operasional (`SecurityException`, `IllegalStateException`, `RuntimeException`, `IOException`) pada `SessionResetCoordinator.executeSystemReset()` dan `FileChooserCoordinator.isUriReadable()`. |
| OBS-03 | Minor | **CLOSED — static** | `MainActivity.resetSession()` (`719–741`) meneruskan `webStorageCleared` ke `SessionResetCoordinator.completeGranularReset()`, sehingga kegagalan `WebStorage.deleteAllData()` memicu `ResetFinalOutcome.FAILED` dan diuji di `ActivityIntegrationAndRecoveryTest.kt:254–264`. |

---

## 3. ADR-to-Code Symbol Parity Check

| Kontrak ADR | Status | Catatan |
|---|---|---|
| `RemoteActions` (`resetAllApplicationData(): Boolean`, `resetSession()`, `clearCache()`, dll.) | **ALIGNED** | Kontrak interface dan implementasi tunggal `MainActivity` sinkron. |
| `SessionResetCoordinator` (`executeSystemReset`, `completeSystemReset`, `completeGranularReset`, `cancelOnDestroy`) | **ALIGNED** | Single-flight & semantik pemisahan full reset vs granular reset sesuai ADR-005 §6. |
| `FileChooserFlowOrchestrator` / `FileChooserCoordinator` | **ALIGNED** | Single-flight launch-first ordering & I/O validation sesuai ADR-004 §5 & EC-05. |
| `AppSettings` keys (`agy_remote_preferences_v1`, `schema_version`, dll.) | **ALIGNED** | Kunci, default, dan batas validasi sesuai ADR-005 §1. |
| `app/build.gradle.kts` (`minSdk=21`, `compileSdk=35`, `targetSdk=35`, `-Pagy.versionName`, `-Pagy.versionCode`) | **ALIGNED** | Validasi SemVer dan integer range fail-closed sesuai ADR-006 §4. |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` | **HANDOFF -> T-06 DevOps** | Belum ada pada workspace (sandbox `mobile` menolak `java`). |
| `app/proguard-rules.pro`, `.github/workflows/{build,release}.yml`, `tests/workflow_dag_utils.py` | **HANDOFF -> T-06 DevOps / T-07 QA** | Wajib mengikuti ADR-006 §2–§5 (single shared DAG helper, least-privilege per-job permissions, version parity gate, R8 keep-rules). |

---

## 4. Mandatory Downstream Verification Gates (Sebelum Merge Final / Rilis Publik)

| Gate | Pemilik | Status Saat Ini | Syarat Lulus |
|---|---|---|---|
| **T-05 Security Audit** | Security Engineer | **PENDING** | Sign-off ADR-004 (`NavigationPolicy`, WebSettings, SSL cancel, SAF upload, DownloadManager credential isolation, `allowBackup=false`, `network_security_config`). |
| **T-06 Gradle Wrapper & CI/CD** | DevOps | **PENDING** | Lengkapi Gradle 8.9 wrapper tervalidasi, `app/proguard-rules.pro`, `build.yml`, `release.yml`, `tests/workflow_dag_utils.py`; jalankan `./gradlew testDebugUnitTest`, `./gradlew lintDebug` (0 error termasuk `NewApi`), `./gradlew assembleDebug` pada JDK 17 + Android SDK 35 dan catat bukti di `docs/devops/DEPLOYMENT_LOG.md`. |
| **T-07 QA Contracts & Activity Tests** | QA Tester | **PENDING** | Jalankan `python3 -m unittest discover -s tests -v` (pakai `tests/workflow_dag_utils.py` bersama) + tambahkan harness integrasi Activity (lifecycle, Quick Pill, sheet, Back, Privacy Shield, reset, picker). |
| **Physical-Device Gate #2 (`SM-01..SM-10`)** | QA Tester / User | **PENDING** | Wajib pada perangkat nyata (prioritas API 21–23 dan API 33–35): cold start, live Antigravity remote control, OAuth vs Custom Tabs terpisah, pengukuran frame/jank, R8 signed release APK parity & upgrade install. Laporkan keterbatasan Lollipop/Chromium secara jujur jika ditemukan. |
