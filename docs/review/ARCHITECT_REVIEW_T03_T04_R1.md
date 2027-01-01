# Architecture Code Review — Retry #1

**Project:** AGY Remote (`proj-41e685d5`)  
**Scope:** T-03 Android Foundation & Core Engine, T-04 Productivity & JVM Tests  
**Decision:** REQUEST CHANGES  
**Previous review:** `docs/review/ARCHITECT_REVIEW_T03_T04.md`  
**Method:** Inspeksi statis terhadap snapshot revisi. Tidak ada klaim eksekusi Gradle, lint, JVM test atau perangkat fisik.

## 1. Status temuan sebelumnya

| ID | Prioritas | Status review ulang | Bukti |
|---|---|---|---|
| CR-01 | P0 | ADDRESSED — static | Activity menginstansiasi repository, controller, watchdog dan menerapkan startup window policy sebelum memasang WebView. |
| CR-02 | P0 | ADDRESSED — static | StartupNavigationCoordinator memisahkan keputusan navigasi dari flag Activity lama. |
| CR-03 | P0 | ADDRESSED — static | Kandidat filename yang seluruhnya berupa titik ditangani sebelum normalisasi. Regression test ditambahkan. |
| CR-04 | P1 | OPEN — blocking | Reset penuh masih menghapus data lokal sebelum mengetahui hasil permintaan sistem dan dapat berakhir dengan pesan sukses granular setelah penolakan sistem. |
| CR-05 | P1 | ADDRESSED — static | SSL dibatalkan dan callback dibedakan berdasarkan klasifikasi konteks navigasi. |
| CR-06 | P1 | ADDRESSED — static | Seluruh URL histori diperiksa; batas 25 item dan 128 KiB diterapkan. |
| CR-07 | P1 | PARTIAL — blocking | Pemeriksaan URI telah dipindahkan ke dispatcher I/O, tetapi korelasi hasil launcher terhadap permintaan asal belum aman. |

Status ADDRESSED — static berarti perubahan implementasi terlihat pada source code, bukan bukti test telah lulus.

## 2. Perbaikan yang diterima secara statis

### CR-01 — Integrasi produktivitas

Referensi `MainActivity.kt:124–204,335–375,796–829,853–863,1028–1035`.

- Repository dan ProductivityController dibuat satu kali per Activity.
- `applyInitialWindowPolicySync()` dipanggil sebelum WebView dibuat.
- Quick Control dan banner terhubung dengan controller.
- Back memberikan prioritas kepada sheet dan Quick Control.
- Watchdog mengikuti `onStart()` dan `onStop()`.
- Pengaturan zoom diterapkan kembali ketika WebView dibuat.
- Startup bookmark diselesaikan sebelum navigasi HOME dijalankan.

Pengujian runtime tetap diperlukan untuk memastikan host view, callback sheet, posisi pill dan pengaturan window berfungsi pada perangkat sebenarnya.

### CR-02 dan CR-06 — Recovery dan saved state

Referensi `MainActivity.kt:183–258,376–379,831–851`; `WebViewStateGuard.kt:12–71`.

Planner per live WebView menggantikan flag navigasi persisten. History kosong, terlalu banyak, atau mengandung URL tidak layak tidak disimpan. Ukuran bundle diukur menggunakan Parcel sebelum dimasukkan ke saved state.

Follow-up reliabilitas: tangani RuntimeException yang relevan dari provider saat saveState/restoreState sehingga kegagalan provider dapat berakhir dengan fallback aman, bukan crash. Jangan menganggap validasi URL sebagai jaminan seluruh isi bundle Chromium bebas informasi sensitif.

### CR-03 — Filename sanitizer

Referensi `DownloadCoordinator.kt:66–125`; `DownloadCoordinatorFilenameTest.kt`.

Kasus `.`, `..`, `...` dan whitespace ditangani sebelum penggantian traversal sequence. Test tambahan mencakup nama valid, ekstensi, prefix path dan batas panjang.

### CR-05 — SSL error isolation

Referensi `RemoteWebViewClient.kt:399–427`.

`handler.cancel()` tetap dijalankan tanpa pengecualian. Hanya hasil klasifikasi MAIN_FRAME yang mengubah state dokumen utama. Pertahankan regression test untuk subresource, callback usang dan navigasi utama.

## 3. Blocker CR-04 — Reset penuh belum konsisten

**Prioritas:** P1  
**Owner:** Mobile-1 dan Mobile-2  
**Referensi:** ADR-005 §6; FR-04.4.

### Bukti

1. `RemoteActions.kt` menyediakan implementasi default `resetAllApplicationData()` yang memanggil `resetSession()` lalu selalu mengembalikan false.
2. `MainActivity.kt:690–759` mengimplementasikan `resetSession()` tetapi tidak mengoverride `resetAllApplicationData()`.
3. `ProductivityController.kt:343–362` melakukan `repository.clearAll()` dan menerapkan setting default sebelum meminta reset sistem. Nilai Boolean dari reset penuh tidak diperiksa.
4. `MainActivity.kt:706–744` menjalankan fallback granular setelah sistem menolak reset. Exception dari WebStorage diabaikan, sementara keberhasilan cookie dan pembuatan ulang WebView dapat menghasilkan pesan berhasil.
5. `ActivityIntegrationAndRecoveryTest.kt:153–164` memverifikasi bahwa penolakan sistem diikuti keberhasilan granular. Test ini tidak membuktikan bahwa reset penuh sesuai ADR.

### Dampak

- Data lokal dapat hilang meskipun permintaan reset penuh gagal.
- Privacy Shield dapat dinonaktifkan ketika dokumen sensitif lama masih tersedia.
- Keberhasilan penghapusan cookie tidak membuktikan seluruh data profil WebView telah terhapus.
- Kontrak Boolean reset tidak menyampaikan hasil permintaan sistem secara benar.

### Keputusan perbaikan

Gunakan satu jalur khusus Clear All Data & Logout:

1. Konfirmasi pengguna menjelaskan kehilangan data lokal dan kemungkinan proses aplikasi dihentikan.
2. Cegah permintaan reset ganda sejak awal operasi.
3. Delegasikan reset penuh langsung ke implementasi eksplisit `MainActivity.resetAllApplicationData()`.
4. Pertahankan Privacy Shield dan data lokal hingga hasil permintaan sistem diketahui.
5. Bila sistem menerima permintaan, jangan membuat WebView baru atau menyatakan penghapusan telah selesai sebelum sistem melaksanakannya.
6. Bila sistem menolak atau API gagal, tampilkan kegagalan, pulihkan lifecycle yang dihentikan dan pertahankan data lokal.
7. Jika granular reset tetap disediakan, gunakan sebagai operasi berbeda dengan penjelasan batasannya, bukan fallback sukses untuk reset penuh.
8. Hapus default interface yang menimbulkan efek samping ambigu atau wajibkan implementasi eksplisit sesuai kontrak.

### Regression tests wajib

| Skenario | Expected |
|---|---|
| OS menerima reset | Permintaan diterima; tidak ada navigasi ulang atau sukses palsu sebelum proses berhenti. |
| OS menolak reset | Pesan gagal; bookmark, snippet, setting, dan Privacy Shield tetap dipertahankan. |
| API melempar exception | Tidak crash, tidak melaporkan sukses, data lokal tetap tersedia. |
| Reset ditekan dua kali | Satu permintaan efektif. |
| Clear Cache | Cookie, login dan data produktivitas tidak dihapus. |
| Reset granular gagal | Tidak disamakan dengan keberhasilan reset penuh. |

## 4. Blocker CR-07 — Korelasi hasil file picker

**Prioritas:** P1  
**Owner:** Mobile-1  
**Referensi:** ADR-004 §5; EC-05.

### Bukti

- `FileChooserCoordinator.kt:110–113` menggunakan satu launcher untuk seluruh permintaan.
- `FileChooserCoordinator.kt:119–148` membatalkan callback lama dan meluncurkan permintaan baru.
- `FileChooserCoordinator.kt:166–168` menentukan generation dari request aktif saat hasil diterima.
- `FileChooserCoordinator.kt:181–199` sudah memindahkan validasi keterbacaan ke I/O dispatcher serta memeriksa generation sebelum penyelesaian callback.

Generation guard yang ada melindungi hasil pekerjaan I/O yang telah dimulai. Guard tersebut belum mengidentifikasi asal Activity Result yang baru diterima.

### Keputusan perbaikan

Terapkan single-flight pada peluncuran picker, bukan hanya pada callback WebView. Jangan menerima peluncuran baru selama hasil launcher sebelumnya belum dikonsumsi, termasuk ketika callback lamanya sudah dibatalkan. Alternatif berupa pengaitan request-result individual harus menjamin lifecycle dan pemulihan Activity yang benar.

Pastikan pembatalan callback selalu tepat sekali, hasil usang dibuang, dan validasi URI tetap menggunakan dispatcher I/O.

### Regression tests wajib

- Pemilihan file valid dan pembatalan normal.
- Permintaan kedua ketika picker pertama masih aktif.
- Hasil launcher pertama datang terlambat setelah callback dibatalkan.
- Provider lambat dan permintaan berikutnya setelah penyelesaian.
- Activity dihancurkan ketika validasi berjalan.
- URI yang tidak dapat dibaca ditolak tanpa crash.

Pengujian FileChooserRequestTracker secara terpisah tidak cukup untuk membuktikan korelasi Activity Result.

## 5. ADR-to-Code Symbol Parity

| Kontrak | Status |
|---|---|
| ProductivityController.attach/renderUiState/detach | Terhubung pada Activity. |
| ConnectionWatchdog.start/stop | Terhubung pada lifecycle. |
| StartupNavigationCoordinator | Tersedia dan dipakai. |
| WebViewStateGuard | Tersedia dan dipakai. |
| RemoteActions.resetAllApplicationData | DRIFT: default interface tidak mewakili hasil aktual permintaan sistem. |
| SessionResetCoordinator | Tersedia; semantik penolakan reset penuh perlu diperbaiki. |
| AppSettings preference keys | Sesuai dengan skema ADR-005 pada snapshot. |
| agy.versionName / agy.versionCode | Property tersedia; baseline 1.0.0/1. |
| app/proguard-rules.pro | Belum terlihat; merupakan pekerjaan DevOps T-06. |
| Gradle wrapper | Hanya properties terlihat; launcher dan JAR belum tersedia pada tree. |
| CI workflow / shared DAG helper | Belum terlihat; T-06/T-07 pending. |

## 6. Testing dan build reproducibility

| Gate | Status | Catatan |
|---|---|---|
| Inspeksi statis perubahan | REVIEWED | Lima temuan menunjukkan perbaikan, dua masih terbuka. |
| JVM regression test source | PRESENT | Belum ada hasil eksekusi. |
| Activity integration runtime | NOT VERIFIED | Test bernama ActivityIntegrationAndRecoveryTest menjalankan planner/reducer tanpa Activity Android. |
| Gradle wrapper checkout bersih | BLOCKED | Launcher dan wrapper JAR belum terlihat. |
| testDebugUnitTest | NOT RUN | Bukti aktual belum tersedia. |
| lintDebug | NOT RUN | Nol error NewApi belum dibuktikan. |
| assembleDebug | NOT RUN | Debug APK belum dibuktikan. |
| Gate #2 SM-01..SM-10 | NOT RUN | Memerlukan perangkat dan layanan remote sebenarnya. |

### Handoff Mobile / DevOps

Lengkapi wrapper Gradle 8.9 yang tervalidasi. Gunakan JDK 17 dan Android SDK 35. Dari checkout commit yang sama, jalankan secara terpisah:

```text
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

Simpan commit SHA, versi tooling, hasil setiap task, jumlah test, laporan lint dan identitas APK. Kegagalan lingkungan harus dilaporkan sebagai BLOCKED, bukan PASS.

### Handoff QA

Tambahkan pengujian instrumentasi atau harness Android yang menjalankan lifecycle Activity. Verifikasi Quick Pill, sheet, Back, startup Privacy Shield, rotasi, recovery, pergantian jaringan, reset gagal dan file picker.

Untuk Gate #2, prioritaskan API 21–23 dan API 33–35. Bedakan keberhasilan membuka Custom Tabs dari keberhasilan login dalam WebView. Verifikasi remote control sebenarnya dan ukur frame/jank sebelum menyatakan target kelancaran tercapai.

## 7. Keputusan akhir

**REQUEST CHANGES — persetujuan merge ditahan.**

Kriteria review ulang:

- [ ] CR-04 sesuai kontrak reset penuh ADR-005, termasuk negative test penolakan sistem.
- [ ] CR-07 menjamin isolasi hasil launcher terhadap callback baru.
- [ ] Gradle wrapper lengkap dan dapat digunakan dari checkout bersih.
- [ ] JVM unit tests lulus pada commit yang ditinjau.
- [ ] Android lint lulus tanpa error NewApi.
- [ ] Debug APK berhasil dibangun.
- [ ] Tersedia pengujian integrasi Activity yang relevan.

T-05, T-06 dan T-07 dapat dipersiapkan paralel. Persetujuan distribusi publik tetap mengikuti ADR-006, termasuk security sign-off, verifikasi metadata APK, signing dan Physical-Device Gate #2.
