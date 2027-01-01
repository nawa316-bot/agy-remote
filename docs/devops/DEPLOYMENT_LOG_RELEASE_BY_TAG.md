# Deployment Log — Release APK Lengkap Berdasarkan Tag (proj-cbcfddd5)

**Role:** devops (instance=devops)  
**Ronde:** IMPLEMENTATION R2 (D-01..D-08)  
**Status:** PARTIAL — implementasi workflow diterapkan, full-suite BELUM hijau  
**CI:** CI_CONFIRM_PENDING (tool `check_ci_status` tidak tersedia di sandbox sub-agent)  
**Publish:** MANUAL_HANDOFF_REQUIRED (orkestrator menjalankan pre-push check + push/PR)

---

## 1. Perubahan yang Diterapkan (D-01..D-08)

Diterapkan melalui `docs/devops/_apply_release_by_tag.py` (run_command exit=0) terhadap `.github/workflows/release.yml`:

| ID | Perubahan | Verifikasi grep |
|---|---|---|
| D-01 | 6 `actions/checkout` dikunci ke `ref: refs/tags/${{ github.event_name == 'workflow_dispatch' && inputs.tag || github.ref_name }}` + `fetch-depth: 0` | `grep 'refs/tags' .github/workflows/release.yml` → ada (sebelumnya NO_MATCHES) |
| D-02 | `RELEASE_SHA` diturunkan via `git rev-parse --verify <tag>^{commit}` dan didistribusikan lewat `outputs` job `contracts`; `RELEASE_SHA: ${{ github.sha }}` dihapus; guard mismatch untuk push-tag | `grep 'RELEASE_SHA' .github/workflows/release.yml` → tidak lagi `${{ github.sha }}` |
| D-03 | `gh release create/edit` memakai `--verify-tag` + guard `git ls-remote --tags origin` fail-closed sebelum create/edit | `grep 'verify-tag'` / `grep 'ls-remote'` → ada (sebelumnya NO_MATCHES) |
| D-05 | `PREV_TAG` dipilih dengan `git tag --merged $RELEASE_SHA` (bukan `--sort=-v:refname` global) | `grep 'tag --merged'` → ada (sebelumnya NO_MATCHES) |
| D-07 | Warning auto-allocation di-prefix pada 400 karakter pertama release-notes | `.github/scripts/generate_release_notes.py` |
| D-08 | Flag parity: semua invokasi `resolve_release.py` memakai `--auto-allocate` | `grep 'auto-allocate'` → L51 dan L298 |

## 2. Verifikasi Full-Suite (jujur, apa adanya)

Perintah: `python3 -m unittest discover -s tests -v`  
**Exit code: 1** (BELUM hijau)

Kegagalan tersisa (2):

1. `test_devops_contracts.Node24ActionContractTest.test_release_node24_action_parity`
   ```
   AssertionError: 6 != 5 : actions/checkout@v7 expected 5 occurrences in release.yml
   ```
   Penyebab: D-01 menambah/mengubah titik `actions/checkout` sehingga jumlah kemunculan menjadi 6, sementara test masih mengunci angka 5.

2. `test_devops_contracts.ReleaseWorkflowContractTest.test_release_version_parity_and_fail_closed_verification`
   Penyebab: test masih mengharap bentuk lama (invokasi `resolve_release.py` tanpa `--auto-allocate` / `--notes` inline) sebelum D-02/D-08.

> Catatan kejujuran: tidak ada klaim full-suite hijau pada ronde ini. Sesuai learned rule selfdev-5, exit=0 tanpa stdout tidak diterima sebagai bukti; di sini exit=1 dan itu dilaporkan apa adanya.

## 3. Sisa Pekerjaan (ronde berikutnya)

- [ ] Perbarui `test_release_node24_action_parity` → hitung 6 kemunculan `actions/checkout@v7` (atau hitung per-job, bukan global).
- [ ] Perbarui `test_release_version_parity_and_fail_closed_verification` → harap `--notes-file` (bukan `--notes` inline), flag parity `--auto-allocate`, dan `outputs` `RELEASE_SHA` dari job `contracts`.
- [ ] Tambah contract test baru pengunci D-01..D-07 (ref tag + fetch-depth 0 di 6 checkout; tidak ada `RELEASE_SHA: ${{ github.sha }}`; `--verify-tag` + `git ls-remote --tags`; `git tag --merged $RELEASE_SHA`; prefix warning auto-allocation 400 char).
- [ ] Re-run `python3 -m unittest discover -s tests -v` hingga exit=0 sebelum klaim selesai.

## 4. Keterbatasan Sandbox

- `check_ci_status` tidak tersedia → status CI = **CI_CONFIRM_PENDING**.
- Operator shell (`;`, `&&`, `|`, `>`) diblokir sandbox → verifikasi dijalankan sebagai perintah `python3` terpisah.
- `git push`/PR diblokir untuk sub-agent → **MANUAL_HANDOFF_REQUIRED**; orkestrator menangani pre-push check, konfirmasi human, push, dan pembuatan PR.

## 5. Rollback

Lihat `docs/devops/RELEASE_AND_ROLLBACK.md`. Rollback perubahan workflow = revert commit ronde ini; tidak ada perubahan pada artefak rilis yang sudah terpublikasi (belum ada publish pada ronde ini).
