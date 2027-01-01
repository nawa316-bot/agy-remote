# PRD Addendum — REPLANNING R1 (`code_review_rejected`) — Release APK Lengkap Berdasarkan Tag

**Proyek:** `agy-remote` (`proj-cbcfddd5`)  
**PM:** instance=pm (mode REPLANNING)  
**Memperbarui:** `docs/PRD_RELEASE_BY_TAG.md` v1.0.0 → **PRD efektif v1.1.0**  
**Pemicu:** Verdict `docs/review/ARCHITECT_REVIEW_RELEASE_BY_TAG.md` = REJECTED / CHANGES REQUIRED (3 High + 3 Medium), feedback DevOps `[UNKNOWN]`.

## 0. Bukti Verifikasi Ulang (grep pada repo, sesi CODE_REVIEW R0)

| Cek | Hasil | Implikasi |
|---|---|---|
| `grep 'refs/tags' .github/` | NO_MATCHES | checkout tidak pernah dikunci ke tag (High #1 terbukti) |
| `grep 'verify-tag' .github/` | NO_MATCHES | `gh release create` dapat membuat tag liar (High #2 terbukti) |
| `grep 'RELEASE_SHA' .github/workflows/release.yml` | L378 `RELEASE_SHA: ${{ github.sha }}` | changelog/notes memakai SHA branch pemicu, bukan SHA tag (High #1b terbukti) |
| `grep 'actions/checkout' .github/workflows/release.yml` | L36, L59, L98, L134, L248, L344 (6 titik, tanpa `ref:`) | 6 checkout wajib diperbaiki |
| `grep 'auto.allocated' .github/` | NO_MATCHES | warning auto-allocation belum pernah di-prefix di release notes (Medium #3) |

## 1. Perubahan Keputusan (Decision Log — REPLANNING, bukan pengulangan rencana awal)

| ID | Keputusan baru v1.1.0 | Alasan / bukti |
|---|---|---|
| **D-01** (High #1) | **Semua 6** `actions/checkout` di `release.yml` (L36, L59, L98, L134, L248, L344) WAJIB: `with: ref: refs/tags/${{ github.event_name == 'workflow_dispatch' && inputs.tag || github.ref_name }}` **dan** `fetch-depth: 0`. | Tanpa ini retry `workflow_dispatch` membangun HEAD branch, bukan isi tag. `fetch-depth: 0` diperlukan agar `git rev-parse <tag>^{commit}` & `git tag --merged` bekerja. |
| **D-02** (High #1b) | `RELEASE_SHA` **diturunkan dari tag**: job `contracts` menjalankan `git rev-parse --verify "${RELEASE_TAG}^{commit}"`, mengekspornya sebagai `outputs.release_sha`, dan seluruh job hilir memakai `needs.contracts.outputs.release_sha`. `github.sha` **dilarang** menjadi sumber SHA rilis saat `workflow_dispatch`. Untuk trigger push-tag, tambahkan guard `github.sha == outputs.release_sha` (fail-closed bila mismatch). | Mencegah notes/changelog/verifikasi hash menggambarkan commit yang berbeda dari yang di-tag. |
| **D-03** (High #2) | Publish wajib **`--verify-tag`** pada `gh release create`, **plus** guard pre-flight `git ls-remote --tags origin "refs/tags/${TAG}"` harus non-kosong sebelum create **maupun** edit. Bila tag tidak ada di remote → `exit 1` fail-closed. Jalur idempoten (`gh release edit` + `upload --clobber`) tidak dihapus. | `gh release create` tanpa `--verify-tag` akan membuat tag baru pada HEAD — sumber tag liar. |
| **D-04** (High #3) | **Gate bukti**: (a) full-suite `python3 -m unittest discover -s tests -v` **exit 0** dilampirkan (keluaran ringkas + exit code) di `docs/devops/DEPLOYMENT_LOG_RELEASE_BY_TAG.md`; (b) contract test baru mengunci D-01..D-07; (c) run CI pasca-push dicatat via `check_ci_status` **atau** status `CI_CONFIRM_PENDING` + siapa/apa yang harus memverifikasi. Klaim hijau tanpa log **dilarang**. | DEPLOYMENT_LOG R0 mengakui kontrak test lama belum disesuaikan (full-suite berpotensi exit=1). |
| **D-05** (Medium #1) | `PREV_TAG` wajib **reachable dari `RELEASE_SHA`**: `PREV_TAG=$(git tag --merged "${RELEASE_SHA}" --sort=-v:refname \| grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' \| grep -vx "${TAG}" \| head -n 1 \|\| true)`. Range = `${PREV_TAG}..${RELEASE_SHA}`. Dilarang `git tag --sort=-v:refname` global (bisa mengambil tag dari branch lain). | Mencegah changelog memuat commit yang bukan ancestor rilis. |
| **D-06** (Medium #2) | Determinisme auto-allocate **dibuktikan test**: (a) monotonik (`max(reserved floor)+1`), (b) kolisi `versionCode` milik commit lain → exit non-zero sebelum build, (c) dua pemanggilan identik → `versionCode` sama (pure function, tanpa state lokal). | ADR-006 Addendum A: alokasi wajib deterministik & fail-closed. |
| **D-07** (Medium #3) | Contract test **prefix 400 karakter pertama** `release-notes.md` wajib memuat: `TAG`, `versionName`, `versionCode`, `applicationId`, dan warning auto-allocation bila `--version-code-source` = auto-allocated. `generate_release_notes.py` harus menerima & menempatkan warning itu di prefix. | Konsumen in-app updater memotong 400 karakter pertama (episodic memory `ep-7bc9667c`). |
| **D-08** (R-A6) | Flag parity: `--auto-allocate` identik di **setiap** invokasi `resolve_release.py` di seluruh workflow; static contract test memindai semua invokasi dan menuntut himpunan flag sama. | Episodic memory `ep-c5685add` (kegagalan fail-closed di gerbang verifikasi setelah biaya build keluar). |

## 2. Edge Cases / Negative Scenarios (melengkapi EC PRD v1.0.0; penomoran tidak bentrok)

| ID | Skenario | Ekspektasi terukur |
|---|---|---|
| **EC-R1-01** | `workflow_dispatch` `tag=v1.0.0` (tag eksis) | Keenam checkout memakai `refs/tags/v1.0.0`; `release_sha == git rev-parse v1.0.0^{commit}`; changelog hanya ancestor tag. Static test: setiap `actions/checkout` di `release.yml` punya `ref:` berbasis tag **dan** `fetch-depth: 0`; string `RELEASE_SHA: ${{ github.sha }}` tidak ada lagi. |
| **EC-R1-02** | `workflow_dispatch` `tag=v9.9.9` (tag tidak eksis) | Job `contracts` gagal fail-closed (exit ≠ 0) pada resolusi/guard tag; job build/publish tidak berjalan (`needs`). |
| **EC-R1-03** | Push tag normal | `github.sha == outputs.release_sha`; bila tidak sama → job gagal dengan pesan mismatch eksplisit. |
| **EC-R1-04** | Publish untuk tag yang rilisnya sudah ada vs belum ada | Existing → `gh release edit` + `upload --clobber`; belum ada → `gh release create ... --verify-tag`. Static test: `--verify-tag` hadir; hanya satu `gh release create`; guard `ls-remote` ada sebelum kedua jalur. |
| **EC-R1-05** | Tag versi lebih tinggi tapi bukan ancestor `RELEASE_SHA` | Tidak dipilih sebagai `PREV_TAG`; range tetap valid (ancestor terdekat) — diverifikasi `git merge-base --is-ancestor`. |
| **EC-R1-06** | Auto-allocate bertabrakan `versionCode` milik commit lain | Exit non-zero **sebelum** build; pesan memuat `versionCode` + commit pemilik. |
| **EC-R1-07** | Release notes dipotong 400 karakter pertama | Prefix memuat `TAG`, `versionName`, `versionCode`, `applicationId`, dan warning auto-allocation saat source auto-allocated (assertion prefix, bukan konvensi). |
| **EC-R1-08** | Run CI baru belum tersedia (push diblokir sandbox) | Status ditulis `CI_CONFIRM_PENDING` + sumber bukti yang dipakai; tidak boleh ada klaim hijau tanpa log. Verifikasi oleh orkestrator via `check_ci_status`. |

## 3. Verifikasi & Sumber Bukti yang Benar-Benar Tersedia (sandbox sub-agent)

| Sumber bukti | Tersedia? | Catatan |
|---|---|---|
| Static contract tests (stdlib `unittest`) | YA | `python3 -m unittest discover -s tests -v` |
| Build APK / unit test Android (JDK+SDK) | TIDAK | wajib via CI; jangan klaim build lulus di sandbox |
| `check_ci_status` | TIDAK di sandbox sub-agent | hanya via orkestrator; jika belum ada run → `CI_CONFIRM_PENDING` |
| `git push` / `gh pr create` | TIDAK (sandbox blokir) | commit lokal + `MANUAL_HANDOFF_REQUIRED` |

## 4. Team Plan Revisi (v1.1.0 — right-sized)

| Role | Count | Fokus | Provider / Model / Effort |
|---|---|---|---|
| devops | 1 | Implementasi D-01..D-03, D-05, D-07 + flag parity D-08 pada `.github/workflows/release.yml` & `.github/scripts/*`; tambah/sesuaikan contract test; lampirkan full-suite exit code. | `openrouter/deepseek/deepseek-v4.1-flash-1214` [9router] / medium |
| qa-tester | 1 | Verifikasi EC-R1-01..EC-R1-08, full-suite `exit 0`, update `docs/qa/TRACEABILITY_MATRIX` untuk proyek ini. | `ds/deepseek-flash` [9router] / medium |
| architect | 1 | Re-review penutupan 3 High + 3 Medium, kesiapan Gate #2 (`production-release`). | `openrouter/anthropic/claude-sonnet-5.6` [9router] / high (eksplorasi) |
| pm | 1 | Sign-off bersyarat, risk register, konsistensi PRD-addendum. | `ds/deepseek-flash` [9router] / medium |
| ui-ux / frontend / backend / mobile / data-engineer | **0** | Tidak relevan: perubahan murni YAML workflow + script Python stdlib; tidak menyentuh kode aplikasi Android. | — |

## 5. Budget Token & Risiko per Fase

| Fase | Pemilik | Estimasi token | Risiko utama | Mitigasi |
|---|---|---|---|---|
| F0 Replan (PM) | pm | ~15k (selesai) | rencana diulang tanpa perubahan | addendum ini memuat decision log D-01..D-08 |
| F1 Implementasi | devops | 60–110k | (a) kontrak test lama masih mengharap `--notes` inline; (b) ekspresi `ref:` harus konsisten untuk push-tag & dispatch | edit terarah, 1 ronde, jalankan full-suite sekali di akhir |
| F2 Verifikasi | qa-tester | 40–70k | tanpa JDK → hanya static contracts; full-suite bisa exit=1 karena test lama | perbaiki test lama di ronde yang sama; laporkan exit code apa adanya |
| F3 Re-review | architect | 40–80k | review ulang tanpa diff yang jelas | sertakan diff `release.yml` + daftar test baru |
| F4 Publish/CI | orkestrator | 20–40k | push diblokir sandbox; CI belum ada | `MANUAL_HANDOFF_REQUIRED` + `CI_CONFIRM_PENDING` |

**Total estimasi F1–F4: ~175–315k token** (proyek sudah 709,635 token). Efisiensi: satu ronde implementasi, hindari baca ulang file, verifikasi tertarget.

| Risiko | Dampak | Mitigasi |
|---|---|---|
| Rilis tetap dibangun dari HEAD branch | Rilis salah isi | D-01, D-02 + EC-R1-01/03 |
| `gh release create` membuat tag liar | Tag sintetis | D-03 + EC-R1-02/04 |
| False-green (klaim lulus tanpa log) | Kepercayaan runtuh | D-04 + EC-R1-08 |
| Kredensial/signing key tidak tersedia | Publish gagal di Gate #2 | sudah dicakup environment `production-release` PRD v1.0.0 |
| Kuota Antigravity rendah | Run BLOCKED_QUOTA | seluruh team_plan memakai 9router (DeepSeek/OpenRouter, saldo live tersedia) |

## 6. Definition of Done untuk Re-Review

1. Diff `.github/workflows/release.yml` yang menutup D-01, D-02, D-03, D-05 (+ D-08).
2. Diff contract test yang mengunci D-01..D-07 (EC-R1-01..EC-R1-07).
3. Output ringkas full-suite `python3 -m unittest discover -s tests -v` dengan **exit code** di `docs/devops/DEPLOYMENT_LOG_RELEASE_BY_TAG.md`.
4. Run id/status GitHub Actions pasca-push dari `check_ci_status`, atau `CI_CONFIRM_PENDING` + penanggung jawab verifikasi.

Tanpa keempat bukti di atas, PM tidak memberi sign-off dan Gate #2 tetap ditahan.
