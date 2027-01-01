# ADR-006 — CI/CD, Version Parity, R8 dan Verification Gates

Status: Kontrak desain untuk T-06 dan T-07  
Referensi: AC-10, R-02, R-04, PRD §9

## 1. Keputusan pipeline

Workflow `build.yml` memverifikasi push dan pull request. Workflow `release.yml` diluncurkan oleh tag SemVer `vMAJOR.MINOR.PATCH` yang disetujui. Tidak ada auto-commit perubahan versi oleh CI. Tag dan metadata artefak harus identik sebelum publish.

```text
build.yml
  contracts -> unit -> lint -> assemble-debug

release.yml
  contracts -> unit -> lint -> assemble-release -> verify-metadata -> publish
```

Boleh menggabungkan langkah menjadi job yang lebih sedikit untuk efisiensi hanya bila urutan gate, least privilege dan kontrak pengujian diperbarui secara bersamaan. Jangan menganggap hasil workflow build yang berjalan terpisah otomatis menjadi prasyarat release.

## 2. Concurrency dan permissions seluruh workflow

| Workflow | concurrency.group | cancel-in-progress | Default permissions |
|---|---|---|---|
| build.yml | `build-${{ github.workflow }}-${{ github.ref }}` | true | `contents: read` |
| release.yml | `release-${{ github.workflow }}-${{ github.ref }}` | false | `contents: read` |

Gunakan default deny untuk izin lain. Tidak ada `write-all`, `pull_request_target` dengan kode tidak tepercaya, atau publish dengan token berizin tulis dalam job build PR.

### Per-job permissions matrix

| Workflow | Job ID | needs | Permissions efektif |
|---|---|---|---|
| build | contracts | — | contents: read |
| build | unit | contracts | contents: read |
| build | lint | unit | contents: read |
| build | assemble-debug | lint | contents: read |
| release | contracts | — | contents: read |
| release | unit | contracts | contents: read |
| release | lint | unit | contents: read |
| release | assemble-release | lint | contents: read |
| release | verify-metadata | assemble-release | contents: read |
| release | publish | verify-metadata | contents: write |

Izin tambahan hanya berdasarkan kebutuhan yang terdokumentasi. Job publish menggunakan artefak yang telah diverifikasi, bukan rebuild. Environment release diproteksi dan memerlukan persetujuan bukti Gate #2 sebelum distribusi publik. Jika mekanisme persetujuan environment tidak tersedia, simpan artefak sebagai kandidat internal dan lakukan handoff manual; jangan memublikasikan otomatis tanpa bukti.

## 3. Automated gates

Urutan pemeriksaan:

1. `python3 -m unittest discover -s tests -v`
2. `./gradlew testDebugUnitTest`
3. `./gradlew lintDebug`
4. `./gradlew assembleDebug` atau build release dengan parameter versi.
5. Untuk release, cek metadata APK final, sertifikat dan hash artefak sebelum publish.

Gunakan JDK 17, Gradle wrapper tervalidasi dan Android SDK 35. Jalankan test/lint dari checkout commit yang sama. Jangan `continue-on-error` untuk gate wajib. Jangan menggunakan baseline lint untuk menyembunyikan pelanggaran NewApi baru.

### Shared workflow contract helper

DevOps menjadi pemilik tunggal `tests/workflow_dag_utils.py`. QA dan DevOps sama-sama mengimpornya. Kontrak fungsi minimum:

```python
def load_workflow(path): ...
def job_needs(workflow, job_id): ...
def effective_permissions(workflow, job_id): ...
def has_dependency_path(workflow, upstream, downstream): ...
```

Baseline static suite menggunakan Python 3 standard library. Helper memproses subset YAML workflow yang disepakati: mapping dan indentasi konsisten, job ID eksplisit, `needs` scalar/list, serta permissions tingkat workflow/job. Tolak bentuk yang tidak didukung dengan error eksplisit; jangan membuat parser parsial yang diam-diam menyatakan PASS. Untuk konstruksi YAML lebih luas, lakukan perubahan kontrak dependensi bersama dan verifikasi dengan parser YAML yang sesuai di CI.

`effective_permissions` memperhitungkan bahwa deklarasi permissions tingkat job menggantikan default, bukan sekadar menggabungkan semua hak. Test tidak boleh mencari `contents: write` dengan regex global tanpa mengetahui job pemiliknya.

QA menguji AC-01..AC-10 dan EC-01..EC-06. DevOps menguji triggers, concurrency, permissions, DAG, gate metadata dan publikasi. Hindari duplikasi assertion yang berbeda definisi. Jika implementasi CI berubah, sinkronkan tabel dan diagram ADR ini pada PR yang sama.

## 4. Android Version Parity Gate

### Baseline Gradle

| Nilai | Default lokal | Override release |
|---|---|---|
| versionName | `1.0.0` | `-Pagy.versionName=1.0.0` |
| versionCode | `1` | `-Pagy.versionCode=1` |

`app/build.gradle.kts` menjadi pemilik default dan menerima Gradle properties valid. Release workflow wajib mengirim kedua override secara eksplisit. Jangan menebak versi dari nama APK. Override tidak valid harus menggagalkan build, bukan kembali ke default diam-diam.

### Kebijakan versi

1. Parse tag ketat `vMAJOR.MINOR.PATCH`, tanpa leading zero yang ambigu, prerelease atau build metadata pada v1. Hilangkan hanya prefix `v` untuk versionName.
2. Pilih versionCode monotonik terhadap versi terakhir yang pernah didistribusikan untuk application ID dan signing identity yang sama. Simpan sumber floor rilis pada konfigurasi yang ditinjau tim, bukan hanya nomor run CI.
3. Fresh-fork baseline adalah 1 hanya jika dipastikan belum ada artefak distribusi dengan identitas yang sama. Fork yang meneruskan distribusi wajib mengimpor floor terakhir. Jika floor tidak diketahui, hentikan publish hingga operator mengonfirmasinya.
4. Rilis baru harus mempunyai versionCode lebih tinggi dari floor sebelumnya; batas Play-compatible maksimal 2.100.000.000. Jangan menggunakan `github.run_number` sebagai satu-satunya sumber nilai.
5. Untuk menghindari reuse code pada tag berbeda yang diproses paralel, reservasi versionCode per tag melalui manifest versi yang ditinjau dan unik sebelum tagging, atau serialisasi alokasi melalui mekanisme release terproteksi. Verifikasi ulang floor aktual sebelum publish. Concurrency per-ref tidak menyelesaikan balapan antar-tag.
6. Build kandidat dengan kedua Gradle override. Periksa hasil memakai Android SDK `apkanalyzer manifest version-name`, `apkanalyzer manifest version-code`, `apkanalyzer manifest application-id`, atau pembaca metadata APK setara.
7. Metadata APK harus sama persis dengan `com.agy.remote`, SemVer dari tag, serta versionCode yang dialokasikan. Verifikasi sertifikat menggunakan `apksigner verify --print-certs` dan fingerprint distribusi tepercaya.
8. Bila SDK tool hilang, APK ambigu/tidak ditemukan, metadata kosong, parity gagal, signing tidak valid, signing identity berubah, atau floor tidak dapat ditentukan, **fail closed**. Tidak ada publish unsigned sebagai release pengguna.
9. Catat SHA-256 kandidat; artefak yang dipublikasikan harus memiliki hash identik. Jangan rebuild setelah Gate #2.
10. Jangan menyimpan signing key, password atau token pada repository, log, test fixture maupun artefak build. Signing hanya melalui secret environment release yang disetujui. Tidak ada secret pada workflow pull request.

Belum ada UpdateChecker di scope v1. Jika kelak ditambahkan, audit parser SemVer, format changelog, batas karakter preview, dan downstream consumer sebelum mengganti aturan tag.

## 5. R8/ProGuard Keep-Rule Checklist

- [ ] Release menggunakan minification yang diverifikasi bersama resource shrinking bila diaktifkan.
- [ ] Mobile-1 menghubungkan konfigurasi optimized default dan `app/proguard-rules.pro`; DevOps memiliki isi rule khusus.
- [ ] Tidak ada rule global `-keep class ** { *; }`, `-dontwarn **`, atau penonaktifan optimisasi menyeluruh untuk menyembunyikan error.
- [ ] Tidak ada JS-native bridge pada baseline sehingga tidak diperlukan keep rule untuk JavascriptInterface.
- [ ] Jika bridge atau serializer reflektif ditambahkan, revisi ADR keamanan, minimalkan exposed methods, tambahkan keep rules yang spesifik, unit test dan smoke release minified sebelum merge.
- [ ] Pastikan resource theme, splash, dialog, ViewBinding, callback Activity Result dan codec lokal berfungsi pada APK release.
- [ ] Simpan mapping R8 sebagai artefak internal terbatas, bukan aset publik.
- [ ] Uji instalasi baru dan update dari versi sebelumnya dengan signing identity yang sama serta data lokal tetap tersedia.

## 6. Physical-Device Gate #2 Smoke Matrix

Semua skenario berstatus **PENDING** sampai QA memperoleh bukti. Target perangkat: API 21–23, API 24–28 bila tersedia, dan API 33–35; catat model, OS, provider WebView, versi APK serta hash. Prioritaskan API 21 dan 35 untuk batas kompatibilitas. Pengujian login memakai akun uji yang sah dan tidak menyertakan kredensial dalam laporan.

| ID | Skenario | Hasil yang diwajibkan |
|---|---|---|
| SM-01 | Cold start, Android lawas dan provider lawas/null | Shell tidak crash; banner update dan fallback tersedia; provider yang tersedia tetap dicoba |
| SM-02 | Beranda, dashboard, buka sesi dan aksi remote aman | Layout dapat digunakan; fungsi dan update realtime benar-benar diamati; catat keterbatasan provider |
| SM-03 | Login Google, verifikasi, penolakan embedded dan Custom Tabs | Tidak ada bypass; browser resmi tersedia; status login WebView dan browser diuji terpisah |
| SM-04 | Rotasi lima kali, IME, resize, background, Back saat sheet aktif | Tidak ada reload akibat konfigurasi; sheet tertutup terlebih dahulu; process recovery diuji terpisah |
| SM-05 | Scroll SPA, gesture quick pill, zoom, fullscreen, Light/Dark | Scroll tidak berebut; target sentuh dan kontras memenuhi spesifikasi; ukur frame/jank pada perangkat dan catat hasil |
| SM-06 | CRUD snippet, copy, bookmark, kill/relaunch | Data valid tetap tersedia, URL auth tidak tersimpan, tidak ada auto-send |
| SM-07 | Offline, perpindahan Wi-Fi/seluler, reconnect, error subresource | Banner sesuai kondisi; dokumen sehat tetap ada; retry tidak mengulangi transaksi |
| SM-08 | Keep Screen On, Privacy Shield, Clear Cache dan reset penuh | Flag mengikuti setting; cache tidak memaksa logout; reset menghapus data aplikasi sesuai konfirmasi |
| SM-09 | Upload sukses, cancel lalu pilih ulang, deny, download dan URL eksternal | Callback selalu selesai; file handling aman; tidak ada crash atau navigasi skema berbahaya |
| SM-10 | Signed release minified, metadata, fresh install dan upgrade | applicationId/versionName/versionCode/signature benar; hash identik dengan kandidat; fitur utama tetap bekerja setelah R8 |

Bila perangkat tidak tersedia, status adalah BLOCKED atau NOT RUN, bukan PASS. Jika login embedded tidak didukung layanan, laporkan hasil fallback terpisah dan eskalasikan keterbatasan terhadap tujuan remote native. Bukti screenshot/video harus disanitasi dari informasi akun dan sesi. Privacy Shield tidak dinonaktifkan tanpa persetujuan hanya untuk membuat bukti.

## 7. Handoff dan review

DevOps mendokumentasikan SHA commit, status setiap gate, versi alat, metadata APK, hash kandidat, status signing, keterbatasan sandbox serta langkah push/PR manual di `docs/devops/DEPLOYMENT_LOG.md`. QA mencatat hasil per perangkat di `docs/qa/QA_REPORT.md`.

Architect pada review T3 melakukan ADR-to-Code Symbol Parity Check: nama kelas, callback, key preferences, Gradle properties, job ID dan file path harus cocok atau ADR diperbarui. Hapus stub lama. PR tanpa positive dan negative test atau dengan kontrak keamanan yang menyimpang tidak dapat disetujui.

## Trade-off

Gate statis cepat dan dapat berjalan tanpa Android SDK tetapi tidak membuktikan perilaku WebView, kompatibilitas autentikasi, ukuran frame, sliding gestures, proses background atau keberhasilan update APK. Build CI dan physical-device gate menambah waktu rilis untuk mengurangi risiko regresi tersebut.
