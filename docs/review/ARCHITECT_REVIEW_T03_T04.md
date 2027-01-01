# Architecture Code Review — AGY Remote

Project: `proj-41e685d5`  
Scope: T-03 Android Foundation & Core Engine, T-04 Productivity & JVM Tests  
Decision: **REQUEST CHANGES**  
Review method: inspeksi kode statis terhadap workspace yang tersedia. Tidak ada klaim eksekusi Gradle, JVM, lint atau perangkat fisik.

## 1. Ringkasan keputusan

Fondasi aplikasi sudah terbentuk, tetapi implementasi belum memenuhi kontrak integrasi end-to-end. Keberadaan controller dan unit test terpisah belum membuktikan fitur dapat digunakan dari Activity utama.

| Area | Status | Catatan |
|---|---|---|
| Android API 21–35 | PARTIAL | Konfigurasi SDK sesuai; lint NewApi dan build belum dibuktikan. |
| Remote WebView | PARTIAL | Hardening dasar tersedia; recovery dan isolasi error perlu diperbaiki. |
| Produktivitas | BLOCKED | Controller belum dihubungkan dengan Activity. |
| Privacy Shield | BLOCKED | Startup window policy belum dipanggil oleh Activity. |
| Konektivitas | BLOCKED | Watchdog belum didaftarkan melalui lifecycle Activity. |
| Reset data | BLOCKED | Alur penyelesaian asynchronous dan reset penuh belum konsisten. |
| JVM tests | BLOCKED | Ada ketidaksesuaian deterministik sanitizer dengan assertion. Belum dieksekusi. |
| CI/CD dan release | PENDING | T-06/T-07 belum tersedia dalam snapshot. |
| Physical Gate #2 | NOT RUN | Perlu bukti perangkat fisik. |

## 2. Temuan wajib diperbaiki

### CR-01 — P0 — Integrasi produktivitas dan watchdog belum aktif

**Referensi:** AC-05, AC-06, AC-07, EC-06; ARCHITECTURE.md §3, §5–7; ADR-002 §2 dan §4; ADR-005 §4–5.

**Bukti:**
- `MainActivity.kt:100–150` menyiapkan UI dasar dan WebView tanpa membuat `ProductivityController` atau repository.
- `MainActivity.kt:621–697` menyediakan integration hooks tetapi tidak ada pemasangan controller.
- `MainActivity.kt:699–754` tidak memiliki registrasi `ConnectionWatchdog` melalui `onStart` atau pelepasan watchdog melalui `onStop`.
- `ProductivityController.kt:39–47` hanya merupakan deklarasi konstruktor. Pencarian pemanggilan konstruktor tidak menemukan konsumen lain.
- `activity_main.xml:48–54,253–257` menyediakan host kosong untuk banner dan Quick Control.

**Dampak:** UI produktivitas tidak dapat dijangkau. Preferensi jendela tidak diterapkan sebelum dokumen sensitif ditampilkan. Status koneksi tidak diperbarui oleh watchdog.

**Owner:** Mobile-1 untuk integrasi Activity; Mobile-2 untuk kontrak controller dan repository.

**Perbaikan yang diwajibkan:**
1. Buat repository dan controller satu kali per Activity dengan dependency yang benar.
2. Terapkan `applyInitialWindowPolicySync()` sebelum menampilkan konten WebView sensitif.
3. Hubungkan `attach()`, `renderUiState()`, `handleBackPress()`, `onConfigurationChanged()`, `onResume()` dan `detach()` pada lifecycle yang sesuai.
4. Hubungkan `ConnectionWatchdog` dengan `updateConnectionState`, registrasi satu kali per `onStart` dan pelepasan idempotent pada `onStop`.
5. Hubungkan setting pull-to-refresh dan diagnostik dengan Activity. Terapkan kembali zoom saat WebView dibuat ulang.
6. Pastikan pilihan startup bookmark digunakan jika diaktifkan dan valid. Hindari race antara pemuatan preferensi dan navigasi HOME.
7. Gunakan satu pemilik kebijakan window flags agar implementasi Activity dan WindowPolicy tidak saling menimpa.

**Regression tests:** Cold start menampilkan Quick Pill; membuka Snippets/Bookmarks/Settings; Back menutup sheet sebelum history; rotasi mempertahankan WebView; Privacy Shield tersimpan aktif sebelum konten; offline dan reconnect tidak memicu reload otomatis; start-stop berulang tidak menggandakan callback.

### CR-02 — P0 — Activity recovery dapat menghasilkan WebView kosong

**Referensi:** ADR-002 §2–3; AC-02.

**Bukti:** `MainActivity.kt:131–149,731–745`.

`initialNavigationDispatched` dipulihkan dari saved state. Apabila instance lama telah mengirim navigasi tetapi bundle WebView tidak disimpan atau restore gagal, nilai flag tetap true dan kondisi `!restored && !initialNavigationDispatched` menjadi false.

**Dampak:** Activity baru mempunyai WebView baru namun tidak mengirim navigasi awal.

**Perbaikan:** Jadikan penanda navigasi awal milik instance WebView yang sedang hidup, bukan pengganti keberhasilan restore. Restore valid menghentikan startup navigation; restore gagal atau tidak tersedia harus memuat bookmark tervalidasi atau HOME tepat sekali. Tangani kegagalan restore dengan fallback aman.

**Regression tests:**
- Cold start tanpa Bundle: satu navigasi.
- Restore berhasil: nol navigasi tambahan.
- Flag lama true tanpa bundle: satu navigasi fallback.
- Restore menghasilkan null atau state tidak layak: satu navigasi fallback.
- Rotasi yang ditangani `configChanges`: nol navigasi tambahan.

### CR-03 — P0 — Kontrak sanitizer dan unit test tidak konsisten

**Referensi:** `DownloadCoordinator.kt:64–115`; `CoreEngineTest.kt:129–142`.

Untuk filename `...`, operasi penggantian `..` menjadi `_` menghasilkan `_.`. Nilai tersebut tidak mengenai fallback `download`, sementara unit test mengharapkan `download`.

**Status:** Ketidaksesuaian ditentukan melalui evaluasi kode; bukan hasil eksekusi Gradle.

**Perbaikan:** Tangani kandidat filename yang seluruhnya berupa titik atau tidak memiliki nama bermakna sebelum transformasi yang menghilangkan informasi tersebut. Pertahankan perlakuan terhadap nama normal dan batas panjang. Jangan sekadar mengubah assertion untuk menutupi perbedaan.

**Regression tests:** Nama kosong, `.`, `..`, `...`, nama valid dengan ekstensi, nama hasil sanitasi, serta batas 120 karakter.

### CR-04 — P1 — Reset penuh belum mempunyai hasil final yang dapat dipercaya

**Referensi:** FR-04.4; ADR-005 §6.

**Bukti:**
- `ProductivityController.kt:343–357` menampilkan sukses segera setelah memanggil `remoteActions.resetSession()`.
- `MainActivity.kt:564–598` menjalankan pembersihan secara asynchronous, mengabaikan nilai callback cookie dan tetap menampilkan sukses jika WebView baru berhasil dibuat.
- `MainActivity.kt:607–619` menyediakan `performFullAppDataReset()` tetapi belum terhubung ke alur Settings.
- `CookieCoordinator.kt:102–130` memakai Boolean yang belum membedakan tidak adanya cookie, kegagalan API, dan keberhasilan operasi secara lengkap.

**Dampak:** Pengguna dapat menerima notifikasi sukses sebelum reset selesai. Pembersihan granular belum membuktikan seluruh data profil WebView telah dibersihkan.

**Perbaikan:** Tetapkan satu koordinator reset. Pisahkan Clear Cache dari Clear All Data & Logout. Untuk reset penuh, gunakan jalur sistem sesuai ADR-005 dengan konfirmasi konsekuensi proses berhenti atau kontrak lain yang telah dibuktikan setara. Jika mempertahankan reset granular, tunggu tahapan asynchronous dan gunakan hasil eksplisit; Boolean `removed=false` tidak otomatis berarti kegagalan jika memang tidak ada cookie. Cegah writer lama mengembalikan state. Jangan menampilkan sukses dari dua tempat. Pastikan jadwal flush foreground kembali aktif jika aplikasi tetap berjalan.

**Regression tests:** Cache tidak logout; reset berhasil; reset ditolak; cookie kosong; callback tertunda; Activity berhenti ketika reset berjalan; writer lama tidak memulihkan data.

### CR-05 — P1 — Error SSL belum diisolasi terhadap dokumen utama

**Referensi:** AC-06, EC-02; ADR-002 §6.

**Bukti:** `RemoteWebViewClient.kt:330–345` selalu memanggil `stateMachine.onMainFrameError()` dan menampilkan overlay untuk setiap SSL error.

**Perbaikan:** Pertahankan pembatalan SSL tanpa pengecualian. Klasifikasikan konteks navigasi sebelum mengubah state dokumen utama. Apabila callback tidak cukup untuk membuktikan bahwa kegagalan berasal dari dokumen utama, jangan menutupi dokumen sehat karena kegagalan subresource. Hindari mekanisme melanjutkan koneksi dengan sertifikat tidak valid.

**Regression tests:** SSL dokumen utama dibatalkan dan menghasilkan pesan keamanan; SSL subresource dibatalkan tanpa mengganti READY; callback usang tidak mengubah dokumen baru.

### CR-06 — P1 — Saved state belum memenuhi batas histori aman

**Referensi:** ADR-002 §3.

**Bukti:** `MainActivity.kt:731–745` hanya memvalidasi URL aktif sebelum `WebView.saveState`. `MainActivity.kt:137–144` hanya memeriksa current item setelah restore.

**Dampak:** Histori WebView dapat memuat halaman sebelumnya yang tidak layak disimpan walaupun halaman terakhir valid. Tidak ada batas eksplisit terhadap ukuran state tambahan.

**Perbaikan:** Validasi kelayakan seluruh histori dan ukuran state sebelum penyimpanan. Bila isi bundle tidak dapat dipastikan aman, abaikan penyimpanan WebView dan gunakan fallback HOME/bookmark tervalidasi sesuai ADR-002. Jangan persist snapshot mentah ke penyimpanan aplikasi.

**Regression tests:** Histori remote aman; histori campuran dengan halaman login; histori dengan query sensitif; state terlalu besar; recovery tetap menghasilkan halaman yang dapat digunakan.

### CR-07 — P1 — Pemeriksaan file picker dapat memblokir UI

**Referensi:** FR-02.3, EC-05; ARCHITECTURE.md §3.

**Bukti:** `FileChooserCoordinator.kt:111–166` memanggil `openAssetFileDescriptor` dari jalur hasil Activity tanpa dispatcher I/O. Maksimal 20 URI dapat diperiksa secara berurutan. `requestGeneration` dinaikkan tetapi belum digunakan saat memproses hasil.

**Perbaikan:** Pindahkan pemeriksaan keterbacaan URI ke dispatcher I/O dengan lifecycle cancellation. Kirim hasil ke main thread hanya untuk permintaan yang masih aktif. Pastikan satu hasil tidak menyelesaikan callback milik permintaan berbeda; gunakan pengaitan request-result yang jelas atau cegah permintaan tumpang tindih. Semua jalur pembatalan harus menyelesaikan callback tepat sekali.

**Regression tests:** Pilih file valid, cancel, izin ditolak, provider lambat, Activity dihancurkan, hasil tertunda dan permintaan pemilihan berikutnya.

## 3. ADR-to-Code Symbol Parity

| Kontrak | Hasil |
|---|---|
| `RemoteActions` | Sepuluh fungsi tersedia sesuai ARCHITECTURE.md §6. |
| `RemoteUiState`, `ConnectionState`, `PageState` | Nama dan field utama sesuai baseline. |
| `MainActivity` dan `RemoteWebView` | Tersedia; integrasi produktivitas dan recovery belum lengkap. |
| `ProductivityController` | Tersedia tetapi tidak diinstansiasi oleh Activity. |
| `ConnectionWatchdog` | Tersedia tetapi belum dihubungkan ke lifecycle Activity. |
| `quickControlHost`, `connectionBanner`, `remoteContainer`, `topProgress`, `errorContainer` | Host layout tersedia. |
| `agy.versionName`, `agy.versionCode` | Gradle property tersedia dengan default 1.0.0/1 serta validasi input. |
| `app/proguard-rules.pro` | Direferensikan Gradle tetapi tidak terlihat pada snapshot; pemilik DevOps menurut ownership matrix. |
| Gradle wrapper | Hanya `gradle-wrapper.properties` terlihat; launcher dan wrapper JAR belum terlihat. |
| Workflow dan shared DAG helper | Belum terlihat; T-06/T-07 pending. |

## 4. Hal yang sudah sesuai berdasarkan inspeksi statis

- `minSdk=21`, `targetSdk=35`, `compileSdk=35`, JDK 17, ViewBinding dan core library desugaring dikonfigurasi.
- Manifest mendeklarasikan hardware acceleration, pembatasan cleartext, serta `configChanges` yang ditentukan ADR.
- `RemoteWebView` mengaktifkan JavaScript dan DOM storage, membatasi file access dan menolak mixed content.
- UA bawaan provider dipertahankan. Tidak ada kebutuhan bridge atau injeksi DOM pada baseline.
- Pull-to-refresh secara awal nonaktif.
- `RemoteActions` dan `RemoteUiState` memisahkan shell produktivitas dari akses WebView langsung.
- Callback HTTP dan network modern mempunyai pemeriksaan `isForMainFrame`.
- Form resubmission tidak dikirim ulang secara otomatis.
- Tersedia unit test untuk kebijakan navigasi, core, repository, codec, konektivitas dan window policy. Keberadaan file bukan bukti test lulus.

## 5. Verification gates sebelum persetujuan ulang

### Mobile-1 dan Mobile-2

- [ ] CR-01 sampai CR-07 ditangani dengan regression tests.
- [ ] Wrapper Gradle lengkap, dapat dijalankan dari checkout bersih, dan tervalidasi.
- [ ] JVM unit tests lulus pada commit yang direview.
- [ ] Android Lint lulus, khususnya nol error NewApi.
- [ ] Debug APK berhasil dibangun.
- [ ] Pengujian integrasi Activity membuktikan controller benar-benar aktif.

### Security, DevOps dan QA

- [ ] T-05: laporan security sign-off tersedia.
- [ ] T-06: workflow build dan release, aturan R8, shared helper, version parity dan deployment log tersedia.
- [ ] T-07: static contract suite AC-01..AC-10 dan EC-01..EC-06 tersedia dan lulus.
- [ ] QA memverifikasi kontras token Light/Dark dan perilaku startup Privacy Shield.
- [ ] Signed minified release candidate diverifikasi metadata dan signature-nya sebelum distribusi.

### Physical Gate #2

SM-01 hingga SM-10 tetap **NOT RUN** sampai bukti tersedia. Prioritaskan perangkat API 21–23 dan API 33–35. Uji login WebView dan Custom Tabs sebagai konteks terpisah; keberhasilan login browser tidak membuktikan login WebView. Uji sesi remote nyata, stabilitas rotasi, upload/download, reconnect dan frame performance. Jangan menyatakan kompatibilitas fungsi remote atau target kelancaran telah terbukti hanya melalui inspeksi statis.

## 6. Kesimpulan

**Tahan persetujuan merge untuk snapshot implementasi saat ini.** Mobile-1 dan Mobile-2 dapat langsung memperbaiki temuan tanpa keputusan produk baru. T-05/T-06/T-07 merupakan tahap lanjutan yang belum selesai, bukan bukti kegagalan eksekusi. Persetujuan ulang memerlukan implementasi terintegrasi dan bukti pengujian. Distribusi publik tetap memerlukan Gate #2 sesuai ADR-006.
