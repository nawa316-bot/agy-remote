# ADR-004 — WebView Security Boundary, Navigasi dan File I/O

Status: Ditetapkan untuk desain v1.0.0; audit implementasi T-05 wajib  
Referensi: AC-02, AC-08, EC-03, EC-04, EC-05, PRD §6

## 1. Batas kepercayaan

Konten halaman, redirect, URL bookmark, hasil file picker, metadata download dan nilai storage dianggap input eksternal. Origin Google tidak otomatis memberi hak memanggil kemampuan native. Tidak ada API aplikasi untuk mengakses akun atau sesi Google.

## 2. WebSettings baseline

| Setting | Nilai |
|---|---|
| `javaScriptEnabled` | true, diperlukan aplikasi web |
| `domStorageEnabled` | true |
| `allowFileAccess` | false |
| `allowContentAccess` | true sesuai AC-08, dengan pembatasan di bawah |
| `allowFileAccessFromFileURLs` | false |
| `allowUniversalAccessFromFileURLs` | false |
| `mixedContentMode` | `MIXED_CONTENT_NEVER_ALLOW` |
| `savePassword` | false untuk kompatibilitas API relevan |
| `javaScriptCanOpenWindowsAutomatically` | false |
| `setSupportMultipleWindows` | false pada baseline |
| `cacheMode` | `LOAD_DEFAULT` |
| `mediaPlaybackRequiresUserGesture` | true |
| `textZoom` | preset tervalidasi, default 100 |
| Web contents debugging | debug build saja; false di release |

`allowContentAccess` adalah setting WebView global, bukan mekanisme izin per-file. Karena PRD memintanya aktif, larang navigasi `content:` dari halaman, batasi URI picker pada hasil interaksi eksplisit, jangan berikan akses direktori luas, jangan ekspor content provider privat dan audit perilaku pada provider aktual. Jika cakupan akses tidak dapat dibuktikan aman, Security mengajukan penyempitan setting dan pengujian ulang chooser.

Manifest menetapkan `android:usesCleartextTraffic="false"`, `android:allowBackup="false"` dan aturan network security untuk API yang mendukungnya. API 21–22 tetap memerlukan kebijakan URL dan mixed-content runtime karena pengaturan manifest modern tidak cukup. Tidak ada custom TrustManager, trust-all TLS atau certificate pinning terhadap infrastruktur pihak ketiga tanpa dukungan resmi.

Gunakan Safe Browsing bawaan bila tersedia; fitur AndroidX tambahan harus capability-guarded. Jangan menonaktifkan proteksi provider. `onReceivedSslError` selalu memanggil cancel.

## 3. NavigationPolicy

Satu validator pure Kotlin menjadi sumber kebenaran untuk navigasi aplikatif, bookmark, tombol Home, retry, dan penilaian URL download. Gunakan parser URI terstruktur yang menolak format ambigu; jangan menggunakan `contains` terhadap string URL atau suffix tanpa batas label.

```kotlin
enum class NavigationDecision {
    ALLOW_REMOTE,
    ALLOW_GOOGLE_WEB,
    OPEN_EXTERNAL,
    BLOCK
}
```

### Kebijakan URL

1. Tolak input kosong, tidak absolut, host tidak dapat diparse, userinfo, karakter kontrol, backslash, authority ambigu, host non-ASCII yang tidak tervalidasi dan port nonstandar untuk origin Google tepercaya.
2. Normalisasi scheme dan host dengan `Locale.ROOT`. Host internal wajib HTTPS dan port default atau 443.
3. Host remote tepercaya persis `antigravity.google.com`; host auth utama persis `accounts.google.com`.
4. Subdomain resmi `*.google.com`, `*.googleapis.com`, `*.gstatic.com` dikenali menggunakan batas label DNS, bukan substring. Contoh aturan host: `host.endsWith(".google.com")`. Apex tambahan di luar daftar tidak otomatis dipercaya.
5. Allowlist luas untuk kompatibilitas alur Google tidak memberikan izin bookmark, kemampuan file native, JS bridge atau trust pada URL arbitrary. Host resource tidak menjadi tujuan Home dan tidak terpilih sebagai URL pemulihan.
6. HTTPS eksternal sah dibuka di Custom Tabs atau browser atas navigasi pengguna yang jelas. HTTP eksternal hanya boleh dialihkan ke browser eksternal setelah konfirmasi; HTTP pada domain Google tepercaya diblokir. Tidak memuat HTTP di WebView.
7. Tolak `javascript:`, `file:`, `content:`, `intent:`, `data:`, `blob:` dan skema tidak dikenal sebagai navigasi top-level dari input eksternal. Resource internal yang diperlukan halaman tidak diperlakukan sebagai permintaan membuka aplikasi eksternal.
8. Tidak meneruskan Intent arbitrary dari halaman, intent extras, paket aplikasi, referrer atau query sensitif hasil alur auth. Tangani browser tidak tersedia dengan pesan native.
9. Pada overload request modern, bedakan main-frame dari iframe. Jangan meluncurkan aplikasi browser dari subresource atau iframe. Pada overload legacy tanpa atribut main-frame/gesture, gunakan kebijakan konservatif dan konfirmasi aksi eksternal.
10. `shouldOverrideUrlLoading` mengembalikan false untuk navigasi internal yang diizinkan tanpa memanggil `loadUrl` ulang; true ketika diblokir atau ditangani eksternal.

`shouldOverrideUrlLoading` bukan firewall lengkap: tidak mencakup semua navigasi POST, subresource atau navigasi yang dimulai aplikasi. Validasi sebelum setiap pemanggilan `loadUrl` milik aplikasi dan periksa kembali origin dokumen utama pada lifecycle navigasi. Jika origin tidak sah terdeteksi, hentikan navigasi dan tampilkan UI native aman. Jangan menjanjikan isolasi jaringan tingkat proxy. Tidak ada `shouldInterceptRequest` yang mengubah response atau menyuntikkan kredensial.

### Matriks unit test minimum

| Input | Hasil |
|---|---|
| `https://antigravity.google.com/remote` | ALLOW_REMOTE |
| `https://accounts.google.com/` | ALLOW_GOOGLE_WEB |
| `https://www.gstatic.com/` | ALLOW_GOOGLE_WEB, bukan bookmark |
| `https://example.org/` | OPEN_EXTERNAL |
| `https://antigravity.google.com.example.org/` | Tidak pernah internal |
| `https://example.org/?next=accounts.google.com` | Tidak pernah internal |
| `https://accounts.google.com@example.org/` | BLOCK |
| `http://antigravity.google.com/remote` | BLOCK |
| `https://antigravity.google.com:8443/remote` | BLOCK |
| `file:///`, `javascript:`, `content:`, `intent:` | BLOCK |
| URL malformed / whitespace kontrol | BLOCK |

Tambahkan uji uppercase host, domain kosong, port tidak valid, input encoded yang tidak valid, dan history/bookmark yang dimodifikasi.

## 4. JS, dialog dan permission

- Tidak menggunakan `addJavascriptInterface`, `@JavascriptInterface`, DOM scraper, JS eval untuk input snippet, atau hook request jaringan.
- Gunakan ClipboardManager hanya saat aksi Copy eksplisit. Jangan membaca clipboard otomatis. Untuk API 33+, tandai clipboard sebagai sensitif bila sesuai konten dan hindari notifikasi duplikat.
- Dialog alert/confirm/prompt menggunakan UI jelas dengan identitas origin, dapat dibatalkan dan menyelesaikan JsResult tepat satu kali. Jangan mereplikasi form login Google.
- Permission kamera, mikrofon, geolokasi, MIDI dan resource WebChromeClient lainnya default deny. Permintaan fitur baru memerlukan origin guard, persetujuan user dan Android runtime permission yang relevan. Jangan mengabulkan `request.resources` secara massal.
- Popup window tidak membuat WebView baru tanpa validasi. Bila situs membutuhkan alur tambahan, tawarkan browser resmi.

## 5. Upload — FileChooserCoordinator

1. `RemoteChromeClient.onShowFileChooser` memeriksa konteks dokumen utama yang sah, foreground Activity, dan interaksi user.
2. Satu callback aktif. Permintaan baru menyelesaikan callback lama dengan null sebelum mengganti referensi.
3. Gunakan Activity Result API dan Storage Access Framework (`ACTION_OPEN_DOCUMENT` / `CATEGORY_OPENABLE`) dengan MIME type yang tervalidasi. Multiple selection hanya bila diminta.
4. Jangan meminta storage permission luas, memetakan real filesystem path, atau memberikan akses ke URI buatan aplikasi tanpa kebutuhan.
5. Validasi hasil `content://` yang dapat dibaca melalui grant picker; tolak URI file privat aplikasi, sumber tidak valid, hasil tanpa akses, dan tipe yang tidak sesuai. Batasi jumlah pilihan dan tampilkan pesan bila tidak didukung.
6. Callback `ValueCallback<Array<Uri>>` diselesaikan tepat satu kali: array URI yang diterima saat sukses atau null saat cancel, deny, exception, Activity dihancurkan, hasil usang atau picker tidak tersedia.
7. Bersihkan referensi callback setelah selesai. Jangan menyimpan URI atau grant permanen untuk upload sementara. Uji cancel lalu pilih ulang.

## 6. Download — DownloadCoordinator

- DownloadListener hanya menerima konteks halaman remote tepercaya, aksi pengguna eksplisit dan URL HTTPS yang tervalidasi. Minta persetujuan bila tujuan tidak jelas.
- Gunakan DownloadManager untuk file yang dapat diunduh langsung dan aman tanpa mengekspor kredensial. Jangan menyalin Cookie, Authorization, token atau header autentikasi dari WebView ke DownloadManager.
- DownloadManager memiliki stack HTTP dan redirect sendiri; jangan menganggap validasi awal menjamin seluruh redirect tepercaya. Jika unduhan membutuhkan sesi browser atau tidak dapat dipastikan aman, arahkan pengguna ke alur download resmi di browser.
- Nama file dari Content-Disposition tidak dipercaya. Ambil nama dasar, hilangkan separator/path traversal, karakter kontrol, panjang berlebihan dan benturan nama. Jangan menjalankan atau membuka APK otomatis.
- Gunakan lokasi app-specific untuk kompatibilitas API 21+ tanpa izin storage luas. Ekspor ke lokasi pengguna hanya melalui SAF/fitur share yang disetujui dengan grant sementara. Jangan mengklaim file app-specific otomatis tersedia di folder Downloads publik.
- `blob:`/`data:` dan download yang bergantung pada JS bukan unduhan langsung DownloadManager. Tampilkan keterbatasan dan opsi browser, bukan injeksi kode atau pemindahan sesi.
- Error unduhan tidak mengganti halaman remote yang sedang aktif.

## 7. Risiko dan trade-off

Aktivasi JavaScript, DOM storage, third-party cookies dan content access dibutuhkan oleh PRD tetapi meningkatkan permukaan risiko. Pembatasan navigasi, ketiadaan bridge, scoped picker, release debugging OFF dan perlindungan data lokal merupakan kontrol kompensasi. Provider Android lama mungkin tidak menyediakan seluruh proteksi modern. SM-01, SM-03 dan SM-09 wajib menguji batas aktual.

## 8. Security acceptance

T-05 memeriksa manifest final, origin validator, overload API lama dan baru, SSL handling, browser fallback, upload cancellation, download destinations, redaksi log, dan tidak adanya credential/session export. Tidak ada approval bila ditemukan secret hardcoded, trust-all TLS, callback chooser menggantung atau tindakan native yang dapat dipicu bebas oleh halaman tidak tepercaya.
