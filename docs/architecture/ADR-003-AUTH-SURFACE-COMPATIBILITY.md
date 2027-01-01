# ADR-003 — User-Agent, Cookies, OAuth dan Surface Compatibility Impact Matrix

Status: Ditetapkan untuk desain; kompatibilitas layanan menunggu Gate #2  
Referensi: FR-01.1..01.3, EC-04, R-01

## Konteks

Antigravity Remote dan Google Accounts adalah layanan pihak ketiga. Server dapat menentukan tampilan, mengaktifkan fitur, atau menolak autentikasi berdasarkan User-Agent, Client Hints, kebijakan cookie, dan kemampuan provider. Static tests tidak dapat membuktikan bahwa server melayani alur yang sama pada semua perangkat.

## Keputusan 1 — Identitas browser yang jujur

Gunakan User-Agent bawaan Android System WebView pada perangkat. Jangan mengganti kelas Mobile/Desktop, versi Chromium, platform OS, Client Hints, Origin atau Referer secara manual. Jangan memodifikasi token identitas WebView untuk menghindari kebijakan autentikasi layanan.

Prinsip sanitasi UA adalah tidak menambahkan token aplikasi, identitas perangkat atau header buatan yang tidak diperlukan. Pada proyek ini, mempertahankan identifikasi embedded yang sebenarnya lebih penting daripada pola penghapusan token UA pada wrapper lain. Tidak ada bukti bahwa Antigravity membutuhkan Desktop UA. Perubahan kelas UA harus melalui ADR baru dan uji seluruh surface.

## Keputusan 2 — Cookie policy

- `CookieManager.getInstance().setAcceptCookie(true)`.
- `setAcceptThirdPartyCookies(remoteWebView, true)` sesuai FR-01.2, hanya untuk instance yang diperlukan. Dokumentasikan trade-off privasi; hindari WebView tambahan dan navigasi pihak ketiga tanpa batas.
- `CookieManager.flush()` diminta secara terkoordinasi setelah transisi dokumen tepercaya yang selesai, berkala selama foreground aktif, pada `onPause` dan `onStop`. Interval awal 60 detik, coalesce permintaan berdekatan.
- Flush dapat memblokir I/O; gunakan satu jalur kerja serial yang tidak menahan rendering. Batalkan pekerjaan terjadwal ketika aplikasi berhenti. Operasi penghapusan cookie harus dikoordinasikan terhadap antrean flush.
- Jangan menyalin cookie ke preferences, log, clipboard, header download, browser eksternal atau aplikasi lain.
- Clear Cache bukan logout. Cookie kedaluwarsa, session-only, SameSite, partitioning dan kebijakan server tetap berlaku; flush tidak menjamin login permanen.

## Keputusan 3 — OAuth dan fallback resmi

WebView membuka beranda produk. Navigasi Google yang secara resmi didukung dapat berlangsung dalam alur web yang tersedia. Ketika layanan memerlukan browser sistem atau menolak embedded user agent, tampilkan CTA **Buka Login di Browser** menggunakan Custom Tabs, lalu fallback ACTION_VIEW apabila tersedia.

1. Buka beranda publik `https://antigravity.google.com/remote` di browser agar situs mengelola alur login resminya.
2. Tidak membangun URL OAuth sendiri, menyalin URL callback, membaca token, menyimpan kredensial, atau memodifikasi challenge keamanan.
3. Jangan memuat halaman browser login di WebView tersembunyi. Jangan mengotomatisasi klik, CAPTCHA atau verifikasi.
4. Custom Tabs menggunakan penyimpanan browser, bukan cookie jar Android WebView. Selesainya login browser **tidak membuktikan** WebView turut login.
5. Saat kembali, pertahankan instance WebView. Tawarkan aksi eksplisit Coba Lagi atau Lanjutkan di Browser. Jangan menjalankan reload otomatis atas sesi aktif.
6. Jika tidak ada integrasi resmi untuk mengembalikan sesi, pengguna dapat menyelesaikan pekerjaan remote melalui browser. Jangan mengklaim perpindahan sesi lintas browser telah tersedia.
7. Callback native masa depan hanya boleh hadir dengan dukungan resmi penyedia, kontrak redirect terverifikasi dan ADR tersendiri.

CTA browser harus tersedia tanpa memerlukan scraping DOM atau pembacaan pesan privat halaman. Semua dialog autentikasi/verifikasi terisolasi dari polish CSS, injeksi JS, clipboard otomatis dan overlay yang meniru UI login.

## Surface Compatibility Impact Matrix

Baseline berikut adalah keputusan desain dan hipotesis yang harus diverifikasi, **bukan hasil pengujian live**.

| Surface | Origin / consumer | Dampak UA dan Client Hints | Cookie / autentikasi | Kebijakan dan bukti Gate #2 |
|---|---|---|---|---|
| S01 Beranda remote | `antigravity.google.com/remote` | Rendering responsif bergantung provider | First-party cookie | UA bawaan; halaman dan kontrol tampil, SM-02 |
| S02 Dashboard dan daftar sesi | `antigravity.google.com` | Perbedaan mobile layout dapat menyembunyikan kontrol | Sesi Google yang sah | Tidak menyembunyikan DOM; pilih sesi uji, SM-02 |
| S03 Remote aktif dan perintah | HTTPS/WSS layanan yang ditentukan situs | Engine lawas dapat kehilangan API web modern | Konteks origin dan cookie browser | Tidak mem-proxy atau mengganti header; uji aksi aman dan pembaruan status, SM-02 |
| S04 Realtime WebSocket/SSE | Transport bawaan Chromium | Bergantung provider, TLS, jaringan | Kredensial dikelola situs | Tidak mengintersep stream; uji putus/sambung, SM-07 |
| S05 Google sign-in | `accounts.google.com` | Embedded UA dapat ditolak | Profil browser dan WebView terpisah | Hormati penolakan, CTA browser resmi, SM-03 |
| S06 Consent, verification, MFA | Google Accounts dan resource resmi | Challenge dapat berbeda per provider | SameSite dan cookie pihak ketiga | Tanpa manipulasi, overlay atau autofill aplikasi; SM-03 |
| S07 Return dari browser | Browser eksternal ke Activity | Browser memiliki identitas sendiri | Tidak ada asumsi sinkronisasi cookie | Activity tetap hidup; status ditentukan situs, SM-03 |
| S08 Asset dan API Google | Subdomain `googleapis.com`, `gstatic.com`, Google | Negosiasi format resource dapat berbeda | Kebijakan browser berlaku | Jangan memblokir SDK integritas atau menganggap asset sebagai bookmark, SM-02 |
| S09 Upload/download | File chooser, DownloadManager, browser | Dukungan fitur tergantung provider | Tidak meneruskan cookie secara manual | Upload eksplisit; unduhan terbatas dan fallback, SM-09 |
| S10 Snippet / clipboard / zoom | Native dan halaman remote | Text zoom dapat mengubah layout | Tidak memerlukan cookie | Copy atas tindakan user, zoom 85–130%, SM-05..06 |
| S11 Bookmark dan relaunch | URL remote tervalidasi | Rendering mengikuti kondisi provider saat ini | Login dapat kedaluwarsa | Validasi ulang; jangan menyimpan callback auth, SM-06 |
| S12 Logout dan cache | WebView profile aplikasi | Tidak tergantung spoofing header | Cache, cookie dan storage berbeda | Clear Cache tidak membersihkan cookie, reset lokal lengkap, SM-08 |

## Browser hygiene guardrails

Pisahkan keputusan navigasi top-level, kemampuan resource web, dan tindakan native. Tidak ada telemetry blocklist, network filter atau modifikasi header pada v1. Jika filter kelak diperlukan, host security/integrity harus dinilai terpisah dari telemetry dan dibuktikan tidak merusak semua surface autentikasi. Tidak boleh menerapkan aturan substring URL global.

## Alternatif dan trade-off

- Desktop spoofing tidak dipilih karena dapat merusak layout dan melanggar asumsi penyedia login.
- Browser eksternal sepenuhnya menawarkan kompatibilitas auth yang lebih baik tetapi tidak menyediakan seluruh fitur native yang terintegrasi. Dipertahankan sebagai fallback aman.
- Third-party cookies meningkatkan kemungkinan kompatibilitas dengan konten lintas origin tetapi memperbesar dampak privasi. Kebijakan ini mengikuti PRD dan wajib ditinjau kembali bila navigasi atau profil WebView diperluas.

## Acceptance dan perubahan

Setiap perubahan UA, Client Hints, cookie policy, redirect handling atau injeksi web wajib memperbarui matriks ini dan mengulangi SM-02, SM-03, SM-07 serta SM-09. Jika login embedded ditolak dan pengguna tidak bisa menjalankan fungsi inti secara native, laporkan sebagai keterbatasan produk kepada PM; fallback browser tidak boleh dicatat sebagai keberhasilan login embedded.
