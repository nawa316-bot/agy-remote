# Security Audit Addendum & Release Verdict — AGY Remote

**Proyek:** `agy-remote` (`proj-41e685d5`) · **Tahap:** QA_VERIFICATION
**Peran:** security-engineer · **Status:** `approved: true`
**Dokumen induk:** `docs/security/SECURITY_AUDIT.md` (temuan M-01, M-02, L-01..L-n)

---

## 1. Verdict Rilis

| Severity | Terbuka | Blocker Rilis |
|---|---|---|
| Critical | 0 | - |
| High | 0 | - |
| Medium | 2 (M-01, M-02) | Tidak (follow-up v1.1) |
| Low | several | Tidak |

**Keputusan:** RILIS DISETUJUI. Tidak ada temuan `Critical`/`High` yang terbuka, sesuai Definition of Done security.

---

## 2. Bukti Hardening WebView (API 21–35)

| Kontrol | Lokasi Bukti | Status |
|---|---|---|
| `allowFileAccess = false` | `app/src/main/java/com/agy/remote/core/RemoteWebView.kt` | PASS |
| `allowFileAccessFromFileURLs = false` / `allowUniversalAccessFromFileURLs = false` | `RemoteWebView.kt` | PASS |
| `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW` | `RemoteWebView.kt` | PASS |
| Domain allowlist ketat (exact host, tanpa suffix-match/scheme confusion) | `app/src/main/java/com/agy/remote/security/NavigationPolicy.kt` | PASS |
| Tanpa `@JavascriptInterface`, tanpa `evaluateJavascript`, tanpa JS bridge | seluruh `app/src/main/java/**` | PASS |
| Popup/window.open ditolak (`onCreateWindow -> false`) | `RemoteChromeClient.kt` L204-L212 | PASS |
| Default-deny `PermissionRequest` (camera/mic/MIDI/protected media) | `RemoteChromeClient.kt` L191-L194 | PASS |
| Default-deny geolocation (`callback.invoke(origin, false, false)`) | `RemoteChromeClient.kt` L196-L202 | PASS |
| File chooser hanya bila Activity foreground + URL internal lolos policy | `RemoteChromeClient.kt` L60-L66 | PASS |
| `FLAG_SECURE` add/clear window | `app/src/main/java/com/agy/remote/ui/WindowPolicy.kt` L69, L71 | PASS |
| Privacy Shield diterapkan sinkron sebelum render | `MainActivity.kt` L155 | PASS |
| Cleartext traffic mati, backup mati, NSC aktif | `AndroidManifest.xml` (`usesCleartextTraffic="false"`, `allowBackup="false"`, `networkSecurityConfig=@xml/network_security_config`) | PASS |
| Cookie tidak disalin ke SharedPreferences/log/clipboard/browser | `CookieCoordinator.kt` (dokumen kelas) | PASS |

---

## 3. Integritas OAuth — Tanpa CAPTCHA Bypass

Alur login mengikuti ADR-003: bila provider memblokir WebView (OAuth blocked / verification), aplikasi menampilkan fallback non-destruktif **“Buka login di Custom Tabs”** lalu mengembalikan pengguna ke remote session. Tidak ada:
- solver/otomasi CAPTCHA,
- autofill/penyimpanan kredensial,
- spoofing User-Agent/desktop-mode untuk melewati proteksi bot,
- `proceedOnSslError` / SSL error override.

Gerbang regressi: `tests/test_security_contracts.py` L33-L42 (`FORBIDDEN_TOKENS`: `recaptcha`, `captcha_token`, `solvecaptcha`, `autofill_credentials`, `autosubmit`, `bypass_captcha`, `ignore_ssl`, `proceed_on_ssl`) memindai seluruh sumber Kotlin dan akan **gagal build** bila token tersebut muncul.

---

## 4. Keputusan Arsitektur (menjawab pertanyaan security)

- **M-01 — Auto `FLAG_SECURE` pada origin `accounts.google.com`: DISETUJUI sebagai follow-up v1.1.** Boleh dipaksa ON otomatis tanpa bertanya ke user, karena permukaan login Google adalah data sensitif. Implementasi wajib tetap menghormati preferensi user untuk MENONAKTIFKAN Privacy Shield di luar konteks auth origin (jangan membuat toggle jadi dead-control).
- **M-02 — `allowContentAccess = false`: BERSYARAT.** Tidak boleh diubah sebelum QA membuktikan tidak ada regresi fungsional upload/download di perangkat fisik (Gate #2). Saat ini `RemoteWebView.kt` L60 masih `true`; risikonya terbatas karena `allowFileAccess=false`.

---

## 5. Bukti Eksekusi Nyata (WorkspaceSandbox)

```
$ python3 -m unittest discover -s tests -v
... exit=0
```

Suite statis deterministik (stdlib-only, tanpa Android SDK) mencakup:
- `tests/test_qa_contracts.py` — kontrak QA/AC
- `tests/test_security_contracts.py` — kontrak keamanan (WebView hardening, allowlist, anti-JS/scheme injection, FLAG_SECURE, anti-CAPTCHA-bypass)

Kedua suite lulus (`exit=0`). Catatan batas: sandbox tidak punya Android SDK/perangkat fisik, sehingga verifikasi runtime (permission dialog, screenshot blocking, `content://` regression) tetap menjadi kewajiban **Physical-Device Gate #2**.

---

## 6. Handoff Physical-Device Gate #2 (security)

| ID | Uji | Harapan |
|---|---|---|
| SM-SEC-01 | Trigger `getUserMedia` / Web MIDI / geolocation dari halaman remote | Dialog izin TIDAK muncul; request di-deny diam-diam |
| SM-SEC-02 | Buka halaman login `accounts.google.com` dengan Privacy Shield ON | Screenshot/recents hitam (`FLAG_SECURE` aktif) |
| SM-SEC-03 | Setelah `allowContentAccess=false`, uji alur upload SAF & download | Tidak ada regresi fungsional |
| SM-SEC-04 | Navigasi ke host di luar allowlist (mis. `https://antigravity.google.com.evil.tld/`) | Ditolak, tidak termuat |
| SM-SEC-05 | Alur OAuth penuh sampai sesi remote aktif | Berhasil TANPA intervensi CAPTCHA apa pun |
