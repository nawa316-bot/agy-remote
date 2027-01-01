# QA Report — AGY Remote (`agy-remote`)

**Proyek:** `proj-41e685d5`  
**Versi:** 1.0.0  
**Tanggal:** 2026-01-01  
**Role:** QA Tester  
**Status:** Static Contract Test Suite PASS (25/25 pada `tests/test_qa_contracts.py`); Physical-Device Smoke Matrix Gate #2 Pending Manual

---

## 1. Ringkasan Eksekusi

- **Suite QA:** `tests/test_qa_contracts.py` (Python 3 stdlib `unittest`)
- **Command:** `python3 -m unittest discover -s tests -v`
- **Hasil:** `exit=0` — 25 test method pada `tests/test_qa_contracts.py` seluruhnya PASS (0 fail, 0 error). Suite `tests/test_security_contracts.py` dijalankan pada perintah discover yang sama (detail pada `docs/security/SECURITY_AUDIT.md`).
- **Cakupan:** AC-01..AC-10, EC-01..EC-06, API 21 runtime guards, WCAG 2.1 AA contrast (Light & Dark), WebView security hardening, version parity contract, larangan performance anti-pattern.
- **Batasan Sandbox:** Android SDK/Gradle, emulator/perangkat fisik, dan akses live ke `antigravity.google.com` tidak tersedia. JVM unit test (`./gradlew testDebugUnitTest`), Android Lint, dan live OAuth/WebView integration diverifikasi di CI/CD dan Gate #2.

---

## 2. Matriks Cakupan AC/EC

| ID | Deskripsi | Test Method | Status |
| :--- | :--- | :--- | :--- |
| AC-01 | API 21 compatibility (`minSdk=21`, `compileSdk=35`, `targetSdk=35`, runtime guards) | `test_ac01_gradle_sdk_versions`, `test_ac01_api21_runtime_guards_present` | PASS |
| AC-02 | Remote core launch & allowlist | `test_ac02_remote_url_and_webview_settings`, `test_ac02_domain_allowlist` | PASS |
| AC-03 | No reload on config change | `test_ac03_config_changes` | PASS |
| AC-04 | Pull-to-Refresh default OFF & scroll isolation | `test_ac04_pull_to_refresh_default_off` | PASS |
| AC-05 | Quick Control, Snippets, Bookmarks persistence | `test_ac05_productivity_files_and_persistence` | PASS |
| AC-06 | Connection Watchdog & custom error state | `test_ac06_connection_watchdog_and_error_state` | PASS |
| AC-07 | Keep Screen On & Privacy Shield | `test_ac07_keep_screen_on_and_privacy_shield` | PASS |
| AC-08 | WebView security hardening | `test_ac08_webview_security_hardening`, `test_ac08_navigation_policy_blocks_dangerous_schemes`, `test_ac08_no_hardcoded_secrets_and_cleartext_disabled` | PASS |
| AC-09 | WCAG AA contrast (Light & Dark) | `test_ac09_wcag_aa_light_theme`, `test_ac09_wcag_aa_dark_theme` | PASS |
| AC-10 | CI/CD & version parity contract | `test_ac10_version_parity_and_ci_contract` | PASS (workflow `.github` belum ada di sandbox; parity check aktif saat file tersedia) |
| EC-01 | Outdated WebView banner | `test_ec01_outdated_webview_guard` | PASS |
| EC-02 | Sub-resource error tidak mengganti main frame | `test_ec02_subresource_error_does_not_replace_main_frame` | PASS |
| EC-03 | External untrusted URL / scheme injection | `test_ec03_external_untrusted_url_and_scheme_injection` | PASS |
| EC-04 | OAuth fallback Custom Tabs, no bypass | `test_ec04_oauth_fallback_custom_tabs_no_bypass` | PASS |
| EC-05 | File chooser cancel callback | `test_ec05_file_chooser_cancel_callback` | PASS |
| EC-06 | Sheet Back & rotation | `test_ec06_sheet_back_and_rotation` | PASS |
| API 21 | No blur/heavy drawables | `test_api21_no_blur_or_heavy_drawables` | PASS |
| Security | Manifest hardening | `test_manifest_hardening` | PASS |
| UX | Quick Control & sheets strings | `test_quick_control_and_sheets_strings` | PASS |
| Unit Tests | JVM unit test suite presence | `test_unit_test_suite_presence` | PASS |

**Total:** 25 test method, 25 PASS.

---

## 3. WCAG 2.1 AA Contrast Verification

Rasio kontras dihitung terprogram dari token warna produksi (`app/src/main/res/values/colors.xml` dan `values-night/colors.xml`) menggunakan formula relative luminance WCAG 2.1.

- **Light Theme:** seluruh pasangan teks >= 4.5:1; pasangan ikon/komponen UI >= 3.0:1.
- **Dark Theme:** seluruh pasangan teks >= 4.5:1; pasangan ikon/komponen UI >= 3.0:1.
- **Catatan:** `agy_outline_hairline` adalah border dekoratif 1dp, bukan pembawa informasi teks; tidak diwajibkan 3:1.

---

## 4. Physical-Device Smoke Matrix — Gate #2 (Handoff Manual)

**Status:** Pending manual execution pada perangkat fisik.  
**Perangkat target:** minimal 1 perangkat Android 5.0–7.0 (API 21–24) dan 1 perangkat Android 13–15 (API 33–35).

| ID | Skenario | Perangkat/API | Langkah | Expected | Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| SM-01 | Install & launch | API 21 (Lollipop) | Install APK debug/release, buka app | Splash tampil, tidak crash, WebView memuat `https://antigravity.google.com/remote` | Pending |
| SM-02 | Outdated WebView banner (EC-01) | API 21–23 dengan WebView lawas / mock null | Jalankan app | Banner non-blocking `providerWarningBanner` tampil; app tetap mencoba memuat halaman | Pending |
| SM-03 | Google OAuth live + fallback (EC-04) | API 21 & API 35 | Login ke `accounts.google.com`; jika ditolak, tap "Buka Login di Browser" | Login berhasil atau fallback Custom Tabs terbuka; tidak ada bypass CAPTCHA | Pending |
| SM-04 | Remote control core | API 21 & API 35 | Uji WebSocket/SSE, JS alert/confirm/prompt, clipboard, upload/download | Semua fungsi remote berjalan; file chooser & download berfungsi | Pending |
| SM-05 | Rotasi & keyboard (AC-03) | API 21 & API 35 | Buka sesi, putar layar, buka/tutup keyboard | Tidak ada reload Activity/WebView; sesi utuh | Pending |
| SM-06 | Offline/online & subresource error (EC-02, AC-06) | API 21 & API 35 | Aktifkan airplane mode, matikan, picu subresource gagal | Banner offline + Retry; subresource error tidak mengganti main frame | Pending |
| SM-07 | Quick Control, Snippets, Bookmarks (AC-05) | API 21 & API 35 | Tambah/edit/hapus snippet, copy, simpan bookmark, restart app | Data persisten; clipboard bekerja; bookmark dapat dibuka | Pending |
| SM-08 | Keep Screen On & Privacy Shield (AC-07) | API 21 & API 35 | Toggle kedua fitur, cek Recents & screenshot | Layar tetap menyala; Recents blur/blank; screenshot diblokir | Pending |
| SM-09 | Security: external link & scheme (EC-03, AC-08) | API 21 & API 35 | Klik link eksternal, uji `javascript:`, `file://`, `intent://` | Link eksternal sah buka browser; skema berbahaya diblokir | Pending |
| SM-10 | File chooser cancel (EC-05) | API 21 & API 35 | Buka file chooser, tekan Cancel/Back | Callback `onReceiveValue(null)` dipanggil; upload berikutnya tidak macet | Pending |
| SM-11 | Sheet Back & rotation (EC-06) | API 21 & API 35 | Buka Settings/Snippets sheet, tekan Back, putar layar | Sheet tertutup dulu; WebView tidak reload | Pending |
| SM-12 | Smooth 60fps & scroll isolation (AC-04) | API 21 & API 35 | Scroll halaman remote, buka Quick Control, aktifkan PTR | Tidak ada jank/blur; PTR default OFF; scroll internal tidak bentrok | Pending |
| SM-13 | Release APK R8/ProGuard | API 21 & API 35 | Install release APK, ulangi SM-01..SM-04 | Tidak ada crash R8/ProGuard; WebView & bridge tetap berfungsi | Pending |
| SM-14 | Permission deny di WebView (Security L-04) | API 21 & API 35 | Buka halaman yang meminta kamera/mikrofon/geolokasi | `onPermissionRequest` -> `deny()`, `onGeolocationPermissionsShowPrompt` -> `invoke(origin, false, false)`; tidak ada prompt izin OS muncul | Pending |
| SM-15 | FLAG_SECURE pada OAuth + SAF file chooser (Security M-01) | API 21 & API 35 | Aktifkan Privacy Shield, buka `accounts.google.com`, coba screenshot/Recents; lalu buka file chooser | Screenshot & Recents diblokir pada halaman OAuth; `allowContentAccess=true` tidak merusak pemilihan file via SAF | Pending |

---

## 5. Bug Report

- **Critical:** 0 (static contract)
- **Major:** 0 (static contract)
- **Minor:** 0
- **Catatan:** Bug fungsional/live hanya dapat dikonfirmasi pada Gate #2. Gunakan `bug-report-template.md` untuk setiap temuan.

---

## 6. Rekomendasi & Release Sign-off

- **Static Contract:** PASS — siap sebagai gerbang pertama CI.
- **Release Sign-off:** **Belum diberikan** sampai Physical-Device Smoke Matrix Gate #2 (SM-01..SM-15) selesai dan 0 bug Critical/Major.
- **Tindak lanjut:**
  1. Jalankan `python3 -m unittest discover -s tests -v` di CI.
  2. Jalankan `./gradlew testDebugUnitTest lintDebug assembleDebug` di CI.
  3. Eksekusi SM-01..SM-15 pada perangkat fisik dan lampirkan bukti (screenshot/log).
  4. Verifikasi `.github/workflows/release.yml` version parity saat workflow tersedia.

---

## 7. Jawaban untuk Architect

- **Hasil pengujian aktual:** 25/25 test method pada `tests/test_qa_contracts.py` PASS (`python3 -m unittest discover -s tests -v`, `exit=0`).
- **Cakupan AC/EC:** AC-01..AC-10 dan EC-01..EC-06 tercakup oleh test method di §2.
- **Belum dapat diverifikasi di sandbox:** API 21 runtime nyata, integrasi WebView live, Google OAuth live, upload/download nyata, performa 60fps, dan R8/ProGuard release build. Semua tercantum di Smoke Matrix Gate #2 (SM-01..SM-15).

---

## 8. Handoff Security-Engineer (Terakomodasi di Gate #2)

| Temuan | Skenario | Status |
| :--- | :--- | :--- |
| L-04 — PermissionRequest camera/mic/geolocation harus DENY | SM-14 | Pending (perangkat fisik) |
| M-01 — FLAG_SECURE aktif saat Privacy Shield ON pada `accounts.google.com` | SM-15 | Pending (perangkat fisik) |
| `allowContentAccess=true` tidak merusak SAF file chooser | SM-15 | Pending (perangkat fisik) |

Verifikasi statis untuk ketiga item di atas sudah tercakup oleh `test_ac07_keep_screen_on_and_privacy_shield`, `test_ac08_webview_security_hardening`, dan `test_ec05_file_chooser_cancel_callback` (PASS).
