# REVIEW FINDINGS — Release by Tag (proj-cbcfddd5)

**Reviewer:** architect | **Sesi:** CODE_REVIEW R3 (retry=3) | **Scope:** `.github/workflows/release.yml`, `.github/scripts/resolve_release.py`, `.github/scripts/generate_release_notes.py`, `.github/release-versions.json`, `tests/`
**Verdict:** `APPROVED FOR VERIFICATION HANDOFF` (persetujuan statis). **Gate #2 (`environment: production-release`) DITAHAN.**

> Aturan: temuan lama hanya diulang bila ada bukti baru. Kolom *Status* memakai `RESOLVED` bila bukti baris terbaru sudah menutup temuan, `OPEN` bila masih berlaku.

| Severity | File | Finding | Recommendation | Status |
|---|---|---|---|---|
| High | `.github/workflows/release.yml` L28-L34 | (R1/R2 V-01) Job `contracts` pernah punya DUA blok `outputs:` (duplicate YAML key, pola `ep-e20f5fc7`) sehingga kontrak job tidak valid & `release_sha` tak terbaca | Satu blok `outputs:` berisi seluruh key | **RESOLVED** — kini satu blok 6 key: `tag`, `application_id`, `version_name`, `version_code`, `version_code_source`, `release_sha` |
| High | `.github/workflows/release.yml` L363-L365 | (R2 V-02) `needs:` job `publish` menduplikasi `- contracts` | Hapus duplikasi, `needs: [contracts, verify-metadata]` | **RESOLVED** |
| High | `.github/workflows/release.yml` L36-L40, L371-L375 | (R1 D-01) Checkout tidak dikunci ke tag; changelog/notes memakai SHA branch pemicu (`github.sha`), bukan commit tag | `ref: refs/tags/...` + `fetch-depth: 0` di setiap job yang butuh git history | **RESOLVED** — kedua job (`contracts`, `publish`) pakai `ref: refs/tags/${{ ... inputs.tag \|\| github.ref_name }}` dan `fetch-depth: 0` |
| High | `.github/workflows/release.yml` L415-L427 | (R1 D-02) `gh release create` tanpa `--verify-tag` dapat membuat **tag liar** bila tag belum ada di origin | Guard fail-closed `git ls-remote --tags origin refs/tags/<tag>` sebelum publish | **RESOLVED** — guard eksplisit + `::error::` + `exit 1` |
| Major | `.github/workflows/release.yml` L308, L353-L357 | **BARU:** Pinning identitas signer fail-open — `EXPECTED_CERT_SHA256: ${{ vars.AGY_RELEASE_CERT_SHA256 }}` dibungkus `if [ -n ... ]`; bila repo variable belum diset, verifikasi `apksigner verify --print-certs` hanya menampilkan output tanpa menolak APK bertanda kunci berbeda | Pilih satu: (a) fail-closed — `exit 1` bila var kosong (release wajib punya pin), atau (b) tulis pengecualian resmi di `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md` + `::warning::` annotation + static contract test yang asserts gate ini tetap ada. Jangan biarkan skip tanpa jejak | **OPEN** — blocker Gate #2 (bukan blocker verification handoff) |
| Medium | `.github/scripts/generate_release_notes.py` | **BARU:** Notes tidak memuat baris `Version Code` / `version_code_source` (grep `auto-allocated` → NO_MATCHES) maupun SHA-256 APK, padahal R1 mensyaratkan peringatan alokasi otomatis terlihat, dan downstream consumer (`UpdateChecker.kt`) memotong notes pada 400 karakter pertama | Tambahkan di bagian atas notes (setelah Highlight/Merged PR): `Version Code: <n> (<reserved\|auto-allocated>)`, `APK SHA-256: <hash>`, `Tag: vX.Y.Z` — pastikan Highlight tetap masuk 400 karakter pertama | **OPEN** |
| Medium | `.github/workflows/release.yml` L382-L398 | Nama artefak yang di-download (`agy-remote-release-candidate`) dan nama file APK hanya diimpitkan dari `needs.contracts.outputs.version_name`; tidak ada assertion silang `version_code` / `application_id` terhadap artefak | Tambah assertion: filename harus `agy-remote-v${VERSION_NAME}.apk` DAN metadata artefak mencantumkan `application_id`+`version_code` yang sama dengan output `contracts` | **OPEN** (Low-Medium) |
| Info | `tests/test_release_by_tag_contract.py` | QA sebelumnya melaporkan file ini hilang (risiko Major: D-01..D-08 tanpa guard). `list_files tests/` kini menemukannya, bersama `tests/workflow_dag_utils.py` (Dual-Mode YAML Parser Parity, `ep-495ddf2b`) | Pertahankan; jangan hapus tanpa PR review | **RESOLVED (的存在)** — butuh bukti full-suite `exit=0` |

## Keputusan Arsitektur yang Dikonfirmasi
1. **R-A6 Flag Parity**: `resolve_release()` hanya boleh dipanggil dengan himpunan flag identik lintas job; `allocate_version_code()` (L109-L131) deterministik `max(lastDistributed, semua reserved) + 1` dengan fail-closed di batas baseline/max/kolisi.
2. **Publish idempoten + hash parity**: artifact diverifikasi ulang terhadap `verify-metadata.outputs.apk_sha256` sebelum publish → mencegah APK ≠ APK yang diuji.
3. **Pemisahan gerbang**: approval statis (dokumen ini) ≠ rilis publik. Rilis publik butuh CI Gradle hijau + Gate #2 smoke di perangkat fisik (learned rule `proj-41e685d5`).

## Syarat Pembuka Gate #2 (publish `production-release`)
- G-1: `python3 -m unittest discover -s tests` via `tests/suite_report.py` → `exit=0`, hitungan PASS/FAIL/ERROR apa adanya.
- G-2: F-01 & F-02 ditutup (fix atau pengecualian resmi terdokumentasi di ADR-006).
- G-3: Smoke matrix Gate #2 (SM-01..SM-15) pada perangkat fisik API 21–35.

## Catatan Eksekusi
Architect tidak menjalankan `python3`/`gh`/`gradle` (SANDBOX_DENIED exit 126); bukti eksekusi test harus berasal dari qa-tester/devops.