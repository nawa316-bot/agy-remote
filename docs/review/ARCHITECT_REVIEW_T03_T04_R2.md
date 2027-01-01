# Architecture Code Review — Retry #2 (Deep Diagnosis)

**Project:** AGY Remote (`proj-41e685d5`)  
**Scope:** T-03 Android Foundation & Core Engine, T-04 Productivity & JVM Tests  
**Decision:** **REQUEST CHANGES**  
**Previous reviews:** `docs/review/ARCHITECT_REVIEW_T03_T04.md`, `docs/review/ARCHITECT_REVIEW_T03_T04_R1.md`  
**Method:** Inspeksi kode statis dan deep diagnosis terhadap snapshot Retry #2. Tidak ada klaim eksekusi Gradle, JVM unit test, Android Lint, atau perangkat fisik.

---

## 1. Status Temuan (R1 -> R2)

| ID | Prioritas | Status R2 | Bukti Aktual |
|---|---|---|---|
| CR-01 | P0 | ADDRESSED — static | `MainActivity.kt` mengintegrasikan repository, `ProductivityController`, `ConnectionWatchdog`, dan startup window policy sinkron sebelum WebView. |
| CR-02 | P0 | ADDRESSED — static | `StartupNavigationCoordinator` memisahkan keputusan navigasi awal per instance WebView. |
| CR-03 | P0 | ADDRESSED — static | `DownloadCoordinator.sanitizeFilename` menangani kandidat titik-only sebelum normalisasi traversal. |
| CR-05 | P1 | ADDRESSED — static | `RemoteWebViewClient.onReceivedSslError` membatalkan SSL tanpa pengecualian dan membedakan `MAIN_FRAME` vs subresource/stale. |
| CR-06 | P1 | ADDRESSED — static | `WebViewStateGuard` memvalidasi seluruh histori (maks. 25 item) dan batas ukuran bundle (128 KiB). |
| **CR-08** | **P0 (NEW — COMPILE BLOCKER)** | **OPEN — blocking** | `MainActivity.kt` memiliki **dua** deklarasi identik `override fun resetAllApplicationData(): Boolean` di baris `696–704` dan `772–781` -> gagal kompilasi Kotlin (`Conflicting overloads`). |
| **CR-04** | **P1** | **PARTIAL — blocking** | `ProductivityController.onResetAllDataRequested()` dan `RemoteActions.resetAllApplicationData()` sudah diperbaiki, tetapi `SessionResetCoordinator.onSystemClearResult()` mengunci `inProgress = true` secara permanen saat OS menolak reset penuh, dan melepas kunci terlalu cepat saat OS menerima. |
| **CR-07** | **P1** | **PARTIAL — blocking** | `FileChooserLaunchGate` telah ditambahkan untuk single-flight, tetapi `FileChooserCoordinator.kt:207–208` memanggil `launchGate.onLaunchStarted(generation)` **setelah** `launcher.launch(intent)` sehingga dispatch sinkron membuang hasil dan mengunci picker secara permanen. |

---

## 2. Deep Diagnosis — Blocker Wajib Diperbaiki

### 2.1 CR-08 (P0 — Compile Error): Duplicate `resetAllApplicationData()` di `MainActivity.kt`

**Bukti:**
- `app/src/main/java/com/agy/remote/MainActivity.kt:696–704` mendeklarasikan `override fun resetAllApplicationData(): Boolean` (tanpa `sessionResetCoordinator`, menampilkan snackbar error lokal).
- `app/src/main/java/com/agy/remote/MainActivity.kt:772–781` mendeklarasikan lagi `override fun resetAllApplicationData(): Boolean` (menggunakan `sessionResetCoordinator`, tanpa snackbar lokal).

**Akar masalah:** Kemungkinan hasil merge/edit paralel tanpa umpan balik compiler karena sandbox `mobile` menolak biner `java` (`SANDBOX_DENIED: Binary 'java' is not allowed for role 'mobile'`).

**Perbaikan wajib:**
- Hapus deklarasi duplikat di `MainActivity.kt:696–704`.
- Pertahankan satu implementasi eksplisit tunggal yang terhubung benar dengan `SessionResetCoordinator` (lihat CR-04 di bawah).

---

### 2.2 CR-04 (P1 — Blocking): Single-Flight Lock Bocor Permanen pada OS Denial & Celah Kontrak Reset Penuh

**Bukti:**
1. `MainActivity.kt:772–781` memanggil:
   ```kotlin
   val generation = sessionResetCoordinator.beginReset() ?: return false
   val accepted = trySystemClearApplicationUserData()
   val outcome = sessionResetCoordinator.onSystemClearResult(generation, clearedBySystem = accepted)
   return accepted && outcome == ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED
   ```
2. `app/src/main/java/com/agy/remote/core/WebViewStateGuard.kt:125–136`:
   ```kotlin
   fun onSystemClearResult(generation: Long, clearedBySystem: Boolean): ResetFinalOutcome? {
       if (!inProgress || generation != resetGeneration) {
           return ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS
       }
       return if (clearedBySystem) {
           inProgress = false
           ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED
       } else {
           // Proceed to granular async reset fallback; stay inProgress.
           null
       }
   }
   ```
3. Saat `trySystemClearApplicationUserData()` mengembalikan `false` (atau melempar exception), `onSystemClearResult(generation, false)` mengembalikan `null` dan **membiarkan `inProgress = true` selamanya**. Karena `resetAllApplicationData()` langsung return `false` tanpa memanggil `completeGranularReset()`, seluruh percobaan reset penuh maupun `resetSession()` berikutnya akan ditolak diam-diam hingga Activity dihancurkan (`onDestroy()`).
4. Sebaliknya, saat `clearedBySystem == true`, `inProgress` langsung diubah ke `false` sebelum OS menghentikan proses — membuka celah double-tap memicu pemanggilan `clearApplicationUserData()` kedua.
5. `app/src/main/res/values/productivity_strings.xml:115` (`productivity_settings_reset_confirm_message`) belum menjelaskan bahwa proses aplikasi akan dihentikan/ditutup oleh sistem saat reset penuh dijalankan (ADR-005 §6, R1 CR-04 #1).
6. `app/src/test/java/com/agy/remote/core/ActivityIntegrationAndRecoveryTest.kt:145–197` masih menguji perilaku lama `onSystemClearResult(gen, false) == null` dan belum memiliki negative test untuk:
   - OS menolak reset penuh -> kunci dilepas (`!isResetInProgress`), retry berikutnya tetap berjalan, data lokal & Privacy Shield tetap utuh.
   - OS menerima reset penuh -> single-flight tetap terkunci agar klik ganda tidak memicu panggilan ulang.
   - Exception dari `ActivityManager` -> tidak crash, tidak melapor sukses, kunci dilepas.
   - `Clear Cache` tidak menghapus cookie/sesi/data lokal.

**Perbaikan wajib:**
1. Pisahkan secara tegas metode full system reset di `SessionResetCoordinator`, misalnya `completeSystemReset(generation: Long, clearedBySystem: Boolean): ResetFinalOutcome`:
   - Bila `clearedBySystem == true`: pertahankan lock tetap aktif (terminal hingga `onDestroy()`/`cancelOnDestroy()`) dan kembalikan `ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED`.
   - Bila `clearedBySystem == false`: set `inProgress = false` dan kembalikan `ResetFinalOutcome.FAILED` agar pengguna dapat mencoba lagi.
2. Pastikan `MainActivity.resetAllApplicationData()` menggunakan metode tersebut (satu implementasi saja, tanpa duplikat) dan tidak menyentuh `localStateRepository`, `WindowPolicy`, cookie, maupun WebView.
3. Perbarui `productivity_settings_reset_confirm_message` untuk mencantumkan bahwa aplikasi akan ditutup oleh sistem setelah penghapusan dimulai.
4. Perbarui `ActivityIntegrationAndRecoveryTest.kt` untuk menguji seluruh skenario positif dan negatif di atas.

---

### 2.3 CR-07 (P1 — Blocking): Race Ordering `launch()` Sebelum `onLaunchStarted()` di `FileChooserCoordinator`

**Bukti:**
- `app/src/main/java/com/agy/remote/files/FileChooserCoordinator.kt:206–218`:
  ```kotlin
  return try {
      launcher.launch(intent)
      launchGate.onLaunchStarted(generation)
      true
  } catch (...) {
      launchGate.onLaunchFailed()
      ...
  }
  ```
- Jika `ActivityResultRegistry` mendispatch hasil secara sinkron di dalam `launcher.launch(intent)` (terjadi pada test harness/Robolectric maupun edge case immediate-result pada OEM tertentu):
  1. `handlePickerResult()` terpanggil sebelum `launchGate.onLaunchStarted(generation)`.
  2. `launchGate.onResultReceived()` melihat `launchInFlight == false`, mengembalikan `null`, dan **membuang hasil yang sah secara diam-diam**.
  3. Baris berikutnya memanggil `launchGate.onLaunchStarted(generation)` sehingga `launchInFlight` terkunci `true` selamanya tanpa hasil yang akan datang, dan WebView `ValueCallback` tidak pernah diselesaikan (membekukan `<input type="file">`).
- `FileChooserLaunchGateAndCorrelationTest.kt` hanya menguji helper `FileChooserLaunchGate` dan `FileChooserRequestTracker` secara terpisah sehingga bug wiring di `FileChooserCoordinator` tidak tertangkap.

**Perbaikan wajib:**
1. Pindahkan `launchGate.onLaunchStarted(generation)` **SEBELUM** `launcher.launch(intent)`:
   ```kotlin
   launchGate.onLaunchStarted(generation)
   return try {
       launcher.launch(intent)
       true
   } catch (_: ActivityNotFoundException) {
       launchGate.onLaunchFailed()
       requestTracker.resolve(generation, null)
       onUserMessage(activity.getString(com.agy.remote.R.string.upload_picker_unavailable))
       true
   } catch (_: Throwable) {
       launchGate.onLaunchFailed()
       requestTracker.resolve(generation, null)
       onUserMessage(activity.getString(com.agy.remote.R.string.upload_picker_unavailable))
       true
   }
   ```
2. Tambahkan pengujian yang mensimulasikan alur `onShowFileChooser` + callback dispatch sinkron/asinkron, penolakan permintaan kedua tanpa mengganggu permintaan pertama, URI tidak terbaca, serta kondisi Activity dihancurkan saat validasi I/O berjalan.

---

## 3. Catatan Reliabilitas & UX Minor (Non-Blocking, Disarankan Sekalian Diperbaiki)

1. **`MainActivity.kt:234–247` & `845–867`**: Bungkus `webView.restoreState(savedWebBundle)`, `webView.saveState(webBundle)`, dan `webView.copyBackForwardList()` dalam `try/catch (RuntimeException)` agar provider WebView bermasalah jatuh aman ke navigasi fallback (carry-over dari R1 §2).
2. **`SettingsBottomSheet.kt:190` vs `MainActivity.kt:692`**: Keduanya memunculkan Snackbar untuk `clearCache()` (`productivity_settings_clear_cache_done` dan `cache_cleared_message`), sehingga dapat menghasilkan dua notifikasi bertumpuk. Pilih satu pemilik pesan feedback.

---

## 4. ADR-to-Code Symbol Parity Check

| Kontrak ADR | Status R2 |
|---|---|
| `RemoteActions.resetAllApplicationData(): Boolean` | **BROKEN** — kontrak interface benar, tetapi `MainActivity.kt` memiliki 2 overload identik (compile error) dan `SessionResetCoordinator` macet saat OS deny. |
| `ProductivityController.onResetAllDataRequested()` | **ALIGNED** — tidak lagi menghapus repository/Privacy Shield sebelum hasil OS. |
| `FileChooserLaunchGate` / `FileChooserCoordinator` | **DRIFT** — urutan `onLaunchStarted()` sesudah `launcher.launch()` melanggar invariansi korelasi CR-07. |
| `ConnectionWatchdog` / `WindowPolicy` / `NavigationPolicy` | **ALIGNED — static** (menunggu verifikasi lint/runtime). |
| `AppSettings` keys & `agy.versionName` / `agy.versionCode` | **ALIGNED — static**. |
| `gradlew` / `gradlew.bat` / `gradle-wrapper.jar` | **MISSING** — hanya `gradle/wrapper/gradle-wrapper.properties` yang ada di workspace. |
| `app/proguard-rules.pro` & `.github/workflows/*.yml` & `tests/workflow_dag_utils.py` | **PENDING (T-06/T-07 DevOps/QA)**. |

---

## 5. Diagnosis Lingkungan Build & Testing Gates

| Gate | Status | Catatan |
|---|---|---|
| Static Code Inspection | **FAIL** | 1 P0 compile error (CR-08) + 2 P1 blocking bugs (CR-04, CR-07). |
| Gradle Wrapper (`gradlew`, `gradle-wrapper.jar`) | **BLOCKED (MISSING)** | Belum tersedia di repository. |
| `./gradlew testDebugUnitTest` | **NOT RUN (BLOCKED)** | Sandbox `mobile` menolak biner `java` (`SANDBOX_DENIED`), dan `MainActivity.kt` saat ini tidak akan terkompilasi. |
| `./gradlew lintDebug` | **NOT RUN (BLOCKED)** | Nol error `NewApi` (API 21–35) belum terverifikasi. |
| `./gradlew assembleDebug` | **NOT RUN (BLOCKED)** | Debug APK belum terbukti terbangun. |
| Activity Integration Runtime Test | **NOT VERIFIED** | `ActivityIntegrationAndRecoveryTest.kt` hanya menguji state machine JVM murni. |
| Physical-Device Gate #2 (`SM-01..SM-10`) | **NOT RUN** | Wajib dilakukan pada perangkat nyata (API 21–23 & API 33–35) sebelum rilis publik. |

**Eskalasi Lingkungan (Level 1 Diagnosis):**
Sandbox peran `mobile` tidak mengizinkan eksekusi `java` (`SANDBOX_DENIED`), sehingga validasi kompilasi, unit test, dan lint tidak dapat dilakukan dari sandbox `mobile`. Setelah Mobile menyelesaikan 3 perbaikan kode di atas (CR-08, CR-04, CR-07), **DevOps/CI (T-06)** wajib melengkapi Gradle 8.9 wrapper tervalidasi dan menjalankan `./gradlew testDebugUnitTest`, `./gradlew lintDebug`, `./gradlew assembleDebug` di runner berizin (JDK 17 + Android SDK 35) sebelum persetujuan merge/release diberikan.

---

## 6. Keputusan Akhir

**REQUEST CHANGES — Persetujuan merge tetap ditahan.**

Syarat minimum persetujuan kode (sebelum handoff penuh ke DevOps/QA):
- [ ] **CR-08**: Hapus duplikat `override fun resetAllApplicationData(): Boolean` di `MainActivity.kt`.
- [ ] **CR-04**: Perbaiki state machine `SessionResetCoordinator` (lepas lock & return `FAILED` saat OS deny; pertahankan lock saat OS accept), perbarui copy konfirmasi penutupan aplikasi, dan tambahkan regression tests lengkap.
- [ ] **CR-07**: Pindahkan `launchGate.onLaunchStarted(generation)` sebelum `launcher.launch(intent)` di `FileChooserCoordinator.kt` dan tambahkan test korelasi synchronous/asynchronous & error handling.
- [ ] **Build & Verification Gate**: Lengkapi Gradle wrapper dan lampirkan bukti eksekusi aktual `testDebugUnitTest`, `lintDebug` (0 `NewApi` error), dan `assembleDebug` dari commit yang sama (atau catat secara eksplisit sebagai `BLOCKED` pada lingkungan tanpa JDK/SDK hingga CI memverifikasinya).
