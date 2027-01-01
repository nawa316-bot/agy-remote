# ADR-002 — WebView Lifecycle, Anti-Reload dan Recovery

Status: Ditetapkan untuk desain v1.0.0  
Referensi: FR-02.1..02.4, AC-03..04, AC-06, EC-02, EC-06

## Konteks

Sesi remote dapat memiliki DOM aktif, input yang belum dikirim, WebSocket/SSE, dan state JavaScript yang tidak dapat direkonstruksi oleh `WebView.saveState`. Reload otomatis akibat rotasi atau koneksi yang berubah berisiko membuang pekerjaan pengguna.

## Keputusan

### 1. Invariant lifecycle

- Satu instance WebView untuk setiap Activity hidup, kecuali renderer gagal atau pengguna meminta reset penuh.
- Deklarasikan `android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|smallestScreenSize"` pada MainActivity. Tambahkan `keyboard` hanya jika pengujian konfigurasi keyboard fisik membuktikan kebutuhan; dokumentasikan perubahan kontrak.
- Gunakan penanganan resize/IME dengan WindowInsetsCompat dan `adjustResize` bila sesuai. Jangan memanggil `recreate`, `reload`, `loadUrl` atau mengganti WebView saat `onConfigurationChanged`, perubahan ukuran, focus, atau event keyboard.
- `onConfigurationChanged` memanggil `super`, menutup sheet aktif secara aman, menerapkan ulang insets, dan mengoreksi posisi quick pill agar tetap di area terlihat. Dokumen utama tidak diganti.
- Pergantian tema native tidak boleh diam-diam memutus sesi. Terapkan token native tanpa restart bila memungkinkan; bila mode DayNight memerlukan recreation, sampaikan ke pengguna dan terapkan pada pembukaan berikutnya atau setelah konfirmasi eksplisit.

### 2. Urutan startup

```text
CREATE
  -> siapkan splash dan shell native
  -> baca setting lokal / pasang Privacy Shield sebelum konten sensitif
  -> periksa provider dan buat WebView
  -> terapkan hardening, cookie policy, clients dan listener sekali
  -> restore state yang layak bila tersedia
  -> bila restore gagal/tidak ada, muat bookmark pilihan yang tervalidasi
     atau HOME persis satu kali
  -> LOADING -> READY atau MAIN_FRAME_ERROR
```

`HOME = https://antigravity.google.com/remote`. Jangan mengeksekusi `loadUrl(HOME)` setelah restore berhasil. Pisahkan `initialNavigationDispatched` dari progress agar callback lifecycle tidak menghasilkan navigasi ganda.

### 3. State yang dapat dipulihkan

| Kejadian | Strategi | Batas jaminan |
|---|---|---|
| Rotasi, keyboard, resize | WebView tetap hidup | Tidak ada reload oleh aplikasi |
| Masuk background sementara | `onPause`/`onResume` pada WebView yang sama | Situs/OS tetap dapat menutup koneksi |
| Activity recreation tak terhindarkan | Gunakan `saveState`/`restoreState` secara terbatas untuk histori remote aman | Bukan snapshot JS atau koneksi |
| Process death | Restore yang layak atau HOME/bookmark aman | Sesi real-time tidak dijamin bertahan |
| Renderer termination | Buang instance rusak, tampilkan recovery native | Tidak replay perintah |
| Reset eksplisit | Bersihkan data sesuai ADR-005, buat konteks web baru | Tindakan destruktif dengan konfirmasi |

Jangan menyimpan Bundle WebView dalam SharedPreferences, file JSON, database atau log. Hindari penyimpanan histori yang mengandung halaman OAuth, query sensitif atau URL di luar kebijakan bookmark. Jika keamanan atau ukuran state tidak dapat dipastikan, lewati saveState dan gunakan fallback aman. Jangan menambahkan isi DOM, input formulir, atau kredensial ke saved state. Batasi state tambahan Activity agar tidak menimbulkan TransactionTooLargeException.

### 4. Lifecycle callbacks

| Callback | Tanggung jawab | Larangan |
|---|---|---|
| `onCreate` | Inisialisasi satu kali dan restore | Memuat halaman dua kali |
| `onStart` | Daftar watchdog satu kali | Mendaftarkan callback duplikat |
| `onResume` | Resume WebView, refresh native state | Auto-reload atau memaksakan status login |
| `onPause` | Pause WebView dan jadwalkan flush cookie | Destroy WebView |
| `onStop` | Lepas watchdog, request flush terkoordinasi | Clear cache/history/cookies |
| `onSaveInstanceState` | State UI minimum dan history aman jika layak | Menyimpan payload sensitif |
| `onDestroy` | Cancel chooser, detach callbacks dan parent, destroy WebView | Menyimpan referensi Activity lama |

`pauseTimers` dan `resumeTimers` tidak digunakan karena dampaknya global pada WebView satu proses. Tidak ada background polling, foreground service, media session, screen wake lock maupun CPU wake lock.

### 5. Back navigation

Gunakan `OnBackPressedDispatcher` untuk Android 21–35. Urutan konsumsi:

1. Dialog atau file chooser native milik sistem menyelesaikan interaksinya sendiri.
2. Tutup bottom sheet/dialog native yang aktif.
3. Keluar dari custom fullscreen view bila sedang aktif.
4. Jika history WebView tersedia dan tujuan memenuhi kebijakan navigasi, kembali satu langkah.
5. Di root, tampilkan pesan tekan Back sekali lagi untuk keluar. Tekanan kedua dalam 2.000 ms menggunakan `SystemClock.elapsedRealtime()` menyelesaikan Activity.

Reset timer exit saat navigasi, sheet dibuka, atau Activity kehilangan foreground. Tombol Back pada quick bar tidak boleh keluar paksa dari aplikasi.

### 6. Page state dan error isolation

- `onPageStarted`: naikkan ID navigasi lokal, state LOADING, progress terlihat; jangan menghapus dokumen sehat hanya karena status jaringan berubah.
- `onProgressChanged`: clamp 0..100; sembunyikan indikator setelah dokumen utama selesai atau gagal.
- `onPageFinished` bukan bukti autentikasi berhasil. Jangan menimpa status error untuk navigasi yang sama hanya karena callback finished juga dipanggil.
- API 23+: proses error dokumen hanya bila `request.isForMainFrame`. Error subresource/favicons tidak mengubah state halaman.
- API 21–22: tangani callback legacy sebagai error navigasi utama, cocokkan dengan navigasi aktif dan abaikan callback usang.
- HTTP error dokumen utama diklasifikasikan. Jangan menyamakan 401/403 dengan offline; tampilkan opsi browser/login sesuai konteks. Hindari retry otomatis 429 dan 5xx.
- SSL error selalu cancel dan tampilkan pesan gangguan koneksi aman; tidak ada tombol lanjut dengan mengabaikan sertifikat.
- Overlay native menutupi error utama yang mentah; jangan membuat halaman error `data:` atau menambah entri histori palsu.
- Retry eksplisit memakai tujuan GET remote yang tervalidasi; form resubmission default tidak dikirim ulang.
- API 26+: `onRenderProcessGone` melepas WebView yang rusak dari parent, menghentikan akses ke instance tersebut, membersihkan resource dan menampilkan opsi pemulihan. Return handled hanya setelah penanganan aman. Tidak ada retry loop.

### 7. Gestures dan performa

Default pull-to-refresh OFF. Jika diaktifkan, izinkan hanya saat `scrollY == 0`, `!canScrollVertically(-1)`, tidak ada overlay/sheet, tidak ada gesture horizontal atau multi-touch, dan tidak sedang memuat. Karena native tidak mengetahui semua nested scroller SPA, bila konflik tetap terjadi gunakan tombol Reload eksplisit sebagai fallback; jangan memasang JS untuk mengambil alih seluruh scroll.

Gunakan pergerakan quick pill hanya dari handle miliknya, batasi posisi terhadap safe insets dan hindari layout berat pada setiap frame. Tidak ada polling DOM atau loop JavaScript native. Target kelancaran diverifikasi melalui pengukuran frame pada perangkat, bukan asumsi hardware acceleration.

## Trade-off

Menangani configChanges secara manual meningkatkan tanggung jawab penyesuaian layout, tetapi mempertahankan WebView hidup. Pemulihan proses sengaja konservatif demi keamanan dan menghindari replay aksi remote. Tidak ada jaminan WebSocket/SSE bertahan setelah process death atau pembatasan background Android.

## Verifikasi

SM-04: rotasi minimal lima kali, buka/tutup IME, resize dan Back saat sheet aktif. Buktikan identitas WebView tetap dan tidak ada navigasi top-level baru yang dipicu aplikasi. Uji process death terpisah dari rotasi; hasil yang valid adalah pemulihan aman, bukan jaminan state JS utuh.
