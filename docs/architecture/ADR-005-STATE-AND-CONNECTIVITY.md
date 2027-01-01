# ADR-005 — Local State, Productivity, Watchdog dan Privacy

Status: Ditetapkan untuk desain v1.0.0  
Referensi: FR-03.1..03.4, FR-04.1..04.4, AC-04..07

## 1. Model penyimpanan

Gunakan SharedPreferences `agy_remote_preferences_v1` dengan `MODE_PRIVATE` untuk konfigurasi ringan dan dokumen JSON kecil. Tidak ada database server, Room, sinkronisasi cloud, penyimpanan kredensial atau backup otomatis oleh aplikasi.

### Skema dan default

| Key | Tipe | Default / constraint |
|---|---|---|
| `schema_version` | Int | 1 |
| `theme_mode` | String | SYSTEM; SYSTEM, LIGHT, DARK |
| `text_zoom` | Int | 100; hanya 85, 100, 115, 130 |
| `pull_to_refresh` | Boolean | false |
| `immersive_mode` | Boolean | false |
| `keep_screen_on` | Boolean | false |
| `privacy_shield` | Boolean | false |
| `quick_pill_collapsed` | Boolean | true |
| `quick_pill_x_fraction` | Float | 1.0, clamp 0..1 |
| `quick_pill_y_fraction` | Float | 0.65, clamp 0..1 |
| `restore_last_bookmark` | Boolean | false |
| `last_bookmark_id` | String? | null, foreign reference lokal |
| `custom_snippets_json` | String | `[]` |
| `bookmarks_json` | String | `[]` |

Data model konseptual:

```text
Snippet(id: UUID, title: String, text: String, updatedAtEpochMs: Long)
Bookmark(id: UUID, title: String, url: String, createdAtEpochMs: Long)
Preferences.last_bookmark_id -> Bookmark.id (nullable)
```

- Preset snippet berasal dari resource aplikasi: Lanjutkan; Ringkas status saat ini; Jalankan test & laporkan hasil. Preset read-only; pengguna dapat membuat salinan kustom.
- Snippet kustom: maksimal 100 item, judul 1–80 karakter, isi 1–4.000 karakter setelah pemeriksaan whitespace. Maksimal ukuran JSON koleksi 512 KiB UTF-8.
- Bookmark: maksimal 100 item, judul 1–100 karakter dan URL maksimal 2.048 karakter. Maksimal ukuran JSON koleksi 256 KiB UTF-8.
- ID dihasilkan aplikasi, unik dan stabil. Deduplicate URL bookmark yang sudah dikanonisasi. Jangan gunakan judul sebagai primary key.
- Nilai `last_bookmark_id` yang tidak lagi valid dibersihkan; fallback ke HOME. Opsi restore tidak menyimpan URL terakhir secara otomatis.
- Format waktu memakai epoch millis, tidak untuk keputusan keamanan.
- Data preferences tidak terenkripsi oleh desain ini; MODE_PRIVATE bukan jaminan perlindungan terhadap perangkat yang telah dikompromikan. Edukasi pengguna agar tidak menyimpan password atau API key pada snippet.

## 2. Kontrak repository

```kotlin
interface LocalStateRepository {
    suspend fun loadSettings(): AppSettings
    suspend fun saveSettings(value: AppSettings): StoreResult
    suspend fun listSnippets(): List<Snippet>
    suspend fun saveSnippet(value: Snippet): StoreResult
    suspend fun deleteSnippet(id: String): StoreResult
    suspend fun listBookmarks(): List<Bookmark>
    suspend fun saveBookmark(value: Bookmark): StoreResult
    suspend fun deleteBookmark(id: String): StoreResult
    suspend fun clearAll(): StoreResult
}
```

`StoreResult` membedakan success, invalid input, limit reached, duplicate, missing item dan persistence failure. Repository memvalidasi input saat tulis dan baca. Gunakan `PreferenceStore` adapter agar codec, validation dan repository dapat diuji dengan fake in-memory pada JVM. Jika memakai API JSON Android, sediakan implementasi pengujian JVM yang nyata; jangan bergantung pada stub `android.jar`.

Semua perubahan koleksi melalui satu writer serial agar read-modify-write tidak menghilangkan perubahan paralel. Operasi disk dan parsing koleksi dilakukan di dispatcher I/O. Gunakan commit yang hasilnya diperiksa untuk perubahan yang memerlukan kepastian penyimpanan; jangan menjalankan commit sinkron di UI thread. Muat snapshot kecil yang dibutuhkan sebelum menampilkan konten sensitif.

Bila JSON rusak, jangan crash atau membocorkan payload. Pertahankan data asli sampai pengguna menyetujui perbaikan bila diperlukan, tampilkan pemberitahuan, abaikan record invalid secara aman dan gunakan default untuk field pilihan yang tidak valid. Versi schema yang lebih baru tidak boleh ditimpa secara destruktif oleh aplikasi lama.

### Evolusi skema lokal

Schema v1 belum mempunyai data produksi yang harus dimigrasikan. Perubahan berikutnya memerlukan migrasi incremental yang idempotent, validasi sebelum mengganti snapshot, penanganan kegagalan tanpa menghapus data lama dan test upgrade/downgrade. Jangan gunakan clear otomatis untuk menyelesaikan konflik schema.

## 3. Kebijakan session bookmark

- Hanya URL HTTPS host persis `antigravity.google.com` pada port default/443 dan rute remote yang dapat dibuktikan aman.
- Baseline menerima `/remote` serta child path `/remote/...` yang tervalidasi; verifikasi pola rute sebenarnya pada Gate #2 sebelum memperluas grammar.
- Jangan menyimpan URL Accounts, redirect, callback login, userinfo, query atau fragment yang tidak diketahui, token, signed URL, atau path ambigu. Jangan menghapus bagian URL secara diam-diam bila tindakan itu dapat mengubah tujuan sesi.
- Jika sesi produk menggunakan query atau hash routing, tambahkan parser dengan daftar field nonrahasia yang terverifikasi melalui ADR revisi. Sampai saat itu tombol Save dinonaktifkan untuk format tersebut dengan penjelasan.
- Validasi ulang ketika membuka bookmark, termasuk hasil deserialisasi preferences. Menghapus bookmark aktif tidak memutus dokumen WebView.

## 4. Quick controls dan window policy

- Quick pill menyimpan posisi sebagai fraksi area aman, bukan pixel mentah. Terapkan clamp setelah rotasi, perubahan ukuran dan keyboard.
- Fitur minimum: Back, Forward, Reload, Home, Immersive, Keep Screen On, Zoom, Snippets, Bookmarks dan Settings. Nonaktifkan aksi yang tidak relevan berdasarkan RemoteUiState.
- Clipboard hanya pada ketukan Copy. Tidak ada pengiriman prompt otomatis, pembacaan clipboard background atau penyisipan JS pada v1.
- Text zoom diterapkan dengan `WebSettings.textZoom` tanpa reload. Tidak mematikan pinch zoom pengguna yang dibutuhkan untuk aksesibilitas.
- `FLAG_KEEP_SCREEN_ON` dipasang pada Window saat setting aktif; lepaskan saat OFF. Tidak menggunakan WakeLock, permission WAKE_LOCK atau foreground service. Efeknya terbatas pada jendela yang terlihat.
- `FLAG_SECURE` diterapkan sebelum dokumen sensitif terlihat jika privacy shield tersimpan aktif. Gunakan juga pada window dialog/sheet terkait bila tidak diwariskan. Lepas ketika pengguna mematikannya. Verifikasi screenshot dan Recents di beberapa OS; perilaku OEM/OS lawas dapat berbeda.
- Immersive menggunakan WindowInsetsControllerCompat dengan cara keluar yang dapat ditemukan pengguna. Jangan menutupi IME atau status keamanan browser dengan overlay.

## 5. ConnectionWatchdog

### Implementasi lintas API

| SDK | Registrasi | Snapshot / validasi |
|---|---|---|
| 24–35 | `registerDefaultNetworkCallback` | activeNetwork dan NetworkCapabilities |
| 23 | `registerNetworkCallback` dengan INTERNET | evaluasi activeNetwork dan capabilities termasuk VALIDATED bila tersedia |
| 21–22 | `registerNetworkCallback` dan NetworkRequest | snapshot activeNetworkInfo/connected sebagai indikasi, bukan bukti server dapat dijangkau |

- Daftarkan tepat satu callback pada `onStart`; unregister pada `onStop` secara idempotent.
- `onAvailable`, `onLost`, `onCapabilitiesChanged` memicu evaluasi ulang jaringan aktif. Jangan menyatakan OFFLINE hanya karena salah satu dari beberapa network hilang.
- Hindari pekerjaan blocking di callback. Serialisasi update dan kirim state ke main thread; abaikan callback dari generasi registrasi yang sudah berhenti.
- Debounce perubahan selama 750 ms untuk meredam perpindahan Wi-Fi/seluler. Jangan mengandalkan callback pertama untuk initial state.
- INTERNET tanpa validasi pada SDK yang menyediakan VALIDATED berarti UNKNOWN atau limited, bukan bukti koneksi remote siap. Pada API 21–22 status adalah estimasi.
- Tidak melakukan ping berkala ke server Google atau endpoint probe buatan aplikasi.

### State reducer

| PageState / network | Perilaku UI | Navigasi |
|---|---|---|
| READY + OFFLINE | Banner offline, dokumen dipertahankan | Tidak ada |
| READY + ONLINE setelah offline | Banner koneksi kembali, aksi Reconnect | Tidak ada tanpa user |
| LOADING + OFFLINE | Indikator dan banner; tunggu hasil main-frame | Tidak ada reload loop |
| MAIN_FRAME_ERROR | Overlay native dan Retry | Retry GET aman atas aksi user |
| READY + subresource error | Tidak mengganti dokumen | Tidak ada |
| RENDERER_LOST | Recovery native | Buat engine baru hanya setelah aksi pemulihan |
| UNKNOWN | Status terbatas bila relevan | Tidak ada |

Pilihan produk untuk v1 adalah **1-tap reconnect**, bukan auto-reload. Situs tetap boleh menjalankan mekanisme reconnection miliknya. Aplikasi tidak mengetahui apakah transaksi remote yang belum selesai telah diproses server.

## 6. Clear Cache versus Reset

| Data | Clear Cache | Clear All Data & Logout |
|---|---|---|
| Cache WebView | `clearCache(true)` | Hapus |
| Cookie WebView | Pertahankan | `removeAllCookies` + tunggu callback + flush |
| WebStorage | Pertahankan | `WebStorage.deleteAllData()` |
| History dan form state aktif | Pertahankan | Buang history dan instance lama |
| Snippet dan bookmark lokal | Pertahankan | Hapus setelah konfirmasi eksplisit |
| Settings | Pertahankan | Reset ke default |
| File hasil download milik user | Pertahankan | Tidak menghapus file eksternal milik user |
| Login browser eksternal | Tidak berubah | Tidak berubah |

Sebelum reset, dialog menjelaskan hilangnya snippet, bookmark dan sesi lokal. Hentikan navigasi, jadwal flush, callback chooser, dan operasi persistence lama. Gunakan generation guard agar writer lama tidak mengembalikan data sesudah clear. Pembersihan cookie bersifat asynchronous; jangan membuka halaman remote baru sebelum callback tahapan yang relevan selesai.

WebStorage API lama tidak menjamin penghapusan lengkap setiap store Chromium modern. Untuk **Clear All Data** yang benar-benar menyeluruh gunakan `ActivityManager.clearApplicationUserData()` (API 19+) setelah konfirmasi yang jelas, dengan konsekuensi proses aplikasi dapat dihentikan dan pengguna membuka ulang aplikasi. Operasi ini dipilih sebagai jalur reset penuh bila pembersihan profil WebView tidak dapat dijamin dengan API granular. Jangan menghapus direktori internal Chromium secara manual. Tampilkan kegagalan bila reset ditolak sistem, bukan pesan sukses palsu. Reset lokal tidak mencabut sesi browser atau akun Google pada server.

## 7. Pengujian minimum

JVM: round-trip JSON; Unicode; nilai invalid; koleksi oversized; ID duplikat; JSON rusak; orphan bookmark; URL tidak tepercaya; zoom tidak dikenal; clear settings; persistence failure; callback network berurutan; transisi offline dan reconnect tanpa reload; serta hasil subresource error tidak menimpa READY.

Instrumentasi/perangkat: relaunch dengan Privacy Shield, rotasi saat sheet aktif, upload cancel, toggle window flags, clipboard, konektivitas multi-network, serta perbedaan Clear Cache dan reset penuh.

## Trade-off

SharedPreferences dan JSON sederhana serta kompatibel API 21 tetapi tidak cocok untuk koleksi besar atau transaksi kompleks. Batas ukuran dan satu writer mengurangi risiko. Jika kebutuhan berkembang menjadi pencarian skala besar atau banyak penulis, evaluasi Room dengan ADR migrasi tersendiri.
