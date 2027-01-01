# Design Tokens — AGY Remote (`agy-remote`)

**Versi:** 1.0.0  
**Proyek:** `agy-remote` (`proj-41e685d5`)  
**Platform:** Android Native (Kotlin + ViewBinding + Material Components, API 21–35)  
**Standar Aksesibilitas:** WCAG 2.1 Level AA (Teks normal >= 4.5:1, Teks besar/Ikon/Komponen UI >= 3.0:1)  
**Referensi:** `PRD.md` (AC-01, AC-09, R-03, R-05)

---

## 1. Mobile GPU Performance Budget (Wajib API 21–35)

Untuk menjamin performa *smooth* 60fps bahkan pada perangkat Android 5.0–7.0 Lollipop/Nougat dengan GPU terbatas:

1. **Dilarang Blur & Backdrop Filter:**
   - **DILARANG** menggunakan CSS `backdrop-filter: blur(...)` pada injeksi WebView atau scroll container.
   - **DILARANG** menggunakan `RenderEffect.createBlurEffect`, `RenderScript` blur, atau multi-layer translucent shadow drawable pada komponen UI native (Quick Control Pill, Bottom Sheets, Banners).
2. **Solid Elevated Surfaces + Hairline Border 1dp:**
   - Hierarki kedalaman visual dicapai melalui perbedaan *surface luminance* solid (`surface` -> `surfaceElevated` -> `surfaceVariant`) ditambah **hairline border `1dp`** (`colorOutline`) dan elevasi minimal (`0dp`–`4dp` maksimum).
   - Hindari nested elevation / shadow bertumpuk pada RecyclerView item di dalam Bottom Sheet.
3. **Animasi GPU-Friendly & Hormati Reduce Motion:**
   - Animasi hanya memanipulasi `translationX`, `translationY`, `alpha`, dan `scaleX`/`scaleY` (tanpa relayout/measure berulang pada main thread).
   - Durasi animasi singkat (`150ms`–`250ms`) dan otomatis dinonaktifkan / dipersingkat bila `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`.
4. **Kompatibilitas Material Components API 21:**
   - Gunakan `Theme.MaterialComponents.DayNight.NoActionBar` (Material 2 / MDC API 21-safe) atau `Theme.Material3.DayNight.NoActionBar` dengan *static fallback colors* (tanpa bergantung pada Dynamic Color Material You yang hanya tersedia di Android 12+ / API 31).
   - Semua ikon menggunakan VectorDrawable (`app:srcCompat`) dengan `vectorDrawables.useSupportLibrary = true` untuk API 21+.

---

## 2. Color Tokens (Light & Dark Mode — Terverifikasi WCAG AA)

Seluruh pasangan foreground/background telah diverifikasi secara matematis memenuhi **WCAG AA >= 4.5:1** untuk teks normal dan **>= 3.0:1** untuk ikon/border interaktif.

### 2.1 Light Theme (`values/colors.xml`)

| Token Name | Android XML Resource | Hex Value | Peran / Penggunaan | Pasangan & Rasio Kontras |
| :--- | :--- | :--- | :--- | :--- |
| `colorBackground` | `agy_bg_primary` | `#F8FAFC` | Latar belakang utama container / Splash | Base canvas |
| `colorSurfaceElevated` | `agy_surface_elevated` | `#FFFFFF` | Bottom Sheet, Quick Control Bar, Dialog, Card | Elevated solid surface |
| `colorSurfaceVariant` | `agy_surface_variant` | `#EEF2F6` | Chip non-aktif, input field fill, badge | Subtle grouping |
| `colorOutline` | `agy_outline_hairline` | `#CBD5E1` | Hairline border `1dp` & divider dekoratif | Dekoratif (non-teks) |
| `colorOutlineStrong` | `agy_outline_interactive` | `#64748B` | Border input aktif, checkbox/switch off | vs `#FFFFFF` = **4.76:1** (>= 3.0:1) |
| `colorTextPrimary` | `agy_text_primary` | `#0F172A` | Judul, body text utama, ikon utama | vs `#FFFFFF` = **17.85:1**, vs `#F8FAFC` = **17.07:1** |
| `colorTextSecondary` | `agy_text_secondary` | `#475569` | Subtitle, URL bookmark, metadata, helper text | vs `#FFFFFF` = **7.58:1**, vs `#F8FAFC` = **7.25:1**, vs `#EEF2F6` = **6.71:1** |
| `colorPrimary` | `agy_primary` | `#1D4ED8` | Primary CTA, progress bar, active toggle, pill accent | vs `#FFFFFF` = **6.70:1**, vs `#F8FAFC` = **6.41:1** |
| `colorOnPrimary` | `agy_on_primary` | `#FFFFFF` | Teks & ikon di atas `colorPrimary` | vs `#1D4ED8` = **6.70:1** |
| `colorPrimaryContainer` | `agy_primary_container` | `#DBEAFE` | Active chip background, selected zoom preset | Container aksen lembut |
| `colorOnPrimaryContainer` | `agy_on_primary_container` | `#1E3A8A` | Teks & ikon di atas `colorPrimaryContainer` | vs `#DBEAFE` = **8.49:1** |
| `colorSuccess` | `agy_success` | `#15803D` | Status online/reconnected, sukses salin | vs `#FFFFFF` = **5.02:1** |
| `colorOnSuccess` | `agy_on_success` | `#FFFFFF` | Teks/ikon di atas `colorSuccess` | vs `#15803D` = **5.02:1** |
| `colorSuccessContainer` | `agy_success_container` | `#DCFCE7` | Banner reconnect sukses | Container sukses |
| `colorOnSuccessContainer` | `agy_on_success_container` | `#14532D` | Teks/ikon di atas `colorSuccessContainer` | vs `#DCFCE7` = **9.62:1** |
| `colorWarning` | `agy_warning` | `#B45309` | Peringatan WebView lawas (EC-01), Privacy/KeepScreen badge | vs `#FFFFFF` = **5.02:1** |
| `colorWarningContainer` | `agy_warning_container` | `#FEF3C7` | Banner WebView Lollipop outdated / koneksi tidak stabil | Container peringatan |
| `colorOnWarningContainer` | `agy_on_warning_container` | `#78350F` | Teks/ikon di atas `colorWarningContainer` | vs `#FEF3C7` = **8.63:1** |
| `colorError` | `agy_error` | `#B91C1C` | Offline error accent, tombol Clear All Data / Delete | vs `#FFFFFF` = **6.47:1** |
| `colorOnError` | `agy_on_error` | `#FFFFFF` | Teks/ikon di atas `colorError` | vs `#B91C1C` = **6.47:1** |
| `colorErrorContainer` | `agy_error_container` | `#FEE2E2` | Banner offline penuh / error validasi form | Container error |
| `colorOnErrorContainer` | `agy_on_error_container` | `#7F1D1D` | Teks/ikon di atas `colorErrorContainer` | vs `#FEE2E2` = **8.39:1** |
| `colorScrim` | `agy_scrim` | `#800F172A` | Backdrop semi-transparan di belakang Bottom Sheet (solid alpha, tanpa blur) | 50% alpha scrim |

### 2.2 Dark Theme (`values-night/colors.xml`)

| Token Name | Android XML Resource | Hex Value | Peran / Penggunaan | Pasangan & Rasio Kontras |
| :--- | :--- | :--- | :--- | :--- |
| `colorBackground` | `agy_bg_primary` | `#0B1120` | Latar belakang utama container / Splash | Base dark canvas |
| `colorSurfaceElevated` | `agy_surface_elevated` | `#111827` | Bottom Sheet, Quick Control Bar, Dialog, Card | Elevated solid surface |
| `colorSurfaceVariant` | `agy_surface_variant` | `#1E293B` | Chip non-aktif, input field fill, badge | Subtle grouping |
| `colorOutline` | `agy_outline_hairline` | `#334155` | Hairline border `1dp` & divider dekoratif | Dekoratif (non-teks) |
| `colorOutlineStrong` | `agy_outline_interactive` | `#64748B` | Border input aktif, checkbox/switch off | vs `#111827` = **4.02:1** (>= 3.0:1) |
| `colorTextPrimary` | `agy_text_primary` | `#F8FAFC` | Judul, body text utama, ikon utama | vs `#0B1120` = **17.78:1**, vs `#111827` = **16.95:1**, vs `#1E293B` = **13.86:1** |
| `colorTextSecondary` | `agy_text_secondary` | `#CBD5E1` | Subtitle, URL bookmark, metadata, helper text | vs `#0B1120` = **12.56:1**, vs `#111827` = **11.97:1**, vs `#1E293B` = **9.79:1** |
| `colorPrimary` | `agy_primary` | `#60A5FA` | Primary CTA, progress bar, active toggle, pill accent | vs `#0B1120` = **7.46:1**, vs `#111827` = **7.11:1** |
| `colorOnPrimary` | `agy_on_primary` | `#0B1120` | Teks & ikon di atas `colorPrimary` | vs `#60A5FA` = **7.46:1** |
| `colorPrimaryContainer` | `agy_primary_container` | `#1E3A8A` | Active chip background, selected zoom preset | Container aksen lembut |
| `colorOnPrimaryContainer` | `agy_on_primary_container` | `#DBEAFE` | Teks & ikon di atas `colorPrimaryContainer` | vs `#1E3A8A` = **8.49:1** |
| `colorSuccess` | `agy_success` | `#4ADE80` | Status online/reconnected, sukses salin | vs `#0B1120` = **11.24:1** |
| `colorOnSuccess` | `agy_on_success` | `#052E16` | Teks/ikon di atas `colorSuccess` | vs `#4ADE80` = **10.75:1** |
| `colorSuccessContainer` | `agy_success_container` | `#14532D` | Banner reconnect sukses | Container sukses |
| `colorOnSuccessContainer` | `agy_on_success_container` | `#DCFCE7` | Teks/ikon di atas `colorSuccessContainer` | vs `#14532D` = **9.62:1** |
| `colorWarning` | `agy_warning` | `#FBBF24` | Peringatan WebView lawas (EC-01), Privacy/KeepScreen badge | vs `#0B1120` = **11.08:1** |
| `colorWarningContainer` | `agy_warning_container` | `#78350F` | Banner WebView Lollipop outdated / koneksi tidak stabil | Container peringatan |
| `colorOnWarningContainer` | `agy_on_warning_container` | `#FEF3C7` | Teks/ikon di atas `colorWarningContainer` | vs `#78350F` = **8.63:1** |
| `colorError` | `agy_error` | `#F87171` | Offline error accent, tombol Clear All Data / Delete | vs `#0B1120` = **6.76:1** |
| `colorOnError` | `agy_on_error` | `#450A0A` | Teks/ikon di atas `colorError` | vs `#F87171` = **5.83:1** |
| `colorErrorContainer` | `agy_error_container` | `#7F1D1D` | Banner offline penuh / error validasi form | Container error |
| `colorOnErrorContainer` | `agy_on_error_container` | `#FEE2E2` | Teks/ikon di atas `colorErrorContainer` | vs `#7F1D1D` = **8.39:1** |
| `colorScrim` | `agy_scrim` | `#B3000000` | Backdrop semi-transparan di belakang Bottom Sheet | 70% alpha scrim |

---

## 3. Typography Tokens

Menggunakan sistem font native Android (`sans-serif` / Roboto, dan `monospace` untuk URL sesi atau potongan prompt kode) dengan satuan **`sp`** agar menghormati pengaturan ukuran font aksesibilitas perangkat.

| Token Name | Font Family | Size (`sp`) | Line Height (`sp`) | Weight | Penggunaan |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `typeHeadline` | `sans-serif-medium` | `20sp` | `28sp` | 600 (SemiBold) | Judul Bottom Sheet, judul Overlay Error |
| `typeTitle` | `sans-serif-medium` | `16sp` | `24sp` | 600 (SemiBold) | Judul item Snippet/Bookmark, judul Section Settings |
| `typeBody` | `sans-serif` | `14sp` | `20sp` | 400 (Regular) | Isi teks Snippet, deskripsi Settings, pesan Banner |
| `typeLabel` | `sans-serif-medium` | `14sp` | `20sp` | 500 (Medium) | Label tombol, Chip zoom preset, tab aksi |
| `typeCaption` | `sans-serif` | `12sp` | `16sp` | 400 (Regular) | Metadata URL, versi WebView, timestamp bookmark |
| `typeMono` | `monospace` | `12sp` | `18sp` | 400 (Regular) | Pratinjau URL `antigravity.google.com/...` & perintah singkat |

---

## 4. Spacing, Sizing & Layout Tokens (`dimens.xml`)

Mengikuti grid kelipatan **4dp** dengan target sentuh aksesibilitas minimum **48dp x 48dp**.

| Token Name | Android XML (`dimens.xml`) | Value | Penggunaan |
| :--- | :--- | :--- | :--- |
| `spaceXxs` | `agy_space_xxs` | `4dp` | Jarak ikon ke teks dalam chip/badge, padding progress bar |
| `spaceXs` | `agy_space_xs` | `8dp` | Jarak antar tombol aksi cepat, gap vertikal kompak |
| `spaceSm` | `agy_space_sm` | `12dp` | Padding internal card/banner, jarak antar item list |
| `spaceMd` | `agy_space_md` | `16dp` | Margin horizontal layar, padding Bottom Sheet |
| `spaceLg` | `agy_space_lg` | `24dp` | Jarak antar section di Settings Sheet, header spacing |
| `spaceXl` | `agy_space_xl` | `32dp` | Padding vertikal empty/error state illustration |
| `touchTargetMin` | `agy_touch_target_min` | `48dp` | Ukuran sentuh minimum semua IconButton & Pill |
| `pillHeight` | `agy_pill_height` | `48dp` | Tinggi Quick Control Pill & Expanded Control Bar |
| `progressHeight` | `agy_progress_height` | `3dp` | Tinggi Top Linear Progress Bar di atas WebView |
| `borderHairline` | `agy_border_hairline` | `1dp` | Ketebalan hairline border semua elevated surface |

---

## 5. Corner Radius & Elevation Tokens

| Token Name | Value | Penggunaan |
| :--- | :--- | :--- |
| `radiusSm` | `8dp` | Tombol aksi, input field, badge status |
| `radiusMd` | `12dp` | Card item Snippet/Bookmark, Banner inline |
| `radiusLg` | `20dp` | Sudut atas Bottom Sheet (`topLeft`, `topRight`) |
| `radiusFull` | `999dp` | Quick Control Pill, Chip zoom preset, Drag handle |
| `elevationFlat` | `0dp` | List item di dalam Bottom Sheet (pakai `1dp` hairline border) |
| `elevationBar` | `2dp` | Offline/Warning Banner, Expanded Control Bar |
| `elevationFloating` | `4dp` | Quick Control Pill mengambang (batas maksimum GPU budget) |

---

## 6. Breakpoints & Responsive Layout

| Breakpoint | Lebar Layar (`sw`) | Perilaku Layout |
| :--- | :--- | :--- |
| **Compact (Phone Portrait)** | `< 600dp` | WebView 100% viewport; Bottom Sheet lebar penuh (`match_parent`), tinggi maks 85% layar; Quick Control Bar horizontal scrollable (`HorizontalScrollView`) dengan 1 baris aksi. |
| **Medium (Landscape / Foldable)** | `600dp – 839dp` | WebView 100% viewport; Bottom Sheet dibatasi `maxWidth = 560dp` dan rata tengah; Quick Control Bar memuat semua aksi dalam 1 baris tanpa perlu scroll. |
| **Expanded (Tablet)** | `>= 840dp` | WebView 100% viewport; Bottom Sheet dibatasi `maxWidth = 600dp` rata tengah; Quick Control Pill dapat diparkir di tepi kiri/kanan dengan margin aman `16dp`. |

### Window Insets & Safe Area (API 21–35)
- Gunakan `ViewCompat.setOnApplyWindowInsetsListener` untuk menambahkan padding `systemBars` + `ime` (keyboard) secara dinamis pada container utama agar WebView input field dan Quick Control Pill tidak tertutup status bar, navigation bar (termasuk Edge-to-Edge Android 15 / API 35), atau keyboard virtual.
- Saat **Immersive Mode** aktif, gunakan `WindowInsetsControllerCompat` (kompatibel API 21–35) dengan `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`.

---

## 7. Motion & Timing Tokens

| Token Name | Duration | Interpolator | Penggunaan |
| :--- | :--- | :--- | :--- |
| `motionFast` | `150ms` | `FastOutSlowInInterpolator` | Toggle state, progress bar fade-out, chip selection |
| `motionStandard` | `220ms` | `FastOutSlowInInterpolator` | Expand/collapse Quick Control Pill <-> Bar, Banner slide-in/out |
| `motionSheet` | `250ms` | `DecelerateInterpolator` | Bottom Sheet enter/exit (bawaan `BottomSheetBehavior`) |
| `motionNone` | `0ms` | — | Saat `ANIMATOR_DURATION_SCALE == 0f` (Reduce Motion) |
