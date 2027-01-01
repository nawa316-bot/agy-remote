# AGY Remote — Technical Architecture

Project: `agy-remote` (`proj-41e685d5`)  
Application ID: `com.agy.remote`  
Baseline: PRD v1.0.0 | T-01 | Android API 21–35  
Status: Design baseline; implementasi dan verifikasi perangkat belum dilakukan.

## 1. Tujuan dan batas sistem

AGY Remote adalah aplikasi Android native ringan yang menyediakan shell produktivitas untuk `https://antigravity.google.com/remote`. Layanan Google tetap menjadi sumber kebenaran untuk akun, otorisasi, sesi remote, dan eksekusi perintah. Aplikasi tidak menyediakan backend, proxy, penyimpanan kredensial, ataupun API privat pengganti layanan tersebut.

Prioritas desain: keamanan origin dan autentikasi, kontinuitas dokumen WebView, kompatibilitas API 21, responsivitas UI, kemudian fitur tambahan. Jika terjadi konflik, fitur tambahan tidak boleh mengubah perilaku autentikasi atau mengorbankan sesi remote.

Tidak diperlukan ERD server maupun `openapi.yaml`: tidak ada server atau endpoint milik aplikasi. Kontrak internal Kotlin dan skema penyimpanan lokal di bawah ini merupakan batas integrasi yang relevan.

## 2. Architecture Decision Records

| ADR | Keputusan |
|---|---|
| [ADR-001](ADR-001-ANDROID-FOUNDATION.md) | Kotlin, Gradle, AndroidX, compatibility guards dan single-activity |
| [ADR-002](ADR-002-WEBVIEW-LIFECYCLE.md) | WebView lifecycle, anti-reload, Back, dan recovery |
| [ADR-003](ADR-003-AUTH-SURFACE-COMPATIBILITY.md) | User-Agent, cookie, OAuth dan Surface Compatibility Impact Matrix |
| [ADR-004](ADR-004-SECURITY-BOUNDARY.md) | Navigasi, hardening, file handling dan privacy |
| [ADR-005](ADR-005-STATE-AND-CONNECTIVITY.md) | Persistensi, fitur produktivitas, watchdog dan error state |
| [ADR-006](ADR-006-QUALITY-AND-RELEASE.md) | CI/CD, version parity, R8 dan physical-device gates |

## 3. Komponen dan aliran data

```mermaid
flowchart TD
    A[MainActivity / ViewBinding] --> B[RemoteWebView]
    A --> C[ProductivityController]
    A --> D[ConnectionWatchdog]
    A --> E[WindowPolicy]
    B --> F[RemoteWebViewClient]
    B --> G[RemoteChromeClient]
    F --> H[NavigationPolicy]
    G --> I[FileChooserCoordinator]
    B --> J[DownloadCoordinator]
    C --> K[LocalStateRepository]
    C --> L[ClipboardManager]
    H --> M[Custom Tabs / external browser]
    B --> N[Antigravity Remote / Google services]
    D --> O[Native connectivity banner]
```

WebView dimiliki Activity. Tidak ada Activity/WebView di singleton, object global, repository atau ViewModel. Seluruh operasi WebView dan rendering View berada di main thread. Persistence JSON, flush cookie yang dapat memblokir, dan operasi I/O lain dijadwalkan di luar jalur rendering dengan serialisasi yang sesuai.

## 4. Struktur proyek

```text
agy-remote/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradlew / gradlew.bat
├── gradle/wrapper/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/agy/remote/
│       │   │   ├── MainActivity.kt
│       │   │   ├── contract/RemoteActions.kt
│       │   │   ├── contract/RemoteUiState.kt
│       │   │   ├── core/RemoteWebView.kt
│       │   │   ├── core/RemoteWebViewClient.kt
│       │   │   ├── core/RemoteChromeClient.kt
│       │   │   ├── core/WebViewVersionGuard.kt
│       │   │   ├── core/CookieCoordinator.kt
│       │   │   ├── security/NavigationPolicy.kt
│       │   │   ├── files/FileChooserCoordinator.kt
│       │   │   ├── files/DownloadCoordinator.kt
│       │   │   ├── connectivity/ConnectionWatchdog.kt
│       │   │   ├── data/LocalStateRepository.kt
│       │   │   ├── data/PreferenceStore.kt
│       │   │   ├── model/
│       │   │   └── ui/
│       │   │       ├── ProductivityController.kt
│       │   │       ├── WindowPolicy.kt
│       │   │       ├── QuickControlController.kt
│       │   │       └── sheets/
│       │   └── res/{layout,values,values-night,drawable,xml}/
│       ├── test/java/com/agy/remote/
│       └── androidTest/java/com/agy/remote/
├── tests/
│   ├── workflow_dag_utils.py
│   ├── test_devops_contracts.py
│   └── test_qa_contracts.py
├── .github/workflows/{build.yml,release.yml}
└── docs/{architecture,design,security,qa,devops}/
```

Satu modul `:app` dengan pemisahan package cukup untuk v1.0.0. Hindari framework dependency injection, database server, service permanen, dan abstraction layer yang tidak memiliki konsumen.

## 5. Parallel File Ownership Matrix

| Area | Pemilik tulis tunggal | Konsumen / reviewer |
|---|---|---|
| Root Gradle, wrapper, app Gradle, manifest | Mobile-1 | DevOps, Security, Architect |
| MainActivity, contract/, core/, security/, files/ | Mobile-1 | Mobile-2, Security |
| activity_main.xml, splash, theme, warna dasar dan icon aplikasi | Mobile-1 | UI/UX, Mobile-2 |
| ui/, model/, data/, connectivity/ | Mobile-2 | Mobile-1, Architect |
| layout `sheet_*`, `view_quick_*`, resource `productivity_*` | Mobile-2 | UI/UX |
| Unit test NavigationPolicy dan core | Mobile-1 | Security, QA |
| Unit test persistence, connectivity dan productivity | Mobile-2 | QA |
| app/proguard-rules.pro, workflows dan helper DAG | DevOps | Mobile-1, Architect |
| tests/test_devops_contracts.py | DevOps | QA |
| tests/test_qa_contracts.py, docs/qa/ | QA | Security, Architect |
| docs/design/ | UI/UX | Mobile-1, Mobile-2 |
| docs/security/ | Security | Architect |
| docs/architecture/ | Architect | Seluruh tim |

Pemilik integrasi MainActivity adalah Mobile-1. Mobile-2 menyerahkan implementasi controller, bukan patch paralel terhadap MainActivity. Perubahan simbol kontrak dikoordinasikan dahulu dengan Architect. Mobile-1 dan DevOps menyepakati referensi `proguard-rules.pro` sebelum build release.

## 6. Kontrak integrasi Kotlin

Kontrak berikut merupakan spesifikasi, bukan implementasi fitur. Mobile-1 membuat simbol publik sebelum integrasi T-04.

```kotlin
interface RemoteActions {
    fun goBack(): Boolean
    fun goForward(): Boolean
    fun reloadByUser()
    fun openHome()
    fun openBookmark(url: String): Boolean
    fun setTextZoom(percent: Int)
    fun retryMainFrame()
    fun clearCache()
    fun resetSession()
    fun openRemoteInBrowser(): Boolean
}

enum class ConnectionState { UNKNOWN, ONLINE, OFFLINE }
enum class PageState { INITIAL, LOADING, READY, MAIN_FRAME_ERROR, RENDERER_LOST }

data class RemoteUiState(
    val pageState: PageState,
    val connection: ConnectionState,
    val progress: Int,
    val canGoBack: Boolean,
    val canGoForward: Boolean,
    val bookmarkableUrl: String?,
    val providerWarning: Boolean
)
```

- `goBack` dan `goForward` mengembalikan `true` hanya jika navigasi benar-benar dimulai.
- `openBookmark` memvalidasi ulang URL melalui NavigationPolicy. Nilai `false` berarti tidak ada navigasi yang dilakukan.
- `reloadByUser` hanya untuk aksi eksplisit; tidak dipanggil dari perubahan konfigurasi atau callback jaringan.
- `retryMainFrame` hanya mengulang navigasi GET yang aman menuju URL remote tervalidasi. Jangan replay POST atau data formulir.
- `bookmarkableUrl` bernilai null di luar origin remote, termasuk halaman autentikasi, error, atau URL yang tidak aman disimpan.
- `openRemoteInBrowser` membuka URL beranda publik yang tetap, bukan redirect OAuth yang direkonstruksi aplikasi.
- `resetSession` dipanggil setelah konfirmasi pengguna dan menyelesaikan pembersihan secara terkoordinasi sebelum membuka dokumen baru.
- `ProductivityController` menerima `RemoteActions` dan state immutable. Ia tidak menerima akses langsung ke CookieManager, WebViewClient, atau isi DOM.
- `ConnectionWatchdog` hanya melaporkan status; keputusan menampilkan overlay atau retry tetap pada Activity.

## 7. Kontrak layout dan UI

ViewBinding `ActivityMainBinding` menyediakan host `remoteContainer`, `topProgress`, `connectionBanner`, `errorContainer`, dan `quickControlHost`. Mobile-1 membuat host, Mobile-2 mengisi fitur produktivitas. T-02 dapat menyempurnakan dimensi, ikon, typography dan token tanpa mengganti fungsi host.

- Konten utama hanya satu WebView aktif. Tidak ada WebView tersembunyi untuk login, preload atau polling.
- Splash selesai ketika sumber daya UI lokal siap, bukan ketika jaringan berhasil.
- Overlay penuh hanya untuk kegagalan dokumen utama yang tidak dapat digunakan; banner jaringan tidak boleh memusnahkan dokumen aktif.
- Insets status bar, navigation bar, display cutout dan IME dihormati melalui AndroidX WindowInsetsCompat, termasuk API 35 edge-to-edge.
- Target sentuh minimal 48dp, deskripsi aksesibilitas, dukungan scaling font, kontras teks normal 4.5:1 serta teks besar/ikon 3:1.
- Pull-to-refresh default OFF. Quick pill tidak memasang gesture listener global pada WebView.
- V1 tidak memerlukan injeksi CSS atau JavaScript. Jika kelak ada polish opt-in, wajib ADR tambahan: scope origin remote yang tepat, tanpa `!important` global, tanpa selektor privat, tanpa modifikasi iframe atau dialog auth, serta guard isolasi modul. Tidak ada framework CSS pihak ketiga dalam baseline ini.

## 8. Konvensi dan error handling

- Kotlin idiomatis; kelas PascalCase, fungsi/properti camelCase, konstanta UPPER_SNAKE_CASE, resource snake_case.
- NavigationPolicy dan validator data bersifat pure Kotlin sehingga dapat diuji tanpa Android runtime.
- Validation error dikembalikan sebagai hasil eksplisit; error sistem diterjemahkan menjadi status UI yang dapat ditindaklanjuti.
- Tidak ada catch kosong, `!!` pada data eksternal, network polling agresif, hardcoded secret, atau pencatatan URL sensitif.
- Log debug hanya memuat kategori kejadian, SDK, versi provider, dan kode error yang disanitasi. Tidak mencatat cookie, query, fragment, prompt, teks clipboard, atau nama file privat.
- Gunakan application context hanya untuk dependency non-UI yang tidak menyimpan Activity.

## 9. Traceability

| PRD | Keputusan | Verifikasi |
|---|---|---|
| AC-01, EC-01 | ADR-001 | Gradle, lint NewApi, SM-01 |
| AC-02, EC-04 | ADR-003 | NavigationPolicy tests, SM-02..03 |
| AC-03, EC-06 | ADR-002 | Manifest, lifecycle tests, SM-04 |
| AC-04 | ADR-002, ADR-005 | Gesture tests, SM-05 |
| AC-05 | ADR-005 | Repository JVM tests, SM-06 |
| AC-06, EC-02 | ADR-002, ADR-005 | Error reducer tests, SM-07 |
| AC-07 | ADR-005 | Window policy tests, SM-08 |
| AC-08, EC-03, EC-05 | ADR-004 | Security tests, SM-03 dan SM-09 |
| AC-09 | T-02 dan kontrak UI | Contrast tests, SM-05 |
| AC-10 | ADR-006 | CI, release metadata dan SM-10 |

## 10. Definition of Done dan review

T-01 menyediakan kontrak desain. T-03..T-07 menyediakan implementasi dan bukti. Review Architect memerlukan kesesuaian PRD, parity simbol ADR-to-code, tidak ada stub lama, negative tests, unit tests, lint, build, dan hasil audit Security. Perubahan kontrak wajib memperbarui ADR dan pengujian pada PR yang sama. Tidak ada release approval berdasarkan pemeriksaan statis saja.
