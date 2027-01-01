# ADR-006 Addendum A — Kontrak Alokasi `versionCode` & Kontrak Release Notes

**Proyek:** `agy-remote` (`proj-cbcfddd5`) | **Induk:** `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`
**Versi:** 1.0.0 | **Status:** APPROVED_FOR_IMPLEMENTATION (menunggu Human Approval Gate #1 pada `docs/PRD_RELEASE_BY_TAG.md`)
**Pemilik keputusan:** System Architect | **Pelaksana:** devops (T-02..T-05), qa-tester (T-06)
**Cakupan normatif:** `.github/scripts/resolve_release.py`, `.github/scripts/generate_release_notes.py`, `.github/workflows/release.yml`, `.github/release-versions.json`, `docs/devops/RELEASE_AND_ROLLBACK.md`

---

## 1. Konteks & Masalah

`release.yml` sudah ter-trigger tag SemVer dan membangun APK signed, tetapi rilis berbasis tag belum praktis karena:
notes hanya 1 baris inline (G-01), tag belum direservasi => fail-closed tanpa rilis sama sekali (G-02), job `publish` tanpa checkout sehingga changelog mustahil dibangun (G-03), `gh release create` tidak idempoten (G-04), dan tidak ada jalur retry manual (G-05).

Selain itu, ditemukan **celah arsitektural baru** saat review pra-implementasi (lihat §8 F-01):
job `verify-metadata` memanggil resolver **tanpa** `--auto-allocate`, sedangkan `contracts` akan memakainya. Dua job, satu sumber kebenaran, kontrak berbeda => jalur auto-allocate pasti ditolak fail-closed setelah biaya build penuh.

### Driver keputusan
1. Push tag baru harus menghasilkan rilis lengkap tanpa langkah manual tambahan.
2. `versionCode` harus **deterministik, unik, monoton**, dan **reproducible** lintas job & lintas re-run.
3. Tidak boleh ada pelemahan terhadap gerbang fail-closed ADR-006 §4 (Version Parity Gate).
4. Keterangan rilis harus ramah pengguna sekaligus aman (tanpa kebocoran artefak internal).

---

## 2. Opsi yang Dipertimbangkan

| Opsi | Deskripsi | Verdict |
|------|-----------|---------|
| **A. Reservation-only (status quo)** | Tag wajib direservasi dulu di PR terpisah | Ditolak sebagai satu-satunya jalur: friksi tinggi (G-02), tetap dipertahankan sebagai **jalur prioritas** |
| **B. Auto-allocate deterministik turunan SemVer** | `vc = major*1_000_000 + minor*1_000 + patch` | **DIPILIH** — reproducible, dapat diaudit, tidak butuh state eksternal |
| **C. Counter sequensial (`max+1`)** | Ambil maksimum manifest lalu +1 | Ditolak — bergantung state/waktu, tidak deterministik, rawan beda hasil antar job & antar re-run, melanggar R-A5 |
| **D. Auto-bump `app/build.gradle.kts`** | Workflow menulis file Gradle | Ditolak (Non-Goal PRD) — menyentuh `app/**`, menambah risiko diff & konflik; paritas versi sudah tercapai via `-Pagy.versionName/-Pagy.versionCode` |

---

## 3. Keputusan Normatif — Alokasi `versionCode`

> Semua aturan berikut bersifat **WAJIB**. Pelanggaran = build harus gagal (fail-closed), bukan fallback diam-diam.

- **R-A1 Reserved selalu menang.** Bila `tag` ada di `manifest["releases"]`, nilai reserved dipakai apa adanya dan `version_code_source="reserved"`. Perilaku lama tidak berubah seekstrem apa pun.
- **R-A2 Formula auto-allocate.** Hanya bila tag tidak reserved DAN flag `--auto-allocate` aktif:
  `version_code = major * 1_000_000 + minor * 1_000 + patch`.
  Prasyarat komponen (fail-closed, pesan eksplisit): `1 <= major <= 2100`, `0 <= minor <= 999`, `0 <= patch <= 999`.
  Alasan guard: tanpa batas `minor/patch <= 999` terjadi *carry-over* sehingga `v1.1000.0` dan `v1.999.1000` dapat bertabrakan — merusak keunikan.
  Contoh kanonik (harus cocok dengan unit test): `v1.0.1 -> 1000001`, `v1.2.3 -> 1002003`, `v2.10.20 -> 2010020`.
- **R-A3 Bounds manifest.** Hasil akhir wajib memenuhi `baselineVersionCode <= vc <= maxVersionCode` **dan** `vc > lastDistributedVersionCode`. Pelanggaran => exit 1 dengan menyebut nilai involved.
- **R-A4 Kolisi fail-closed.** `vc` hasil auto **tidak boleh** sama dengan nilai reserved mana pun. Bila kolisi => exit 1 dengan pesan: `"Auto-allocated versionCode <vc> for <tag> collides with reserved entry for <other_tag>. Reserve a unique versionCode manually in .github/release-versions.json."` Deteksi duplikasi antar entri reserved (perilaku lama) tetap dipertahankan.
- **R-A5 Determinisme & idempotensi.** `allocate_version_code` adalah pure function dari `(tag, manifest)` saja: tanpa jaringan, tanpa waktu, tanpa RNG, tanpa urutan dictionary yang bergantung implementasi. Dua invocasi pada job berbeda atau pada re-run HARUS menghasilkan nilai identik.
- **R-A6 Flag parity (single source of truth).** Setiap invocasi `resolve_release.py` di seluruh workflow **wajib** memakai himpunan flag resolusi yang identik (termasuk `--auto-allocate`). Invocasi yang berbeda flag dianggap cacat arsitektur dan dikunci oleh static contract test (§7 T-06).
- **R-A7 Kontrak keluaran.** `resolve_release()` mengembalikan key: `tag`, `application_id`, `version_name`, `version_code`, **`version_code_source`** (`"reserved" | "auto_allocated"`). Job `contracts` mengekspos `version_code_source` sebagai job output agar job `publish` dapat merender peringatan reservasi.
- **R-A8 Kewajiban pasca-distribusi.** `versionCode` hasil auto bersifat **provisional**. Setelah rilis sukses didistribusikan, maintainer WAJIB membuka PR review yang (a) menambahkan entri `"vX.Y.Z": <vc>` ke `releases` dan (b) menaikkan `lastDistributedVersionCode` ke `vc`. Langkah ini didokumentasikan di `docs/devops/RELEASE_AND_ROLLBACK.md`.
- **R-A9 Backward compatibility.** Tanpa `--auto-allocate`, tag yang belum reserved tetap gagal dengan pesan lama (kata "not reserved" dipertahankan agar test lama tidak rusak).

### Signature normatif (devops wajib mematuhi nama & bentuk)
```python
class ReleaseResolutionError(ValueError): ...

def allocate_version_code(tag: str, manifest: dict) -> tuple[int, str]:
    """Return (version_code, source) with source in {"reserved", "auto_allocated"}.
    Raises ReleaseResolutionError on bounds/collision/component violations (fail-closed)."""

def resolve_release(tag: str, manifest_path: Path = DEFAULT_MANIFEST,
                    auto_allocate: bool = False) -> dict[str, object]: ...
# CLI: --tag (required), --manifest, --auto-allocate (store_true), --verify-metadata, --github-output
```
`verify_output_metadata()` **tidak berubah** — ia tetap membandingkan APK dengan hasil resolusi, sehingga paritas tetap diverifikasi independen.

---

## 4. Keputusan Normatif — Kontrak Release Notes

- **R-N1 Generator.** `.github/scripts/generate_release_notes.py`, **Python 3 stdlib only** (tanpa dependensi pihak ketiga), dengan pure function:
```python
def render_release_notes(*, tag: str, version_name: str, version_code: int,
                         version_code_source: str, apk_name: str, apk_sha256: str,
                         apk_size_bytes: int, application_id: str = "com.agy.remote",
                         previous_tag: str | None = None, repo: str | None = None,
                         run_url: str | None = None, changelog: str = "") -> str: ...
# CLI: --tag --version-name --version-code --apk-name --apk-sha256 --apk-size-bytes
#      [--previous-tag] [--repo] [--run-url] [--changelog] --output
```
- **R-N2 Validasi fail-closed (exit 1):** `--apk-sha256` harus `^[0-9a-f]{64}$`; `--version-code` integer `>= 1`; `--tag` cocok `^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$`; `--apk-name` berakhiran `.apk`; `--apk-size-bytes` integer `>= 0`.
- **R-N3 Urutan bagian WAJIB (deterministik):**
  1. `# AGY Remote <tag>`
  2. Baris peringatan **hanya** bila `version_code_source == "auto_allocated"` (maksimal 120 karakter): `> versionCode dialokasikan otomatis; tambahkan reservasi ke .github/release-versions.json.`
  3. Blok identitas versi (tabel): `Tag`, `versionName`, `versionCode` (+ sumbernya), `Package`, `minSdk (API 21)`, `targetSdk (API 35)`
  4. `## Aset Rilis` — tabel `agy-remote-v<VERSION_NAME>.apk`, `....apk.sha256`, `release-notes.md` dengan SHA-256 & ukuran
  5. `## Verifikasi` — `sha256sum -c <apk>.sha256` dan `apksigner verify --print-certs <apk>`
  6. `## Perubahan` — changelog terkelompok
  7. `## Instalasi` — langkah pasang APK + catatan tidak bisa downgrade bila versionCode lebih kecil
  8. `## Provenance Build` — run URL, commit SHA, dan pernyataan `mapping.txt` disimpan internal (tidak dipublikasikan)
- **R-N4 Batas 400 karakter pertama (kontrak konsumen).** Konsumen in-app (`UpdateChecker`) mem-parsing tag SemVer secara ketat dan **memotong keterangan pada 400 karakter pertama**. Maka: judul + baris peringatan + blok identitas versi (sampai baris `Package`) HARUS selesai dalam **400 karakter pertama** output. Assertion QA wajib, bukan konvensi.
- **R-N5 Changelog deterministik.** Parse Conventional Commits `type(scope)?!: subject`. Urutan grup tetap: `feat`→Fitur, `fix`→Perbaikan, `perf`→Performa, `refactor`→Refactor, `docs`→Dokumentasi, `test`→Pengujian, `chore`→Chore, `other`→Lainnya. Subjek dibatasi 120 karakter, deduplikasi, maksimal 50 entri per grup lalu `+N lainnya`. Karakter kontrol ditolak/dibuang; tidak ada path absolut runner yang boleh muncul.
- **R-N6 Fallback EC-04 (tetap exit 0).** Tanpa `--previous-tag` => `## Perubahan` berisi `Rilis pertama — tidak ada tag sebelumnya.`; bila `git log` gagal/kosong => `Riwayat perubahan tidak tersedia di lingkungan build.` Bagian lain tetap lengkap.
- **R-N7 Publikasi.** Hanya lewat `--notes-file release-notes.md`. **DILARANG** `--notes` inline untuk teks panjang.

---

## 5. Batas Keamanan Publish (normatif)

- **S-P1 Least privilege.** Top-level `permissions: contents: read`. `contents: write` **hanya** pada job `publish`. Job lain tidak boleh menaikkan izin.
- **S-P2 Tidak ada toleransi kegagalan.** DILARANG `continue-on-error: true` di step mana pun; setiap blok `run:` memakai `set -euo pipefail`.
- **S-P3 Whitelist aset tepat 3 file.** `agy-remote-v<VERSION_NAME>.apk`, `agy-remote-v<VERSION_NAME>.apk.sha256`, `release-notes.md`. Path disebut **eksplisit**; **DILARANG** glob `candidate/*` pada argumen `gh release`. `mapping.txt` **tidak pernah** diunggah ke release (hanya artifact internal, retensi 90 hari).
- **S-P4 Publish idempoten.** `if gh release view "$TAG"` sukses => `gh release upload "$TAG" <3 aset> --clobber` lalu `gh release edit "$TAG" --title ... --notes-file release-notes.md`. Bila belum ada => `gh release create "$TAG" <3 aset> --title ... --notes-file release-notes.md --latest --verify-tag`. Error `release already exists` dianggap cacat.
- **S-P5 Sanitasi input.** `workflow_dispatch.inputs.tag` hanya boleh dikonsumsi melalui `env:`; **DILARANG** interpolasi `${{ inputs.* }}` langsung ke badan skrip `run:` (mencegah command injection). Tag tetap divalidasi ulang oleh `resolve_release.py` (defense in depth).
- **S-P6 Gerbang paritas hash dipertahankan.** `publish` memerlukan `contracts` + `verify-metadata`; checksum artifact harus sama dengan `verify-metadata.outputs.apk_sha256` sebelum publikasi.
- **S-P7 Kredensial.** Secret signing hanya di job `assemble-release` (environment `release-signing`). Job `publish` hanya memakai `github.token` pada environment `production-release`.
- **S-P8 Konkurensi per tag.** `concurrency.group` di-key pada tag efektif (`${{ inputs.tag || github.ref_name }}`) agar push-tag dan dispatch untuk tag sama tidak saling menimpa rilis.

---

## 6. Kepatuhan DAG (target setelah T-04)

| Job | needs | permissions | environment | Catatan wajib |
|-----|-------|-------------|-------------|---------------|
| `contracts` | — | `contents: read` | — | trigger `push.tags` + `workflow_dispatch.inputs.tag`; checkout `refs/tags/<tag>` pada jalur dispatch; output += `version_code_source` |
| `unit` | `contracts` | `contents: read` | — | tetap prasyarat rilis |
| `lint` | `unit` | `contents: read` | — | tetap prasyarat rilis |
| `assemble-release` | `contracts`, `lint` | `contents: read` | `release-signing` | tidak berubah kecuali nama file aset |
| `verify-metadata` | `contracts`, `assemble-release` | `contents: read` | — | **wajib `--auto-allocate` identik (R-A6)** |
| `publish` | `contracts`, `verify-metadata` | **`contents: write`** | `production-release` | checkout `fetch-depth: 0` + `fetch-tags: true`; idempoten; 3 aset |

Tidak boleh ada siklus. `publish` tidak boleh jalan bila `unit`/`lint` merah (tercapai transitif).

---

## 7. Matriks ADR-to-Code Symbol Parity Check (wajib diverifikasi QA)

| Aturan | Simulasi/Artefak yang diharapkan | Metode verifikasi objektif |
|--------|----------------------------------|----------------------------|
| R-A1/R-A2/R-A4 | `allocate_version_code` di `.github/scripts/resolve_release.py` | `tests/test_release_version_alloc_contract.py`: reserved/auto/kolisi/bounds/major-minor-patch guard |
| R-A6 | Semua invocasi resolver di `.github/workflows/*.yml` | `tests/test_release_tag_workflow_contract.py`: setiap kemunculan `resolve_release.py` mengandung `--auto-allocate` |
| R-A7 | `version_code_source` pada outputs job `contracts` | assertion field terstruktur via `tests/workflow_dag_utils.py` |
| R-N1..R-N6 | `render_release_notes` di `.github/scripts/generate_release_notes.py` | `tests/test_release_notes_contract.py`: 8 bagian, 400-char prefix, fallback EC-04, sha invalid => exit 1 |
| S-P1..S-P8 | `.github/workflows/release.yml` | `tests/test_release_tag_workflow_contract.py`: permissions per job, tanpa `continue-on-error`, `--notes-file`, `fetch-depth: 0`, idempotensi, larangan `mapping.txt` & glob `candidate/*` di `gh release` |
| R-A8 / rollback | `docs/devops/RELEASE_AND_ROLLBACK.md` | presence check dokumen + langkah reservasi pasca-rilis |

Parser YAML/DAG **wajib** memakai helper terstruktur `tests/workflow_dag_utils.py` (field `permissions`/`needs`/`steps`), **dilarang** assertion substring pada `str(dict)` — mengikuti aturan Dual-Mode YAML Parser Parity.

---

## 8. Temuan Review Pra-Implementasi (register)

| Severity | File | Finding | Recommendation | Status |
|----------|------|---------|----------------|--------|
| Critical | `.github/workflows/release.yml` L272-274 | `verify-metadata` memanggil resolver tanpa `--auto-allocate` => jalur auto selalu fail-closed setelah build penuh | Terapkan R-A6: flag identik di semua invocasi + contract test | OPEN (T-04) |
| Major | `.github/workflows/release.yml` L345-349 | Notes 1 baris inline, tanpa aset/ukuran/changelog/verifikasi | R-N1..R-N7 + `--notes-file` | OPEN (T-03/T-04) |
| Major | `.github/workflows/release.yml` L317-322 | Job `publish` tanpa checkout => changelog antar-tag mustahil | `actions/checkout@v7` `fetch-depth: 0`, `fetch-tags: true` | OPEN (T-04) |
| Major | `.github/workflows/release.yml` L345 | `gh release create` tidak idempoten | R-N7/S-P4 view->edit/upload --clobber | OPEN (T-04) |
| Major | `.github/workflows/release.yml` L3-6 | Tidak ada `workflow_dispatch` => tidak ada retry manual | tambah input `tag` (required) + validasi | OPEN (T-04) |
| Medium | `.github/workflows/release.yml` L205-213 | `mapping.txt` berada di direktori artifact yang sama dengan kandidat | publikasi pakai path eksplisit; larangan glob `candidate/*` | OPEN (T-04/T-06) |
| Medium | `.github/workflows/release.yml` (baru) | Risiko command injection bila `inputs.tag` diinterpolasi ke `run:` | R-S/P5: konsumsi via `env:` saja | OPEN (T-04) |
| Low | `.github/workflows/release.yml` L11-13 | Concurrency group berbasis `github.ref` bisa bentrok push vs dispatch pada tag sama | S-P8: key pada tag efektif | OPEN (T-04) |
| Info | `app/build.gradle.kts` | Sudah mendukung `-Pagy.versionName`/`-Pagy.versionCode` => paritas `BuildConfig.VERSION_NAME` tercapai tanpa mengubah file Gradle | Tidak ada tindakan; catat sebagai bukti paritas | CLOSED |

---

## 9. Strategi Migrasi & Rollback

**Migrasi (zero-friction):** perubahan hanya menambah kemampuan opsional (`--auto-allocate`) dan file generator baru. Manifest `release-versions.json` **tidak berubah skema** pada fase ini; entri reservasi ditambahkan inkremental pasca-rilis (R-A8). Tidak ada downtime: rilis lama tetap terbit selama reservasi manual tetap didukung.

**Rollback (berurutan, dari yang paling aman):**
1. Re-run `workflow_dispatch` dengan tag sama (aman, idempoten) bila kegagalan parsial.
2. Bila `versionCode` auto salah: hapus release (`gh release delete <tag> --yes`), perbaiki reservasi manual di PR, push ulang tag/trigger dispatch. Jangan pernah menurunkan `versionCode` rilis yang sudah terdistribusi.
3. Bila generator notes bermasalah: publish ulang dengan `--notes-file` hasil perbaikan; aset APK tidak perlu dibangun ulang bila hash parity masih valid.
4. Bila seluruh alur auto bermasalah: matikan pemakaian `--auto-allocate` di workflow (kembali ke perilaku reservation-only, R-A9) — perubahan satu baris, tanpa rollback kode aplikasi.

**Trade-off yang diterima:** (a) `versionCode` auto tidak mencerminkan urutan distribusi manual sehingga operator wajib memperbarui `lastDistributedVersionCode` (R-A8); (b) resolver dipanggil dua kali (contracts & verify) — redundansi diterima demi verifikasi independen, dengan harga kewajiban flag-parity (R-A6); (c) `BuildConfig.VERSION_NAME` hanya benar bila `-Pagy.versionName` diteruskan — sudah dilakukan workflow, dan perubahan file Gradle tetap Non-Goal.
