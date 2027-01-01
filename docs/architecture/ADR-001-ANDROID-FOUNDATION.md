# ADR-001 — Android Foundation dan Compatibility Baseline

Status: Ditetapkan untuk desain v1.0.0  
Referensi: PRD §3, AC-01, EC-01, R-05

## Konteks

Aplikasi harus berjalan sejak Android 5.0, tetapi dibangun dan ditargetkan untuk Android 15. Versi Android WebView aktual tidak selalu sama dengan versi OS. API Android dan fitur engine web harus diperiksa secara terpisah.

## Keputusan

### Toolchain baseline

| Komponen | Versi / kebijakan |
|---|---|
| Application ID / namespace | `com.agy.remote` |
| minSdk / targetSdk / compileSdk | 21 / 35 / 35 |
| JDK / Java compatibility / Kotlin JVM target | 17 / 17 / 17 |
| Gradle wrapper | 8.9 |
| Android Gradle Plugin | 8.7.3 |
| Kotlin Android plugin | 2.0.21 |
| Core library desugaring | `com.android.tools:desugar_jdk_libs:2.1.4` |
| AndroidX Core KTX | 1.15.0 |
| AppCompat | 1.7.0 |
| Activity KTX | 1.9.3 |
| Lifecycle Runtime KTX | 2.8.7 |
| AndroidX WebKit | 1.12.1 |
| Material Components | 1.12.0 |
| AndroidX Browser | 1.8.0 |
| Core SplashScreen | 1.0.1 |
| SwipeRefreshLayout | 1.1.0 jika digunakan |
| JVM testing | JUnit 4.13.2; JSON parser JVM yang kompatibel dengan codec produksi |

Versi merupakan baseline yang harus dibuktikan melalui dependency resolution, manifest merger, compile dan lint CI. Tidak menggunakan versi dinamis `+`, `latest.release`, repositori HTTP, maupun `tools:overrideLibrary` untuk memaksa dependensi yang tidak lagi mendukung API 21.

- Gunakan Kotlin DSL dan `google()`, `mavenCentral()`, Gradle Plugin Portal untuk plugin yang diperlukan.
- Wrapper lengkap termasuk JAR resmi dan checksum distribusi Gradle. Jangan membuat wrapper palsu yang mengandalkan instalasi Gradle sistem.
- `buildFeatures.viewBinding = true`; Compose, KAPT dan database framework tidak diperlukan.
- Aktifkan `isCoreLibraryDesugaringEnabled = true`. Desugaring tidak menggantikan runtime guard untuk Android SDK API.
- `android.useAndroidX=true`, resource non-transitive jika sesuai konfigurasi build.
- Aktifkan hardware acceleration. Jangan memaksa `LAYER_TYPE_HARDWARE` pada seluruh hierarchy tanpa bukti profiling.

### UI dan manifest

Gunakan `AppCompatActivity`, ViewBinding, XML layouts, Material Components DayNight dan `androidx.core:core-splashscreen`. Install splash sebelum `super.onCreate`; gunakan tema fallback yang aman API 21. Jangan memblokir splash menunggu konten remote selesai dimuat.

`MainActivity` adalah launcher, exported hanya untuk kebutuhan launcher. Tidak mendaftarkan deep link arbitrary atau exported service/provider. Tidak menggunakan orientation lock, `noHistory`, `clearTaskOnLaunch`, atau manifest yang memaksa Activity baru saat kembali dari browser.

Permission baseline hanya `INTERNET` dan `ACCESS_NETWORK_STATE`. Storage umum tidak diperlukan untuk file chooser berbasis SAF dan tujuan unduhan app-specific. Permission tambahan memerlukan review Security serta kebutuhan produk yang jelas.

### Compatibility matrix

| Kemampuan | API 21–22 | API 23 | API 24–25 | API 26–35 |
|---|---|---|---|---|
| Navigasi WebView | overload String | overload String | WebResourceRequest | WebResourceRequest |
| Error dokumen | callback legacy | request + main-frame guard | sama | sama |
| Watchdog | NetworkCallback berbasis request + snapshot aktif | sama, cek capabilities | default network callback | default network callback |
| Renderer crash recovery | fallback Activity bila perlu | fallback Activity | fallback Activity | `onRenderProcessGone` |
| System UI / IME | AndroidX compat | compat | compat | compat termasuk edge-to-edge API 35 |
| Splash | AndroidX compat | AndroidX compat | AndroidX compat | AndroidX compat, platform bila tersedia |

Overload `shouldOverrideUrlLoading(WebView, String)` tetap disediakan untuk kompatibilitas. Jangan menganggap `WebResourceRequest` overload navigasi tersedia sebelum API 24. Callback error modern dimulai API 23.

### WebView provider guard

1. Gunakan `WebViewCompat.getCurrentWebViewPackage(context)` untuk diagnostik; tangani hasil null, format versi tak dikenal, dan provider yang gagal diinisialisasi.
2. Versi major di bawah 90 menjadi ambang peringatan kompatibilitas awal, bukan sertifikasi keamanan atau bukti bahwa provider di atas ambang pasti mendukung situs.
3. Jika provider dapat dibuat, tetap coba memuat beranda dan tampilkan banner pembaruan non-blocking ketika provider lawas/tidak diketahui.
4. Jika konstruktor WebView gagal karena provider tidak tersedia, jangan crash loop: tampilkan halaman native dengan tombol update provider, coba lagi dan buka browser.
5. Buat WebView secara programatis setelah host native siap agar kegagalan inflasi WebView tidak mematikan seluruh layout.
6. Fitur opsional AndroidX WebKit harus memakai `WebViewFeature.isFeatureSupported(...)`; API framework lebih baru memerlukan SDK guard atau compat wrapper.
7. Sediakan diagnostik SDK/provider tanpa ID perangkat atau isi sesi.

## Alternatif dan trade-off

- Compose tidak dipilih untuk baseline ini karena UI native relatif kecil dan interoperabilitas WebView lebih sederhana dengan Views.
- Multi-module Gradle tidak dipilih guna mengurangi waktu dan kompleksitas awal; batas package tetap memisahkan tanggung jawab.
- Bundle engine browser sendiri tidak dipilih karena ukuran APK dan tanggung jawab pembaruan keamanan. Konsekuensinya perangkat lawas mungkin hanya dapat menggunakan sebagian fungsi atau fallback browser.
- Tidak ada janji dukungan TLS, JavaScript modern atau autentikasi Google penuh pada seluruh perangkat API 21.

## Verifikasi

CI wajib menjalankan build, dependency resolution, `testDebugUnitTest`, `lintDebug` tanpa error NewApi dan pemeriksaan merged manifest minSdk. Gate #2 mencakup API 21–23 aktual atau perangkat lawas yang tersedia, serta API 35.
