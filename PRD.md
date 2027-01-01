# Product Requirements Document (PRD) — AGY Remote (`agy-remote`)

**Versi:** 1.0.0  
**Proyek:** `agy-remote` (`proj-41e685d5`)  
**Status:** Draft — Menunggu Human Approval Gate #1  
**Target Platform:** Android Native (Kotlin), Minimum Android 5.0 Lollipop (API 21) – Android 15 (API 35)

---

## 1. Ringkasan Eksekutif & Tujuan Produk

**AGY Remote (`agy-remote`)** adalah aplikasi Android native ringan yang membungkus dan mengoptimalkan layanan web remote control **Antigravity Remote** (`https://antigravity.google.com/remote`) agar dapat dijalankan dengan mulus (*smooth*), responsif, dan nyaman di perangkat Android mulai dari **Android 5.0 Lollipop (API 21)** hingga versi Android terbaru.

Selain memastikan seluruh fungsi remote control web berjalan penuh (termasuk autentikasi, sesi real-time, upload/download file, clipboard, dan navigasi tanpa kehilangan sesi saat rotasi layar), aplikasi ini menambahkan fitur produktivitas native yang dirancang khusus untuk mengendalikan sesi Antigravity dari layar perangkat mobile.

### Tujuan Utama
1. **Kompatibilitas Luas (API 21+):** Berjalan stabil di Android 5.0 Lollipop (API 21) hingga Android 15 (API 35) dengan *runtime API guards* dan *graceful degradation*.
2. **Pengalaman Smooth & Anti-Putus:** Transisi cepat, akselerasi perangkat keras (*hardware acceleration*), *native splash screen*, tanpa reload saat rotasi layar/keyboard muncul, dan penanganan jaringan offline/reconnect yang mulus.
3. **Fungsi Remote Control Utuh:** Mendukung seluruh kapabilitas web modern `https://antigravity.google.com/remote` (JS, DOM Storage, Cookies, WebSocket/SSE, File Upload/Download, Clipboard).
4. **Fitur Produktivitas Native:** Menyediakan kontrol cepat yang tidak mengganggu ruang layar (Quick Control Bar, Prompt Snippets, Session Bookmarks, Keep Screen On, Text Zoom Preset, dan Privacy Shield).

---

## 2. Scope & Non-Goals

### In-Scope (v1.0.0)
- **Android Native App (`com.agy.remote`)** berbasis Kotlin, Gradle Kotlin DSL, Material Components (kompatibel API 21+), dan AndroidX WebKit.
- **Core Remote WebView Engine:**
  - Memuat `https://antigravity.google.com/remote` sebagai beranda utama.
  - Dukungan penuh JavaScript, DOM Storage (`localStorage`/`sessionStorage`), Cookies (termasuk persistensi `CookieManager.flush()`), WebSocket/SSE, dan media/clipboard.
  - Penanganan autentikasi Google (`accounts.google.com` & domain Google sah) dengan opsi fallback Chrome Custom Tabs bila diperlukan.
  - Penanganan *File Upload* (`onShowFileChooser`) dan *File Download* (`DownloadListener` ke `DownloadManager`).
  - Persistensi state WebView saat perubahan konfigurasi (rotasi layar, keyboard, resize, split-screen).
- **Smooth UI/UX & Performance:**
  - Native Splash Screen (`androidx.core:core-splashscreen`) + indikator loading tipis (*top linear progress bar*).
  - Hardware acceleration aktif, CSS polish non-intrusif (opsional/toggleable), isolasi scroll/pull-to-refresh agar tidak bentrok dengan scroll internal halaman web.
  - Dukungan tema adaptif (System / Dark / Light) serta opsi mode layar penuh (*Immersive Mode*).
- **Fitur Tambahan Bernilai (Value-Added Features):**
  1. **Collapsible Quick Control Pill/Bar:** Tombol mengambang/bar ringkas yang dapat disembunyikan untuk akses cepat: Back, Forward, Reload, Home (`/remote`), Fullscreen/Immersive, Keep Screen On, Zoom Preset, Snippets, Bookmarks, dan Settings.
  2. **Prompt Snippets / Quick Commands:** Daftar perintah cepat lokal (default + tambah/edit/hapus oleh user) dengan aksi 1-tap *Copy to Clipboard* atau *Insert ke field aktif* (opsional).
  3. **Session Bookmarks:** Simpan & pindah cepat ke URL sesi remote tertentu di bawah `antigravity.google.com`.
  4. **Connection Watchdog & Auto-Reconnect Banner:** Deteksi status jaringan real-time (API 21–35), menampilkan banner non-blocking saat offline dan auto-reload/1-tap retry saat kembali online (tanpa menimpa sesi dengan halaman error mentah Chromium).
  5. **Keep Screen On Toggle:** Menjaga layar tetap menyala (`FLAG_KEEP_SCREEN_ON`) saat memantau tugas remote berjalan lama.
  6. **Privacy Shield (`FLAG_SECURE`) Toggle:** Melindungi isi sesi remote dari tampilan thumbnail di Android Recents dan screenshot tidak sengaja.
  7. **Native Settings Sheet:** Pengaturan zoom teks (85%–130%), Pull-to-Refresh (default OFF agar tidak mengganggu scroll web), Immersive Mode, Keep Screen On, Privacy Shield, Clear Cache (pertahankan login) vs Reset Session, serta diagnostik versi Android System WebView.
- **CI/CD & Quality Gates:**
  - Static Contract Test Suite (Python 3 stdlib `unittest`) + JVM Unit Tests + Android Lint + GitHub Actions (`build.yml` & `release.yml` dengan Version Parity Gate).

### Non-Goals (Di luar Scope v1.0.0)
- Tidak membangun backend server atau proxy pihak ketiga untuk `antigravity.google.com`.
- Tidak mengubah, memodifikasi paksa, atau melakukan *scraping* struktur DOM privat milik `antigravity.google.com/remote` (injeksi CSS/JS dibatasi hanya pada utilitas non-intrusif dan *opt-in*).
- Tidak menyediakan mekanisme bypass autentikasi, bypass keamanan, atau bypass CAPTCHA dalam bentuk apa pun.
- Tidak membangun versi iOS atau Desktop.
- Tidak menggunakan background foreground service permanen saat layar mati pada v1.0.0 (fokus v1.0.0 adalah foreground smooth control + `FLAG_KEEP_SCREEN_ON`).

---

## 3. Target Platform & Kompatibilitas

| Parameter | Spesifikasi |
| :--- | :--- |
| **Application ID** | `com.agy.remote` |
| **Minimum SDK** | **API 21 (Android 5.0 Lollipop)** |
| **Target SDK** | **API 35 (Android 15)** |
| **Compile SDK** | **API 35** |
| **Bahasa & Build** | Kotlin, Gradle Kotlin DSL (`build.gradle.kts`), JDK 17 |
| **Arsitektur UI** | Single-Activity (`MainActivity`) + ViewBinding + Material Components (API 21 safe) |
| **WebView Guard** | Pengecekan kapabilitas via `androidx.webkit:webkit` (`WebViewFeature.isFeatureSupported`) & deteksi versi System WebView dengan banner panduan update jika WebView Lollipop terlalu lawas. |

---

## 4. User Stories & Functional Requirements

### US-01: Akses & Kontrol Remote Penuh
> Sebagai pengguna, saya ingin membuka `https://antigravity.google.com/remote` langsung di aplikasi Android dan menjalankan seluruh fungsi remote control seperti di browser desktop/mobile tanpa kendala login atau fitur yang hilang.
- **FR-01.1:** Aplikasi membuka `https://antigravity.google.com/remote` secara otomatis saat peluncuran (atau URL bookmark terakhir jika diaktifkan).
- **FR-01.2:** WebView mengaktifkan JavaScript, DOM Storage, Cookies + Third-Party Cookies, serta *cookie flushing* berkala dan saat `onPause`/`onStop`.
- **FR-01.3:** Navigasi ke domain Google sah (`antigravity.google.com`, `accounts.google.com`, `*.google.com`, `*.googleapis.com`, `*.gstatic.com`) ditangani di dalam alur aplikasi; tautan eksternal di luar allowlist dibuka dengan aman di browser eksternal (`ACTION_VIEW` / Custom Tabs).
- **FR-01.4:** Mendukung dialog JS (`alert`, `confirm`, `prompt`), *file chooser* (`onShowFileChooser`), dan unduhan file (`DownloadListener`).

### US-02: Tampilan Smooth, Responsif & Anti-Reload
> Sebagai pengguna di perangkat Android (termasuk HP Lollipop lawas), saya ingin tampilan terasa mulus, tidak reload saat HP diputar, dan tombol Back bekerja secara natural.
- **FR-02.1:** `MainActivity` menangani `configChanges="orientation|screenSize|screenLayout|keyboardHidden|smallestScreenSize"` agar sesi remote tidak terputus saat rotasi atau buka/tutup keyboard.
- **FR-02.2:** Native Splash Screen tampil selama inisialisasi, diikuti *top progress bar* halus saat halaman memuat.
- **FR-02.3:** Hardware acceleration aktif pada level aplikasi/activity; animasi UI native berjalan ringan tanpa blocking main thread.
- **FR-02.4:** Navigasi Back Android (kompatibel API 21–35 via `OnBackPressedDispatcher`) menavigasi history WebView terlebih dahulu; jika sudah di root, meminta konfirmasi tekan sekali lagi (*double-back to exit*) agar sesi tidak tertutup tidak sengaja.

### US-03: Quick Control Bar & Produktivitas Remote
> Sebagai pengguna mobile, saya ingin kontrol cepat yang tidak memakan tempat untuk menyalin/mengirim prompt rutin, berpindah sesi, dan mengatur zoom layar.
- **FR-03.1:** *Quick Control Pill* mengambang (dapat digeser/diciutkan agar tidak menghalangi konten web) membuka bar aksi cepat (Home, Reload, Back/Forward, Snippets, Bookmarks, Fullscreen, Keep Screen On, Settings).
- **FR-03.2:** *Prompt Snippets Sheet* menyediakan preset perintah berguna (mis. `Lanjutkan`, `Ringkas status saat ini`, `Jalankan test & laporkan hasil`) plus CRUD snippet kustom yang tersimpan lokal (`SharedPreferences`/JSON) dengan 1-tap copy ke clipboard.
- **FR-03.3:** *Session Bookmarks Sheet* memungkinkan user menyimpan judul + URL sesi aktif saat ini, membuka kembali dengan 1 tap, atau menghapus bookmark.
- **FR-03.4:** Preset *Text Zoom* (85%, 100%, 115%, 130%) langsung diterapkan ke `WebSettings.textZoom` dan tersimpan secara persisten.

### US-04: Keandalan Koneksi, Layar & Privasi
> Sebagai pengguna yang memantau agent remote dalam durasi lama, saya ingin layar tetap menyala saat dibutuhkan, koneksi terpantau jelas saat sinyal putus, dan layar terlindungi dari intipan di Recents.
- **FR-04.1:** *Connection Watchdog* memantau konektivitas menggunakan `ConnectivityManager.NetworkCallback` (API 24+) dengan fallback aman untuk API 21–23, menampilkan banner non-blocking saat offline dan tombol *Reconnect* saat kembali online.
- **FR-04.2:** Toggle *Keep Screen On* menerapkan/melepas `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON` secara aman dan menyimpan preferensi user.
- **FR-04.3:** Toggle *Privacy Shield* menerapkan/melepas `WindowManager.LayoutParams.FLAG_SECURE` dan menyimpan preferensi user.
- **FR-04.4:** *Native Settings Sheet* menyediakan opsi *Clear Cache* (menjaga cookie sesi login tetap utuh) dan *Clear All Data & Logout* (dengan dialog konfirmasi).

---

## 5. Acceptance Criteria & Edge Cases Terukur

### Acceptance Criteria (AC)
- **AC-01 (API 21 Compatibility):** `minSdk = 21`, `compileSdk = 35`, `targetSdk = 35` terkonfigurasi di `app/build.gradle.kts`; seluruh pemanggilan API > 21 dilindungi `Build.VERSION.SDK_INT` check atau AndroidX compat library (0 *NewApi* lint error).
- **AC-02 (Remote Core Launch):** Aplikasi memuat `https://antigravity.google.com/remote` dengan `javaScriptEnabled = true`, `domStorageEnabled = true`, `CookieManager` aktif, dan allowlist domain Google tervalidasi oleh unit test.
- **AC-03 (No Reload on Config Change):** `AndroidManifest.xml` mendeklarasikan `android:configChanges` lengkap untuk `MainActivity` sehingga rotasi layar & kemunculan keyboard tidak memicu re-create Activity/WebView.
- **AC-04 (Smooth UX & Scroll Isolation):** Pull-to-Refresh default dalam keadaan OFF (atau hanya aktif jika diaktifkan di Settings dan scrollY == 0) agar tidak bentrok dengan scroll/gesture internal halaman web remote.
- **AC-05 (Quick Control & Snippets Persistence):** User dapat membuka Quick Control, menambah/menghapus Prompt Snippet, menyalin snippet ke clipboard, dan menyimpan/memuat Session Bookmark dengan persistensi lokal yang teruji di JVM unit test.
- **AC-06 (Connection Watchdog & Custom Error State):** Saat jaringan terputus atau halaman gagal dimuat pada main frame, aplikasi menampilkan state/banner offline native yang informatif dengan tombol Retry (bukan error page mentah Chromium).
- **AC-07 (Keep Screen On & Privacy Shield):** Toggle *Keep Screen On* dan *Privacy Shield* mengubah flag Window (`FLAG_KEEP_SCREEN_ON`, `FLAG_SECURE`) sesuai state dan persisten saat aplikasi dibuka ulang.
- **AC-08 (WebView Security Hardening):** `allowFileAccess = false`, `allowContentAccess = true` (terbatas untuk file chooser), `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`, `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`, validasi skema URL (`https://` wajib untuk domain remote), dan tidak ada secret/API key hardcoded.
- **AC-09 (WCAG AA Contrast):** Seluruh komponen UI native (Quick Control Bar, Banners, Bottom Sheets, Settings) pada mode Light & Dark memenuhi rasio kontras teks >= 4.5:1 (normal) dan >= 3.0:1 (teks besar/ikon).
- **AC-10 (CI/CD & Version Parity):** `versionCode` dan `versionName` di `app/build.gradle.kts` sinkron dengan pipeline `.github/workflows/release.yml`; seluruh Static Contract Tests (`tests/`), JVM Unit Tests, dan Android Lint lulus.

### Skenario Negatif & Edge Cases Terukur (EC-01 s/d EC-06)
- **EC-01 (Android 5.0 Lollipop Outdated WebView):** Saat aplikasi dijalankan pada perangkat API 21–23 dengan versi Android System WebView lawas (atau `WebViewCompat.getCurrentWebViewPackage(context)` mengembalikan `null` / versi di bawah ambang minimum, mis. < Chrome 90), aplikasi **tidak crash**, tetap mencoba memuat halaman, dan menampilkan banner non-blocking yang menyarankan pembaruan Android System WebView di Play Store.
- **EC-02 (Offline / Flaky Network & Sub-resource Error):** Saat sinyal terputus di tengah sesi atau sub-resource (mis. favicon/analytics) gagal dimuat, error sub-resource (`!request.isForMainFrame`) **tidak boleh** mengganti seluruh tampilan remote dengan layar error; hanya error `mainFrame` atau offline penuh yang memicu banner/overlay reconnect.
- **EC-03 (External Untrusted URL / Scheme Injection):** Jika halaman web atau deep link mencoba membuka URL non-HTTPS berbahaya (`javascript:`, `file://`, `intent://` tak dikenal, atau domain phishing di luar allowlist Google), `shouldOverrideUrlLoading` wajib memblokir skema berbahaya (`file://`, `javascript:` eksternal) dan mengarahkan URL HTTP/HTTPS eksternal sah ke browser eksternal secara aman, tanpa pernah mengeksekusi di dalam WebView utama.
- **EC-04 (Google OAuth / Verification Flow di WebView):** Jika `accounts.google.com` menolak embedded WebView (`disallowed_useragent`) atau menampilkan tantangan verifikasi, aplikasi menyediakan tombol fallback *"Buka Login di Browser (Custom Tabs)"* / alur aman tanpa pernah melakukan manipulasi/bypass CAPTCHA atau memutus cookie domain Google.
- **EC-05 (File Upload Cancelled / Permission Denied pada API 21–35):** Jika user membuka dialog pilih file (`onShowFileChooser`) lalu menekan Cancel/Back tanpa memilih file, callback `ValueCallback<Array<Uri>>` **wajib** tetap dipanggil dengan `null` agar input file WebView tidak macet permanen di percobaan berikutnya.
- **EC-06 (Rotasi Layar & Double-Back saat Sheet Terbuka):** Saat *Snippets Sheet* atau *Settings Sheet* terbuka lalu user menekan tombol Back atau memutar layar, sistem menutup sheet terlebih dahulu (bukan keluar dari aplikasi) dan sesi WebView tetap utuh tanpa reload.

---

## 6. Keamanan & Privasi

1. **WebView Hardening:** Nonaktifkan `allowFileAccess`, `allowFileAccessFromFileURLs`, `allowUniversalAccessFromFileURLs`, `savePassword`, dan `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`.
2. **Domain Allowlist Ketat:** Hanya host `antigravity.google.com` dan domain autentikasi Google sah (`accounts.google.com`, `*.google.com`, `*.googleapis.com`, `*.gstatic.com`) yang diizinkan berjalan di dalam WebView utama.
3. **Minimal JavaScript Bridge:** Hindari mengekspos `@JavascriptInterface` sensitif ke halaman web; fitur Prompt Snippets mengutamakan Android `ClipboardManager` (atau injeksi read/write terbatas yang divalidasi origin-nya hanya pada `https://antigravity.google.com/*`).
4. **Kepatuhan OAuth & Anti-Bypass:** Dilarang keras melakukan bypass CAPTCHA, spoofing kredensial, atau mencegat alur verifikasi keamanan Google.
5. **Privasi Lokal:** Data snippet dan bookmark disimpan secara lokal di *app-private storage*; opsi *Clear All Data* menghapus cookies, cache, WebStorage, dan histori secara menyeluruh.

---

## 7. Risiko, Mitigasi & Pelajaran dari Proyek Sebelumnya

| ID | Risiko | Sumber / Pelajaran | Mitigasi |
| :--- | :--- | :--- | :--- |
| **R-01** | **Server-side Content Negotiation & OAuth Restriction** akibat konfigurasi User-Agent / Header pada domain Google (`antigravity.google.com` / `accounts.google.com`) tidak terdeteksi oleh static tests. | `ep-9f722753` | Wajib menyusun **Surface Compatibility Impact Matrix** pada tahap ADR (Architect) dan **Live-Staging Smoke Matrix fisik** pada Gate #2 (QA), serta menyediakan fallback Chrome Custom Tabs untuk login Google. |
| **R-02** | **Ketidaksinkronan Versi Release** antara `app/build.gradle.kts` (`versionCode`/`versionName`) dan tag GitHub Release di CI/CD. | `ep-e52004da` | Terapkan **Android Release Version Parity Gate** di `tests/test_devops_contracts.py` dan `.github/workflows/release.yml` sejak v1.0.0. |
| **R-03** | **Konflik Scroll / Gesture** antara Pull-to-Refresh native atau Quick Control overlay dengan scroll internal SPA `antigravity.google.com/remote`. | `ep-b0d019c1` | Pull-to-Refresh default OFF (opt-in di Settings dengan guard `webView.scrollY == 0`); Quick Control Pill dapat digeser dan diciutkan agar tidak menghalangi area interaksi web. |
| **R-04** | **Ketidaktersediaan Android SDK/Gradle & Perangkat Fisik di Sandbox**, serta potensi pembatasan `git push` / CLI `gh` di lingkungan sandbox. | `ep-fb0deadc`, `ep-7a939c2e`, `proj-44a26f0f` | Gunakan **Static Contract Test Suite** (Python 3 stdlib `unittest`) untuk validasi deterministik di sandbox, integrasikan sebagai gerbang pertama di GitHub Actions CI/CD, dan dokumentasikan langkah handoff manual (push/PR & Physical-Device Gate #2) di `docs/devops/DEPLOYMENT_LOG.md`. |
| **R-05** | **Keterbatasan Android 5.0 Lollipop (API 21)** pada TLS/WebView modern dan API sistem baru. | Requirement API 21 | Wajib gunakan `androidx.webkit`, `coreLibraryDesugaring`, runtime SDK guards (`Build.VERSION.SDK_INT`), serta deteksi versi System WebView dengan banner edukatif (EC-01). |

---

## 8. Komposisi Tim (`team_plan`) & Backlog Teknis

### Komposisi Tim (Right-Sized untuk Proyek Android Native)
- **Architect (1):** Arsitektur Android API 21–35, ADR (WebView lifecycle, OAuth/UA Surface Compatibility Impact Matrix, Security & State Persistence), dan struktur modul Gradle.
- **UI/UX Designer (1):** Spesifikasi desain mobile-first Material Components (API 21 safe), Quick Control Pill/Bar, Snippets & Bookmarks Bottom Sheets, Offline Banner, Settings Sheet, Dark/Light color tokens WCAG AA.
- **Mobile Engineer (2):**
  - *Mobile-1 (Core Engine & Foundation):* Setup proyek Gradle/Kotlin (API 21–35), Splash Screen, `RemoteWebView` & `RemoteWebViewClient`/`WebChromeClient`, Domain Allowlist, File Upload/Download, Config Changes & Back Handling, WebView Version Guard.
  - *Mobile-2 (Productivity Features & Tests):* Quick Control Pill/Bar, Prompt Snippets CRUD + Clipboard, Session Bookmarks, Connection Watchdog (API 21–35), Keep Screen On & Privacy Shield (`FLAG_SECURE`), Settings Sheet, serta JVM Unit Tests.
- **Security Engineer (1):** Review & hardening keamanan WebView, domain allowlist, validasi URL/scheme, pencegahan file/JS injection, kepatuhan OAuth/anti-CAPTCHA-bypass, dan rekomendasi security contract tests.
- **QA Tester (1):** Static Contract Test Suite (`tests/test_qa_contracts.py` mencakup AC-01..AC-10, EC-01..EC-06, API 21 guards, WCAG AA contrast check), verifikasi kualitas, dan dokumen Physical-Device Smoke Matrix Gate #2 (`SM-01..SM-10`).
- **DevOps Engineer (1):** CI/CD `.github/workflows/build.yml` & `.github/workflows/release.yml` (Static Contracts -> Unit Tests -> Lint -> APK Build + Version Parity Gate), ProGuard/R8 rules, `tests/test_devops_contracts.py`, dan `docs/devops/DEPLOYMENT_LOG.md`.
- *Role tidak diaktifkan (`count = 0`):* `backend`, `frontend`, `data-engineer` (tidak relevan karena layanan web `antigravity.google.com/remote` sudah tersedia).

### Backlog Teknis Terurut (Bebas Dependensi Sirkular)

| ID | Task | Owner | Dependensi | Output / Verifikasi |
| :--- | :--- | :--- | :--- | :--- |
| **T-01** | Arsitektur & ADR (API 21–35, WebView Engine, OAuth/UA Surface Compatibility Impact Matrix, Security Model) | Architect | PRD Approved (Gate #1) | `docs/architecture/ARCHITECTURE.md`, `docs/architecture/ADR-*.md` |
| **T-02** | Desain UI/UX, Wireframe Komponen Native & Token Warna WCAG AA (Light/Dark) | UI/UX | T-01 | `docs/design/UI_SPEC.md`, `docs/design/DESIGN_TOKENS.md` |
| **T-03** | Scaffolding Proyek Android Gradle/Kotlin (API 21–35), Manifest, ProGuard/R8 base, & Core `RemoteWebView` Engine | Mobile-1 | T-01, T-02 | `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `app/src/main/...` |
| **T-04** | Implementasi Fitur Nilai Tambah (Quick Control Pill, Snippets, Bookmarks, Connection Watchdog, Keep Screen On, Privacy Shield, Settings) & JVM Unit Tests | Mobile-2 | T-03 | `app/src/main/java/com/agy/remote/...`, `app/src/test/java/com/agy/remote/...` |
| **T-05** | Audit Keamanan WebView, Allowlist, Scheme Validation & Security Sign-off | Security Engineer | T-03, T-04 | `docs/security/SECURITY_AUDIT.md` |
| **T-06** | Pipeline CI/CD (`build.yml`, `release.yml`), Version Parity Gate, DevOps Contract Tests & Deployment Log | DevOps | T-03 | `.github/workflows/*.yml`, `tests/test_devops_contracts.py`, `docs/devops/DEPLOYMENT_LOG.md` |
| **T-07** | Static Contract Test Suite QA (AC-01..AC-10, EC-01..EC-06, WCAG AA) & Physical-Device Smoke Matrix Gate #2 | QA Tester | T-04, T-05, T-06 | `tests/test_qa_contracts.py`, `docs/qa/QA_REPORT.md` |

---

## 9. Gate Verifikasi

1. **Human Approval Gate #1 (Saat ini):** Persetujuan atas `PRD.md`, ruang lingkup fitur tambahan, dan komposisi tim sebelum masuk tahap Desain/Arsitektur & Implementasi.
2. **Sandbox Automated Verification:** Eksekusi `python3 -m unittest discover -s tests -v` (seluruh QA & DevOps Static Contract Tests wajib 100% PASS).
3. **CI/CD Automated Verification (GitHub Actions):** Static Contract Tests -> `./gradlew testDebugUnitTest` -> `./gradlew lintDebug` -> `./gradlew assembleDebug` / `assembleRelease` + Version Parity Check.
4. **Physical-Device Smoke Matrix Gate #2 (Handoff Manual):** Pengujian langsung APK di perangkat Android (idealnya mencakup Android 5.0–7.0 Lollipop/Nougat dan Android 13–15) untuk memverifikasi login Google live, stabilitas remote control `antigravity.google.com/remote`, upload/download file, rotasi layar, dan performa smooth 60fps.
