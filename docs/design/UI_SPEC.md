# UI/UX Specification — AGY Remote (`agy-remote`)

**Versi:** 1.0.0  
**Proyek:** `agy-remote` (`proj-41e685d5`)  
**Target Platform:** Android Native (Kotlin, API 21 Lollipop – API 35 Android 15)  
**Design System:** Material Components (API 21 safe) + Solid Elevated Surfaces (`DESIGN_TOKENS.md`)  
**Referensi:** `PRD.md` (US-01..US-04, AC-01..AC-10, EC-01..EC-06)

---

## 1. End-to-End User Flow

```mermaid
flowchart TD
    A["App Launch"] --> B["Native Splash Screen (API 21-35)"]
    B --> C{"Cek WebView Version (EC-01)"}
    C -- "Outdated (< v90 / null)" --> D["Tampilkan Non-Blocking WebView Update Banner"]
    C -- "OK" --> E["Muat https://antigravity.google.com/remote"]
    D --> E
    E --> F["Top Linear Progress Bar (Loading)"]
    F --> G{"Status Muat Main Frame"}
    G -- "Sukses" --> H["Remote WebView Active + Quick Control Pill"]
    G -- "Offline / Main Frame Error (EC-02)" --> I["Native Offline/Error Overlay + Retry"]
    G -- "OAuth Blocked / Verification (EC-04)" --> J["Banner/Prompt Fallback: Buka Login di Custom Tabs"]
    I -- "Retry / Online" --> E
    J -- "Selesai Login" --> E

    H --> K["Tap Quick Control Pill -> Expand Bar"]
    K --> K1["Navigasi: Back / Forward / Reload / Home"]
    K --> K2["Prompt Snippets Sheet (Copy / Insert / CRUD)"]
    K --> K3["Session Bookmarks Sheet (Save / Open / Delete)"]
    K --> K4["Quick Toggles: Fullscreen / Keep Screen On"]
    K --> K5["Settings Sheet (Zoom, Theme, Privacy, Cache, Diagnostik)"]

    H -- "Back Press" --> L{"Ada Sheet / Bar Terbuka? (EC-06)"}
    L -- "Ya" --> M["Tutup Sheet / Ciutkan Bar (WebView Tetap Utuh)"]
    L -- "Tidak" --> N{"WebView canGoBack?"}
    N -- "Ya" --> O["WebView goBack()"]
    N -- "Tidak" --> P["Toast: Tekan sekali lagi untuk keluar (2 detik)"]
```

---

## 2. Arsitektur Layar Utama (`MainActivity`)

Struktur Z-order (dari bawah ke atas) dalam `CoordinatorLayout` / `ConstraintLayout` tunggal tanpa nested shadow:

1. **Layer 0 — Remote WebView Container (`match_parent`):**
   - Menampung `RemoteWebView` (atau dibungkus `SwipeRefreshLayout` yang **default `isEnabled = false`** sesuai AC-04 & R-03; hanya aktif jika user menyalakan Pull-to-Refresh di Settings dan `webView.scrollY == 0`).
2. **Layer 1 — Top Linear Progress Bar (`3dp`):**
   - Menempel di tepi atas WebView (`colorPrimary` di atas track transparan). Muncul saat `progress < 100`, fade-out `150ms` saat selesai.
3. **Layer 2 — Non-Blocking Banners (Top Docked):**
   - **Offline / Reconnect Banner** (Connection Watchdog).
   - **Outdated WebView Banner** (EC-01, dapat di-dismiss untuk sesi ini).
   - **OAuth Custom Tabs Fallback Banner** (EC-04, muncul saat terdeteksi error OAuth atau dari menu aksi).
   - Maksimal 1 banner aktif sekaligus dengan prioritas: `Offline Error > OAuth Fallback > Outdated WebView`.
4. **Layer 3 — Main-Frame Error Overlay (Conditional):**
   - Hanya tampil menutupi WebView apabila `mainFrame` gagal dimuat saat pertama kali dibuka dan belum ada konten sesi yang berhasil dirender. Tidak pernah menimpa sesi yang sudah berjalan akibat error sub-resource (EC-02).
5. **Layer 4 — Collapsible Quick Control Pill / Bar:**
   - Mengambang di tepi layar (default: pojok kanan bawah, margin `16dp` di atas `navigationBarInsets` & `imeInsets`), dapat digeser vertikal/horizontal dan menempel (*snap*) ke tepi kiri/kanan layar agar tidak menghalangi tombol kirim/input pada halaman web `antigravity.google.com/remote`.
6. **Layer 5 — Modal Bottom Sheets (`BottomSheetDialogFragment`):**
   - Prompt Snippets Sheet, Session Bookmarks Sheet, dan Settings Sheet.

---

## 3. Spesifikasi Komponen UI & State Matrix

Setiap komponen di bawah mendokumentasikan kelima state wajib: **`default`**, **`loading`**, **`empty`**, **`error`**, dan **`success`**.

---

### 3.1 Native Splash Screen & Main Remote Shell

**Tujuan:** Memberikan transisi peluncuran instan tanpa layar putih kosong (white flash), menjaga konsistensi tema Light/Dark sejak frame pertama (API 21–35 via `androidx.core:core-splashscreen`).

- **Visual:**
  - Background solid `colorBackground` (`#F8FAFC` Light / `#0B1120` Dark).
  - Ikon aplikasi AGY Remote terpusat (`108dp` safe zone) dengan warna `colorPrimary`.
  - Setelah Activity siap, Splash langsung digantikan oleh Main Remote Shell + Top Linear Progress Bar (`3dp`).
- **State Matrix:**
  - **`default`:** WebView menampilkan `https://antigravity.google.com/remote` penuh 100% viewport; Top Progress Bar tersembunyi (`View.GONE`).
  - **`loading`:** Saat inisialisasi awal, Splash Screen tampil singkat hingga `WebView` mulai merender (atau maksimal `1200ms` fail-safe agar tidak menggantung). Selama halaman memuat/berpindah URL, Top Linear Progress Bar (`3dp`, `colorPrimary`) berjalan halus (`progress` 10–95%) tanpa memblokir interaksi sentuh.
  - **`empty`:** Tidak ada konten remote yang dirender (mis. halaman `about:blank` tak terduga) -> tampilkan kartu ringkas terpusat *"Belum ada sesi remote terbuka"* dengan tombol utama **"Buka AGY Remote"** (`https://antigravity.google.com/remote`).
  - **`error`:**
    - *Main-frame gagal muat:* Tampilkan **Main-Frame Error Overlay** (solid `colorBackground`, ikon status `colorError`, judul *"Tidak dapat terhubung ke AGY Remote"*, deskripsi penyebab ramah pengguna tanpa raw Chromium error code teknis di judul, tombol primer **"Coba Lagi"**, tombol sekunder **"Buka di Browser (Custom Tabs)"** untuk EC-04).
    - *Sub-resource error (`!isForMainFrame`):* Diabaikan secara visual (tidak mengubah state UI, sesuai EC-02).
    - *WebView Lollipop lawas (EC-01):* Banner peringatan (`colorWarningContainer` + teks `colorOnWarningContainer` + `1dp` border `colorWarning`) di bagian atas: *"Versi Android System WebView lawas. Perbarui di Play Store agar tampilan optimal."* + tombol **"Perbarui"** & ikon **"Tutup"**.
  - **`success`:** Halaman `https://antigravity.google.com/remote` tampil penuh, Top Progress Bar mencapai 100% lalu fade-out `150ms`, Quick Control Pill siap digunakan.

---

### 3.2 Collapsible Quick Control Pill / Bar

**Tujuan:** Memberikan akses cepat 1–2 tap ke seluruh kontrol produktivitas tanpa memakan ruang layar permanen atau mengganggu scroll/gesture internal WebView (US-03, R-03).

- **Anatomi & Mode:**
  1. **Collapsed State (Floating Pill — Default):**
     - Ukuran `48dp x 48dp` (atau `56dp x 48dp` dengan ikon menu/remote + titik indikator kecil bila *Keep Screen On* atau *Privacy Shield* aktif).
     - Background solid `colorSurfaceElevated`, hairline border `1dp` `colorOutline`, radius `999dp`, elevasi `4dp` (tanpa blur).
     - **Draggable & Edge-Snapping:** User dapat menggeser Pill ke posisi vertikal mana pun di tepi kiri/kanan (posisi tersimpan di `SharedPreferences`). Saat user sedang mengetik (IME muncul), Pill otomatis bergeser ke atas keyboard atau menepi dengan `alpha = 0.85f` agar tidak menutupi tombol *Send* web.
  2. **Expanded State (Compact Control Bar):**
     - Terbuka saat Pill di-tap (animasi `220ms` slide/scale).
     - Lebar menyesuaikan konten (maks `match_parent` dengan margin `16dp`), tinggi `48dp`, radius `999dp`, background solid `colorSurfaceElevated`, hairline border `1dp` `colorOutline`, elevasi `2dp`.
     - Pada layar `< 600dp`, berisi `HorizontalScrollView` (tanpa scrollbar visual) dengan tombol ikon `48dp x 48dp` (ikon `20dp`–`24dp`) berurutan:
       1. **Collapse (`X` / Chevron):** Ciutkan kembali ke Pill.
       2. **Back (`<-`):** Disabled (`alpha = 0.38f`) jika `!webView.canGoBack()`.
       3. **Forward (`->`):** Disabled (`alpha = 0.38f`) jika `!webView.canGoForward()`.
       4. **Reload / Stop:** Berubah menjadi ikon `Stop (X)` saat halaman sedang loading.
       5. **Home:** Kembali ke `https://antigravity.google.com/remote`.
       6. **Prompt Snippets:** Membuka Prompt Snippets Sheet.
       7. **Session Bookmarks:** Membuka Session Bookmarks Sheet.
       8. **Keep Screen On (Sun/Bulb):** Toggle langsung; saat aktif berwarna `colorPrimaryContainer` + ikon `colorOnPrimaryContainer`.
       9. **Fullscreen / Immersive:** Toggle langsung; saat aktif ikon berubah ke *Exit Fullscreen*.
       10. **Settings (Gear):** Membuka Native Settings Sheet.
     - Tap di luar bar atau tombol Back Android (EC-06) otomatis menciutkan bar kembali ke Pill.
- **State Matrix:**
  - **`default`:** Collapsed Pill diam di tepi layar (default kanan bawah), kontras tinggi (`colorTextPrimary` di atas `colorSurfaceElevated` + border `1dp`).
  - **`loading`:** Saat WebView sedang memuat, ikon Reload di Expanded Bar berubah menjadi indikator/tombol Stop; pada Collapsed Pill tampil aksen garis/dot `colorPrimary`.
  - **`empty`:** Tidak berlaku sebagai daftar kosong; tombol Back/Forward berada dalam state `disabled` (kontras terkendali + `isEnabled = false`) saat history WebView kosong.
  - **`error`:** Bila koneksi offline, muncul titik indikator `colorError` pada Collapsed Pill sehingga user tetap sadar status offline walau banner di-dismiss.
  - **`success`:** Umpan balik taktil ringan (*haptic feedback* `HapticFeedbackConstants.VIRTUAL_KEY` jika diaktifkan sistem) + transisi warna toggle instan (`150ms`) saat aksi seperti Keep Screen On atau Fullscreen diaktifkan, disertai Snackbar singkat (`LENGTH_SHORT`).

---

### 3.3 Prompt Snippets Bottom Sheet

**Tujuan:** Memudahkan pengguna mobile mengirim/menyalin perintah rutin ke sesi Antigravity Remote dengan 1 tap tanpa mengetik ulang di layar kecil (FR-03.2, AC-05).

- **Anatomi:**
  - **Header:** Drag handle (`32dp x 4dp`, `colorOutline`), judul *"Prompt Snippets"* (`typeHeadline`), dan tombol primer **"+ Tambah"** (`minHeight = 48dp`).
  - **Preset Bawaan (Default Seed saat pertama kali install):**
    1. *"Lanjutkan"* — `"Lanjutkan langkah berikutnya."`
    2. *"Ringkas Status"* — `"Ringkas status pekerjaan saat ini secara singkat."`
    3. *"Jalankan Test"* — `"Jalankan seluruh test dan laporkan hasilnya."`
    4. *"Tampilkan Diff"* — `"Tampilkan ringkasan perubahan file terbaru."`
  - **Item Card (`RecyclerView`):**
    - Solid `colorSurfaceElevated`, border `1dp` `colorOutline`, radius `12dp`, elevasi `0dp` (GPU budget).
    - Judul snippet (`typeTitle`, max 1 baris ellipsize) + pratinjau isi (`typeBody`, `colorTextSecondary`, max 2 baris).
    - Baris aksi (`48dp` touch target):
      - Tombol utama **"Salin"** (`ClipboardManager` — aman tanpa JS bridge sensitif).
      - Tombol opsional **"Sisipkan"** (hanya aktif jika origin WebView saat ini adalah `https://antigravity.google.com/*`, sesuai PRD §6.3).
      - Tombol ikon **"Edit"** & **"Hapus"** (dengan dialog konfirmasi atau Undo Snackbar).
  - **Form Tambah / Edit Snippet (Inline Expandable atau Dialog):**
    - Input `Judul` (wajib, maks 40 karakter) & `Isi Prompt` (wajib, multiline, maks 1000 karakter) dengan label jelas (`TextInputLayout` outlined, border `colorOutlineStrong`).
- **State Matrix:**
  - **`default`:** Menampilkan daftar snippet bawaan dan kustom terurut (kustom terbaru atau urutan tersimpan), siap di-tap 1x untuk Salin/Sisipkan.
  - **`loading`:** Saat membaca/menulis storage lokal (`SharedPreferences`/JSON) pertama kali, tampilkan 3 placeholder baris solid (`colorSurfaceVariant`, tanpa shimmer animasi berat) atau `ProgressBar` kecil terpusat.
  - **`empty`:** Jika user menghapus seluruh snippet, tampilkan ilustrasi ikon teks sederhana, pesan *"Belum ada Prompt Snippet"*, deskripsi *"Simpan perintah yang sering dipakai agar cukup 1 tap saat mengendalikan sesi."*, tombol primer **"+ Buat Snippet"**, dan tombol sekunder **"Pulihkan Preset Bawaan"**.
  - **`error`:**
    - *Validasi form:* Pesan error di bawah `TextInputLayout` (`colorError`, mis. *"Judul dan isi prompt tidak boleh kosong"*).
    - *Gagal sisipkan ke halaman web:* Snackbar `colorErrorContainer` / `colorOnErrorContainer`: *"Tidak ada kolom input aktif. Teks telah disalin ke clipboard sebagai gantinya."*
  - **`success`:**
    - Saat tap **Salin**: Sheet otomatis menutup (atau tetap terbuka sesuai preferensi; default menutup agar user langsung paste) + Snackbar/Toast: *"Prompt disalin ke clipboard"*.
    - Saat simpan/hapus snippet: Daftar langsung terbarui + Snackbar *"Snippet disimpan"* / *"Snippet dihapus"* (dengan tombol **"Urungkan"**).

---

### 3.4 Session Bookmarks Bottom Sheet

**Tujuan:** Menyimpan dan berpindah cepat antar URL sesi remote di bawah `https://antigravity.google.com` (FR-03.3, AC-05).

- **Anatomi:**
  - **Header:** Drag handle, judul *"Session Bookmarks"*, dan kartu cepat **"Simpan Sesi Saat Ini"** (menampilkan judul halaman & URL aktif yang sedang dibuka di WebView + tombol **"+ Simpan"**).
  - **Item List (`RecyclerView`):**
    - Solid `colorSurfaceElevated`, border `1dp` `colorOutline`, radius `12dp`, elevasi `0dp`.
    - Judul bookmark (`typeTitle`), URL singkat (`typeMono`, `colorTextSecondary`, max 1 baris ellipsize), dan tombol ikon **"Hapus"** (`48dp x 48dp`).
    - Tap pada kartu langsung memuat URL di WebView dan menutup sheet.
- **State Matrix:**
  - **`default`:** Menampilkan tombol simpan sesi aktif + daftar bookmark tersimpan. Jika URL aktif saat ini sudah ada di bookmark, tampilkan badge *"Tersimpan"* (`colorSuccessContainer` / `colorOnSuccessContainer`).
  - **`loading`:** Placeholder list solid (`colorSurfaceVariant`) saat memuat daftar bookmark dari penyimpanan lokal.
  - **`empty`:** Jika belum ada bookmark, tampilkan kartu kosong ramah: *"Belum ada sesi tersimpan"*, subteks *"Simpan URL sesi Antigravity aktif agar mudah dibuka kembali nanti."*, dengan CTA **"Simpan Sesi Saat Ini"**.
  - **`error`:**
    - *URL di luar allowlist (mis. sedang di halaman login `accounts.google.com` atau halaman error):* Tombol *"Simpan Sesi Saat Ini"* dinonaktifkan dengan pesan helper (`colorError` / `colorWarning`): *"Hanya URL di bawah https://antigravity.google.com yang dapat disimpan."*
    - *Validasi judul kosong / URL tidak valid:* Pesan inline `colorError` pada input form.
  - **`success`:**
    - Simpan berhasil: Item muncul di posisi teratas + Snackbar *"Sesi disimpan ke Bookmarks"*.
    - Buka bookmark: Sheet menutup + Top Progress Bar mulai memuat sesi target.

---

### 3.5 Connection Watchdog & Offline / Reconnect Banner

**Tujuan:** Memantau status jaringan secara real-time (API 21–35) dan memberi umpan balik non-blocking saat koneksi terputus atau kembali pulih tanpa menghancurkan state WebView yang sedang aktif (FR-04.1, AC-06, EC-02).

- **Anatomi Banner (Top Docked, Non-Blocking):**
  - Tinggi minimum `48dp`, padding `12dp` horizontal, radius `12dp` (margin `8dp` dari tepi layar), hairline border `1dp`, elevasi `2dp`.
  - Menggunakan `android:accessibilityLiveRegion="polite"` agar TalkBack langsung mengumumkan perubahan status jaringan.
- **State Matrix:**
  - **`default`:** Jaringan stabil/online -> Banner tersembunyi (`View.GONE`).
  - **`loading`:** Saat user menekan **"Hubungkan Ulang"** (atau auto-reconnect berjalan), tombol berubah menjadi label *"Menghubungkan..."* dengan `ProgressBar` kecil `16dp` (`indeterminate`).
  - **`empty`:** Tidak relevan (banner hanya aktif saat ada peristiwa jaringan).
  - **`error` (Offline Terdeteksi):**
    - Background `colorErrorContainer`, border `1dp` `colorError`, teks & ikon `colorOnErrorContainer` (rasio > 8.3:1).
    - Konten: Ikon Wi-Fi/Signal Off + teks *"Koneksi terputus. Menunggu jaringan..."* + tombol **"Coba Lagi"** (`48dp` target sentuh).
    - Jika terjadi pada muat awal (belum ada sesi aktif), tampilkan **Main-Frame Error Overlay** (§3.1) agar halaman error mentah Chromium tidak pernah muncul.
  - **`success` (Kembali Online):**
    - Background `colorSuccessContainer`, border `1dp` `colorSuccess`, teks & ikon `colorOnSuccessContainer` (rasio > 9.6:1).
    - Konten: Ikon Check + teks *"Koneksi kembali terhubung"* + tombol **"Muat Ulang"**. Banner otomatis menutup setelah `4000ms` jika tidak ada interaksi, atau langsung menutup saat tombol diklik.

---

### 3.6 Native Settings Bottom Sheet

**Tujuan:** Pusat kendali tampilan, kenyamanan pemantauan jangka panjang, privasi, manajemen data, dan diagnostik WebView (FR-03.4, FR-04.2–04.4, AC-04, AC-07).

- **Struktur Seksi (Scrollable, `NestedScrollView`):**
  1. **Tampilan & Zoom:**
     - **Tema Aplikasi:** Segmented control / Chip group (`Sistem`, `Terang`, `Gelap`).
     - **Ukuran Teks Web (Text Zoom):** 4 Chip preset (`85%`, `100%` [default], `115%`, `130%`) langsung diterapkan ke `WebSettings.textZoom`.
     - **Immersive / Fullscreen Mode:** Switch toggle (default: `OFF`).
     - **Pull-to-Refresh:** Switch toggle (**default: `OFF`** sesuai AC-04 & R-03) dengan subteks *"Aktifkan hanya jika diperlukan; dapat memengaruhi scroll internal halaman."*
  2. **Layar & Privasi:**
     - **Keep Screen On:** Switch toggle (default: `OFF`) -> `FLAG_KEEP_SCREEN_ON`. Subteks: *"Jaga layar tetap menyala saat memantau agent."*
     - **Privacy Shield:** Switch toggle (default: `OFF`) -> `FLAG_SECURE`. Subteks: *"Sembunyikan konten di Recents dan blokir screenshot."*
  3. **Autentikasi & Data Sesi:**
     - **Buka Login di Browser (Custom Tabs):** Item aksi untuk fallback OAuth (EC-04).
     - **Bersihkan Cache:** Menghapus cache WebView **tanpa** menghapus cookie login.
     - **Hapus Semua Data & Keluar:** Aksi destruktif berwarna `colorError` -> wajib memunculkan **AlertDialog konfirmasi** sebelum menghapus cookies, WebStorage, cache, dan reload ke halaman awal.
  4. **Diagnostik Perangkat:**
     - Menampilkan versi Aplikasi (`versionName`), Android API Level, dan versi **Android System WebView** (`WebViewCompat.getCurrentWebViewPackage`). Jika versi WebView lawas (EC-01), tampilkan badge peringatan `colorWarningContainer` + tombol *"Perbarui di Play Store"*.
- **State Matrix:**
  - **`default`:** Menampilkan seluruh preferensi tersimpan secara akurat, switch dan chip mencerminkan state aktif.
  - **`loading`:** Saat proses *Bersihkan Cache* atau *Hapus Semua Data* berjalan, tombol aksi menampilkan `ProgressBar` kecil dan mencegah double-tap (`isEnabled = false`).
  - **`empty`:** Jika info paket WebView tidak tersedia (`null` pada perangkat khusus/emulator Lollipop lawas), tampilkan label *"Tidak terdeteksi (Fallback System WebView)"* tanpa crash (EC-01).
  - **`error`:** Jika pembersihan data gagal atau Play Store/Custom Tabs tidak tersedia di perangkat, tampilkan Snackbar error informatif (`colorErrorContainer` / `colorOnErrorContainer`) seperti *"Browser eksternal tidak ditemukan di perangkat ini."*
  - **`success`:** Setiap perubahan toggle/chip langsung berlaku seketika (*instant apply*) dan tersimpan persisten; aksi *Bersihkan Cache* / *Reset Session* menampilkan Snackbar konfirmasi (*"Cache dibersihkan (sesi login tetap aman)"* / *"Semua data sesi telah dihapus"*).

---

## 4. Standar Aksesibilitas (WCAG 2.1 AA & Android Accessibility)

1. **Kontras Warna (AC-09):** Semua kombinasi warna Light & Dark mematuhi rasio minimum **4.5:1** (teks normal) dan **3.0:1** (teks besar, ikon, border interaktif) sebagaimana terukur di `docs/design/DESIGN_TOKENS.md`.
2. **Ukuran Target Sentuh:** Setiap tombol ikon pada Quick Control Pill/Bar, tombol Hapus/Edit di Sheet, dan tombol Banner wajib memiliki area sentuh minimal **`48dp x 48dp`**.
3. **Screen Reader (TalkBack):**
   - Semua `ImageButton` dan ikon dekoratif/interaktif wajib memiliki `android:contentDescription` (string resource Bahasa Indonesia yang jelas) atau `importantForAccessibility="no"` jika murni dekoratif.
   - Semua Toggle (`SwitchMaterial`) menggunakan satu baris clickable bersama labelnya sehingga TalkBack membacakan nama fitur + status *"Aktif / Nonaktif"*.
   - Banner jaringan & pesan status menggunakan `android:accessibilityLiveRegion="polite"`.
4. **Navigasi Keyboard & Back Handling (EC-06):**
   - Semua kontrol interaktif mendukung `android:focusable="true"` dengan indikator fokus jelas (`colorPrimary` stroke `2dp`).
   - Tombol Back Android (via `OnBackPressedDispatcher`, API 21–35) mengikuti urutan prioritas ketat:
     1. Tutup Modal Bottom Sheet jika terbuka.
     2. Ciutkan Expanded Quick Control Bar ke Pill jika terbuka.
     3. `webView.goBack()` jika `canGoBack() == true`.
     4. *Double-back to exit* (Toast konfirmasi dalam jendela 2 detik) agar sesi remote tidak tertutup tidak sengaja.
5. **Rotasi & Konfigurasi Layar (AC-03, EC-06):**
   - Perubahan orientasi atau ukuran layar (split-screen) tidak me-reload WebView; Bottom Sheet otomatis menyesuaikan `maxWidth` (`560dp`–`600dp` pada layar >= `600dp`) dan Quick Control Pill menghitung ulang posisi snap agar tetap berada di dalam batas layar aman (*clamped to screen bounds*).

---

## 5. Matriks Keterlacakan (Traceability ke PRD)

| Komponen UI | PRD Requirements | Edge Cases & Risiko |
| :--- | :--- | :--- |
| Splash Screen & Main Shell | US-01, US-02, FR-01.1, FR-02.1–02.4, AC-01–04 | EC-01 (WebView Lollipop), EC-02 (Sub-resource), R-03, R-05 |
| Collapsible Quick Control Pill/Bar | US-03, FR-03.1, AC-04, AC-05, AC-09 | EC-06 (Back/Rotasi), R-03 (Scroll Isolation) |
| Prompt Snippets Sheet | US-03, FR-03.2, AC-05, AC-08, AC-09 | PRD §6.3 (Clipboard-first / Origin-checked insert) |
| Session Bookmarks Sheet | US-03, FR-03.3, AC-05, AC-08, AC-09 | EC-03 (Allowlist URL `antigravity.google.com`) |
| Offline / Reconnect Banner | US-04, FR-04.1, AC-06, AC-09 | EC-02 (Non-blocking & Sub-resource isolation), EC-04 (Custom Tabs) |
| Native Settings Sheet | US-03, US-04, FR-03.4, FR-04.2–04.4, AC-04, AC-07, AC-09 | EC-01 (Diagnostik WebView), EC-04 (OAuth Fallback), EC-06 |
