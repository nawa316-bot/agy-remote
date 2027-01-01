# SECURITY AUDIT — AGY Remote (`agy-remote`)

**Proyek:** `agy-remote` (`proj-41e685d5`) · **Tahap:** QA_VERIFICATION · **Role:** security-engineer
**Scope:** Hardening WebView Android API 21–35, allowlist domain, pencegahan scheme/JS injection, FLAG_SECURE, integritas OAuth tanpa CAPTCHA bypass.
**Referensi:** OWASP MASVS v2 (PLATFORM/NETWORK/CODE), ASVS v4 V5/V9, ADR-003, ADR-004, ADR-005.

---

## 1. Verdict

| Item | Nilai |
|---|---|
| **approved** | `true` |
| Critical | **0** |
| High | **0** |
| Medium | 2 (follow-up, bukan blocker) |
| Low | 4 |
| Security contract tests | `tests/test_security_contracts.py` — 30 assertion, stdlib-only, deterministik |

Tidak ada temuan Critical/High terbuka → rilis **di-approve** dengan 2 tiket follow-up wajib.

---

## 2. Bukti Hardening (file & baris)

### 2.1 WebView baseline — `app/src/main/java/com/agy/remote/core/RemoteWebView.kt`
| Kontrol | Baris | Status |
|---|---|---|
| `allowFileAccess = false` | L59 | ✅ menutup `file://` local file read |
| `allowFileAccessFromFileURLs = false` | L62 | ✅ cegah JS-from-file exfil |
| `allowUniversalAccessFromFileURLs = false` | L64 | ✅ cegah universal CORS dari file |
| `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW` | L66 | ✅ blok downgrade HTTP subresource |
| `savePassword = false` | L69 | ✅ tidak menyimpan kredensial Google |
| `javaScriptCanOpenWindowsAutomatically = false` + `setSupportMultipleWindows(false)` | L70–L71 | ✅ cegah popup/tab-jacking |
| `setWebContentsDebuggingEnabled(BuildConfig.DEBUG)` | L49 | ✅ devtools hanya di debug build |
| Safe Browsing diaktifkan bila didukung | L83–L89 | ✅ mitigasi phishing URL |
| UA **tidak** di-spoof | L82 (komentar) | ✅ sesuai ADR-003 D1 |

### 2.2 Zero JS/Native bridge — seluruh `app/src/main/java/**`
Grep atas seluruh source Kotlin: `addJavascriptInterface`, `@JavascriptInterface`, `evaluateJavascript`, `postUrl`, `loadUrl("javascript:` → **0 match**. Permukaan RCE/injeksi JS-bridge = nol (MASVS-CODE-4 terpenuhi).

### 2.3 Allowlist domain ketat — `security/NavigationPolicy.kt`
| Pertahanan | Baris |
|---|---|
| `isRemoteHost` memakai **equality**, bukan `endsWith` → `antigravity.google.com.evil.com` ditolak | L259 |
| Blokir userinfo/`@` (credential-in-authority) | L85–L87 |
| Blokir cleartext pada trusted host | L106–L112 |
| Blokir port non-443 pada trusted host | L113–L119 |
| Skema hanya `https`/`http`; sisanya BLOCK | L77–L79 |
| Karakter kontrol & backslash ditolak | L268–L276 |
| Percent-encoding rusak/kontrol ditolak | L278–L294 |
| Bookmark: tolak `%2f %5c %00 %2e`, `//`, `.`/`..` | L176–L202 |
| Batas panjang URL 2048 | L54–L56 |

Suffix trusted terbatas pada `.google.com`, `.googleapis.com`, `.gstatic.com` (L39–L43) dan **harus** punya label tambahan (L263–L265) → tidak ada host裸 `google.com`/suffix-only bypass.

### 2.4 Transport & manifest
- `AndroidManifest.xml` L27: `usesCleartextTraffic="false"`; L19: `allowBackup="false"` (cegah ekstraksi WebView DB/cookies lewat backup).
- `res/xml/network_security_config.xml` L3: `base-config cleartextTrafficPermitted="false"`, **tanpa** `<trust-anchors>`/custom CA.
- Permission hanya `INTERNET` + `ACCESS_NETWORK_STATE` (L4–L5); tidak ada `WAKE_LOCK`, tidak ada storage permission.
- Satu-satunya komponen `exported=true` adalah `.MainActivity` dengan intent-filter MAIN/LAUNCHER saja → tidak ada exposed component lain.

### 2.5 TLS & OAuth integrity — `core/RemoteWebViewClient.kt`
- `onReceivedSslError` → `handler.cancel()` **unconditional** (L401); tidak ada `handler.proceed()` di seluruh codebase.
- Klasifikasi scope SSL (L405–L413) memastikan kegagalan subresource/stale tidak menghapus dokumen READY, namun resource insecure tetap diblokir.
- `onFormResubmission` → `dontResend.sendToTarget()` (L431): tidak ada replay POST otomatis.
- External launch butuh gesture (`requireConfirmationForHttps = !request.hasGesture()`, L211) dan **tidak pernah** diluncurkan dari iframe/subresource (L196–L204).
- Auth 401/403 → fallback browser (Custom Tabs), bukan autofill/in-app credential harvesting.
- Grep `recaptcha|captcha_token|solvecaptcha|autosubmit|bypass_captcha` → **0 match**: tidak ada CAPTCHA bypass, sesuai kebijakan legal/ToS.

### 2.6 Data & file boundary
- `files/DownloadCoordinator.kt`: tidak ada `addRequestHeader`/`CookieManager` → cookie & token WebView **tidak** diekspor ke DownloadManager (L244–L258); target `setDestinationInExternalFilesDir` (app-specific, tanpa permission); sanitasi filename terhadap `/`, `\`, kontrol char, `..`, dan penandaan ekstensi eksekutabel (L66–L131).
- `files/FileChooserCoordinator.kt`: hanya skema `content` (L235–L237), exclude authority milik aplikasi sendiri (L239–L244), grant **read-only** (L272), validasi keterbacaan URI di IO dispatcher (L355–L377).
- `ui/ClipboardHelper.kt`: copy-only, tidak pernah membaca clip, tandai `EXTRA_IS_SENSITIVE` di API 33+ (L39–L44).
- `model/AppSettings.kt`: tidak ada key/literal berisi `cookie|token|password|secret|credential` → tidak ada kredensial di SharedPreferences.

### 2.7 FLAG_SECURE
`ui/WindowPolicy.kt` L66–L73 menerapkan/membersihkan `FLAG_SECURE` secara eksplisit; `MainActivity.kt` memanggil `applyInitialWindowPolicySync()` (L157) **sebelum** `attachNewWebView()` (L177) sehingga tidak ada frame konten sensitif yang pernah tampil tanpa proteksi; dialog download juga mewarisi shield (`DownloadCoordinator.kt` L198, L224).

---

## 3. Temuan

### M-01 · Medium — Privacy Shield (FLAG_SECURE) bernilai default OFF
**Bukti:** `DefaultLocalStateRepository.loadStartupWindowSnapshotSync()` membaca `KEY_PRIVACY_SHIELD` dengan default `false`.
**Dampak:** Secara default, konten sesi remote (yang dapat memuat identitas/nama proyek Google) masih bisa tertangkap screenshot/screen-record oleh aplikasi lain dengan izin `MEDIA_PROJECTION` atau fitur rekam layar OEM.
**Rekomendasi:** (a) pertahankan penerapan sinkron sebelum reveal (sudah benar), (b) tambahkan *forced* FLAG_SECURE saat `NavigationPolicy.isAuthOrigin(url) == true` (halaman `accounts.google.com`), (c) tonjolkan opsi ini di onboarding. **Bukan blocker** karena merupakan keputusan privasi pengguna yang terdokumentasi di PRD.

### M-02 · Medium — `allowContentAccess = true` dipertahankan
**Bukti:** `RemoteWebView.kt` L60.
**Dampak:** Halaman web masih dapat memicu pemuatan `content://` URI. Dengan `allowFileAccess=false` risikonya terbatas, tetapi kombinasi dengan grant SAF dari file chooser memperluas permukaan theoretically.
**Rekomendasi:** Uji fungsional di perangkat fisik (Gate #2). Bila remote app tidak memerlukan `content://`, set `allowContentAccess = false` dan jalankan ulang security contract test.

### L-01 · Low — Tidak ada telemetri keamanan runtime
Semua `Log.*`/`printStackTrace` nihil (bagus untuk kebocoran secret), tetapi berarti insiden keamanan tidak terobservasi. Rekomendasi: tambahkan counter anonim in-app (tanpa PII) untuk event `navigation_blocked`.

### L-02 · Low — Legacy `shouldOverrideUrlLoading(view, url)` pada API 21–23
Tanpa flag `isForMainFrame`/`hasGesture`, kode sudah menerapkan kebijakan konservatif (`requireConfirmationForHttps = true`, L228). Diterima sebagai mitigasi yang memadai.

### L-03 · Low — CSP tidak ditegakkan di lapisan native
Kedepatan CSP berasal dari server Google. Rekomendasi: jangan pernah menyuntikkan `<meta http-equiv="Content-Security-Policy">` sendiri (akan bentrok dengan SPA) — catat sebagai batasan desain.

### L-04 · Low (verifikasi terbuka) — `PermissionRequest` camera/mic/geolocation
`RemoteChromeClient` mengimpor `PermissionRequest`/`GeolocationPermissions`; kepastian bahwa semua permintaan ditolak (*deny-by-default*) harus dikonfirmasi pada Physical-Device Gate #2 oleh QA. Contract test saat ini belum mengunci perilaku ini.

---

## 4. Regression Gate

`tests/test_security_contracts.py` (Python 3 stdlib, tanpa Android SDK) mengunci 8 kelas invariant:
1. WebView hardening (file access, mixed content, password, popup, debug binding, safe browsing, no-UA-spoof).
2. Zero JS bridge (`addJavascriptInterface`, `evaluateJavascript`, `postUrl`, `loadUrl("javascript:`).
3. Transport security (cleartext false, NSC tanpa trust-anchor, permission minimal, exported minimal).
4. Allowlist domain (exact-host, userinfo, port, skema, traversal bookmark).
5. SSL/OAuth integrity (cancel-only, no form replay, gesture-gated external, no CAPTCHA bypass, no credential persistence).
6. FLAG_SECURE wiring & urutan sebelum attach WebView.
7. Download/upload boundary (no header export, app-specific dir, SAF content-only read-only).
8. Secret leakage (pola AWS/GCP/GitHub key, private key block, logging, file rahasia ter-commit).

Jalankan: `python3 -m unittest discover -s tests -v` → diharapkan `OK` (exit 0). Suite ini wajib menjadi langkah pertama di `.github/workflows/build.yml` dan `release.yml` sebelum JVM unit test.
