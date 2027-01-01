# Architecture Code Review — Retry #3

**Project:** AGY Remote (`proj-41e685d5`)  
**Scope:** T-03 Android Foundation & Core Engine, T-04 Productivity & JVM Tests  
**Decision:** HOLD MERGE — PROCEED TO DEVOPS/QA VERIFICATION  
**Previous review:** `docs/review/ARCHITECT_REVIEW_T03_T04_R2.md`  
**Method:** Inspeksi statis snapshot revisi. Tidak ada klaim eksekusi Gradle, pengujian JVM, Android Lint, atau perangkat fisik.

---

## 1. Executive Summary

Retry #3 memperbaiki dua masalah implementasi yang dapat dikonfirmasi langsung dari snapshot: deklarasi duplikat metode reset penuh dan urutan registrasi peluncuran file picker. Integrasi reset penuh juga telah menggunakan metode coordinator baru dan mendapatkan regression tests tambahan.

Hambatan utama berikutnya adalah verifikasi kompilasi dan perilaku aktual. Tidak disarankan mengulang seluruh implementasi Mobile tanpa hasil compiler atau pengujian yang konkret.

**Persetujuan merge tetap ditahan. T-06 DevOps dan T-07 QA dapat dilanjutkan secara paralel.**

## 2. Status Temuan R2 → R3

| ID | Prioritas | Status R3 | Bukti |
|---|---|---|---|
| CR-01 | P0 | ADDRESSED — carry-over | Integrasi komponen utama telah ditinjau pada R2. |
| CR-02 | P0 | ADDRESSED — carry-over | Regression test startup dan recovery tersedia. |
| CR-03 | P0 | ADDRESSED — carry-over | Sanitasi nama unduhan telah ditinjau pada R2. |
| CR-04 | P1 | IMPLEMENTATION UPDATED — verification pending | `MainActivity.kt:770–794` menggunakan `beginReset()` dan `completeSystemReset()`. Regression tests deny/retry dan accept/double-click tersedia. |
| CR-05 | P1 | ADDRESSED — carry-over | Penanganan SSL telah ditinjau pada R2. |
| CR-06 | P1 | ADDRESSED — static | Penyimpanan history dan bundle dilindungi pemeriksaan keamanan dan exception handling. |
| CR-07 | P1 | ORDERING FIXED — integration coverage pending | `FileChooserCoordinator.kt:203–204` memanggil `onLaunchStarted()` sebelum `launcher.launch()`. |
| CR-08 | P0 | CLOSED — static | Pencarian simbol menemukan satu implementasi `override fun resetAllApplicationData()` pada `MainActivity.kt:770`. |

Status statis bukan bukti keberhasilan kompilasi atau runtime.

---

## 3. Deep Diagnosis

### 3.1 CR-08 — Duplicate Kotlin Override

**Status: CLOSED secara statis.**

Hasil pencarian simbol:

- `MainActivity.kt:770`: implementasi tunggal.
- `contract/RemoteActions.kt:25`: deklarasi interface.
- `ui/ProductivityController.kt:349`: pemanggilan metode.

Konflik deklarasi yang ditemukan pada R2 tidak lagi terlihat. Kompilasi keseluruhan proyek masih harus dibuktikan oleh Gradle.

### 3.2 CR-04 — Full Application Reset

**Status: IMPLEMENTATION UPDATED; verification pending.**

Perbaikan yang terlihat:

1. `resetAllApplicationData()` mengambil generation melalui `beginReset()`.
2. Permintaan penghapusan diteruskan kepada `ActivityManager.clearApplicationUserData()`.
3. Hasil OS diteruskan ke `completeSystemReset()`.
4. Kegagalan permintaan sistem dikembalikan sebagai `false`.
5. Tidak terlihat penghapusan repository, pelepasan Privacy Shield, pembersihan cookie atau penghancuran WebView sebelum persetujuan OS dalam metode reset penuh.
6. `clearCache()` hanya meneruskan `WebView.clearCache(true)`, dengan kepemilikan pesan UI dialihkan ke SettingsBottomSheet.

Regression tests yang tersedia di `ActivityIntegrationAndRecoveryTest.kt`:

- `completeSystemResetDeniedUnlocksRetryAndReturnsFailed()`.
- `completeSystemResetAcceptedKeepsLockUntilDestroy()`.
- `granularResetSeparatesFailureAndActivityGoneFromFullWipe()`.

**Verifikasi tersisa:**

- Konfirmasi implementasi aktual `SessionResetCoordinator.completeSystemReset()` memenuhi seluruh assertion tersebut, termasuk penolakan pemanggilan ulang dengan generation yang sama setelah OS menerima reset.
- Konfirmasi pesan dialog menjelaskan bahwa aplikasi akan ditutup oleh sistem saat reset penuh diterima.
- Uji exception dari ActivityManager melalui adapter/fake atau integration harness yang memakai jalur produksi.
- Uji bahwa OS denial mempertahankan bookmark, snippet, setting dan Privacy Shield.
- Uji bahwa Clear Cache mempertahankan sesi pengguna.

Catatan UX: `MainActivity.kt:779–781` menampilkan pesan kegagalan reset. Pastikan controller pemanggil tidak sekaligus menampilkan notifikasi kegagalan kedua.

### 3.3 CR-07 — File Chooser Single-Flight

**Status: ORDERING FIXED; integration coverage pending.**

Pada `FileChooserCoordinator.kt:199–215`:

```kotlin
launchGate.onLaunchStarted(generation)
launcher.launch(intent)
```

Urutan tersebut memperbaiki race yang ditemukan pada R2. Jalur exception juga melepaskan gate dan mencoba menyelesaikan callback dengan null.

Regression suite `FileChooserLaunchGateAndCorrelationTest.kt` mencakup:

- Penolakan picker kedua.
- Simulasi permintaan reentrant ketika dispatch.
- Korelasi hasil asynchronous.
- Late result terhadap permintaan yang dibatalkan.
- Validasi I/O lama terhadap permintaan baru.
- Pilihan tidak terbaca.
- Activity dihancurkan.
- Kegagalan launch.
- Hasil tanpa launch yang diketahui.

**Keterbatasan pengujian:**

Test `gateIsBusyDuringSynchronousDispatchSoSecondRequestIsRejected()` pada baris 36–64 menyusun sendiri urutan `gate.onLaunchStarted()` kemudian `dispatch()`. Hasil picker baru dikonsumsi setelah dispatch kembali. Test ini tidak memanggil coordinator produksi dan tidak membuktikan delivery hasil di dalam `launcher.launch()`.

Test URI tidak terbaca dan Activity destroyed menggunakan nilai simulasi langsung, bukan `ContentResolver` atau lifecycle Android aktual.

**Rekomendasi penutupan:**

Gunakan orchestration helper produksi yang menerima fungsi launcher terinjeksi atau Android integration harness dengan ActivityResultRegistry palsu. Verifikasi callback dipanggil tepat satu kali, termasuk saat hasil dikirim sebelum fungsi launch kembali. Pastikan perubahan urutan produksi kembali ke kondisi R2 menyebabkan regression test gagal.

---

## 4. Temuan Minor Non-Blocking

| ID | Lokasi | Observasi | Rekomendasi |
|---|---|---|---|
| OBS-01 | `MainActivity.kt:646` | `goForward()` masih memanggil `copyBackForwardList()` tanpa perlindungan seperti `goBack()`. | Samakan penanganan RuntimeException dan kembalikan false apabila provider gagal. |
| OBS-02 | `MainActivity.kt:787–793` | `trySystemClearApplicationUserData()` menangkap `Throwable` secara luas. | Batasi pada exception operasional yang relevan dan gunakan diagnostik aman tanpa data sensitif. |
| OBS-03 | `MainActivity.kt:718–722` | Kegagalan penghapusan WebStorage tidak tercermin pada hasil granular reset. | Bedakan kegagalan parsial dari keberhasilan penuh bila penghapusan WebStorage merupakan bagian wajib dari reset sesi. |

---

## 5. ADR-to-Code Symbol Parity

| Kontrak | Status | Catatan |
|---|---|---|
| `RemoteActions.resetAllApplicationData(): Boolean` | ALIGNED — static | Implementasi tunggal tersedia. |
| `SessionResetCoordinator.completeSystemReset()` | CALL SITE PRESENT | Pengujian dan implementasi coordinator perlu dikonfirmasi bersama. |
| `FileChooserLaunchGate.onLaunchStarted()` | ALIGNED — static | Dipanggil sebelum launcher. |
| `FileChooserRequestTracker` | ALIGNED — static | Memiliki generation tracking dan penyelesaian callback sekali. |
| `minSdk = 21` | ALIGNED — configuration | Belum membuktikan kompatibilitas runtime Lollipop. |
| `compileSdk = 35`, `targetSdk = 35` | ALIGNED — configuration | Memerlukan Android SDK 35 pada runner. |
| `agy.versionName`, `agy.versionCode` | ALIGNED — static | Override tervalidasi; metadata APK belum diperiksa. |
| Gradle wrapper | BLOCKED | Hanya `gradle/wrapper/gradle-wrapper.properties` tersedia. |
| `app/proguard-rules.pro` | PENDING T-06 | Direferensikan oleh release build tetapi belum tersedia pada snapshot. |
| CI workflows dan shared contract helper | PENDING T-06/T-07 | Ikuti ADR-006 tanpa duplikasi parser. |

## 6. Level 1 Escalation — Build Environment

Workspace belum menyediakan:

- `gradlew`.
- `gradlew.bat`.
- `gradle/wrapper/gradle-wrapper.jar`.

Riwayat review sebelumnya juga mencatat penolakan eksekusi Java pada sandbox Mobile. Tidak ada bukti baru yang menunjukkan masalah lingkungan telah terselesaikan.

**Owner: DevOps (T-06).**

1. Lengkapi Gradle 8.9 wrapper dari distribusi resmi dan verifikasi integritasnya.
2. Pastikan executable permission untuk wrapper sesuai.
3. Siapkan JDK 17 dan Android SDK 35 di runner yang diizinkan.
4. Lengkapi file konfigurasi ProGuard dan workflow mengikuti ADR-006.
5. Jalankan seluruh automated gates pada SHA commit yang sama.
6. Lampirkan output, status keluar, laporan unit test, laporan lint serta identitas APK pada deployment log.

Tidak perlu mengubah minSdk atau melemahkan lint untuk mengatasi keterbatasan sandbox.

## 7. Verification Gates

| Gate | Status R3 | Kriteria penerimaan |
|---|---|---|
| Inspeksi duplikat CR-08 | PASS — static | Tepat satu override produksi. |
| Inspeksi ordering CR-07 | PASS — static | Gate aktif sebelum launcher dipanggil. |
| Regression coverage CR-04/CR-07 | PARTIAL | Jalur produksi dan kasus negatif terkait benar-benar diuji. |
| Gradle wrapper | BLOCKED | Wrapper lengkap dan tervalidasi. |
| Static contract suite | NOT RUN | Suite tersedia dan exit code 0. |
| `./gradlew testDebugUnitTest` | NOT RUN | Semua JVM unit test lulus. |
| `./gradlew lintDebug` | NOT RUN | Tidak ada lint error, termasuk NewApi. |
| `./gradlew assembleDebug` | NOT RUN | APK debug berhasil dibangun. |
| Signed minified release | NOT RUN | R8, signing, metadata, serta version parity diverifikasi. |
| Physical-Device Gate #2 | NOT RUN | Bukti SM-01..SM-10 sesuai ADR-006. |

## 8. QA Priorities — Kebutuhan Pengguna

Tujuan utama aplikasi adalah menjalankan remote control Antigravity secara lancar dengan dukungan minimal Android Lollipop. Deklarasi minSdk dan UI native saja tidak cukup untuk menyatakan tujuan tersebut tercapai.

| Prioritas | Skenario | Bukti minimum |
|---|---|---|
| P0 | Android API 21–23 | Cold start, provider lawas, tidak crash, banner dan fallback dapat digunakan. |
| P0 | Fungsi remote aktual | Dashboard, membuka sesi, aksi remote aman dan pembaruan realtime diamati langsung. |
| P0 | Autentikasi | Login yang didukung layanan serta fallback resmi diuji terpisah; jangan mengasumsikan cookie browser tersinkron ke WebView. |
| P1 | Performa | Ukur frame/jank saat scrolling, gesture, rotasi, IME dan fullscreen pada perangkat nyata. |
| P1 | Reset data dan cache | Verifikasi Privacy Shield, persistensi data ketika reset ditolak serta penghapusan setelah OS menerima. |
| P1 | Upload dan download | Sukses, cancel, pilih ulang, file tidak terbaca dan Activity destruction. |
| P1 | Pemulihan koneksi | Offline, reconnect dan perpindahan jaringan tanpa pengulangan transaksi. |

Jika layanan web tidak mendukung provider Chromium yang tersedia pada Android Lollipop, dokumentasikan secara eksplisit perbedaan antara kompatibilitas shell Android dan kompatibilitas fungsi remote. Jangan mengklaim semua fitur bekerja tanpa bukti perangkat.

## 9. Keputusan Akhir

**HOLD MERGE — PROCEED TO DEVOPS/QA VERIFICATION.**

Perbaikan Mobile yang terlihat pada R3 cukup untuk memulai validasi build dan QA. Tidak ada dasar untuk meminta penulisan ulang seluruh fitur.

Syarat persetujuan merge:

- [x] Hapus duplicate override reset penuh.
- [x] Perbaiki urutan registrasi launch gate.
- [x] Tambahkan regression tests dasar reset dan picker.
- [ ] Verifikasi implementasi coordinator dan regression coverage melalui jalur produksi.
- [ ] Lengkapi wrapper dan buktikan unit test, lint serta assembleDebug berhasil pada commit yang sama.
- [ ] Tinjau ulang temuan konkret dari compiler, lint dan QA bila tersedia.

Syarat distribusi publik tambahan:

- [ ] Signed release minified, signature, version parity dan hash kandidat terverifikasi.
- [ ] Physical-Device Gate #2 SM-01..SM-10 memperoleh bukti sesuai ADR-006.
- [ ] Dukungan remote aktual dan keterbatasan Android lawas dilaporkan secara jujur.

**Tidak ada persetujuan merge atau publikasi pada tahap ini.**
