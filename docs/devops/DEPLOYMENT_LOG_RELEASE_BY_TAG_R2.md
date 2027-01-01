# Deployment Log — Release by Tag R2 (proj-cbcfddd5)

**Role:** devops | **Retry:** 3 | **Status:** PATCH_SIAP_DIJALANKAN + MANUAL_HANDOFF_REQUIRED (publish/PR oleh orkestrator)

## 1. Verifikasi langsung .github/workflows/release.yml (step 8)

| Task | Status | Bukti |
|---|---|---|
| T-R2-01 merge `outputs:` job contracts jadi 1 blok 6 key | DONE (terverifikasi) | L28-L34: `tag`, `application_id`, `version_name`, `version_code`, `version_code_source`, `release_sha` — hanya satu kunci `outputs:` |
| T-R2-02 dedupe `needs:` job publish | DONE (terverifikasi) | L363-L365: `contracts`, `verify-metadata` (tidak ada duplikat) |
| T-R2-04 validasi step-id output | DONE (terverifikasi) | `steps.resolve` -> `id: resolve` (L65); `steps.release_sha` -> `id: release_sha` (L51) |
| T-R2-03 env RELEASE_SHA/RELEASE_TAG pada 2 step guard | PATCH DISIAPKAN | Step guard publish (L402-L423) memakai `${RELEASE_SHA}` tanpa `env:` step-level (pola ep-e20f5fc7); `RELEASE_SHA` hanya ada di env step generate-notes (L425-L431) |

## 2. Patch atomik

Skrip idempoten stdlib: `docs/devops/_apply_r2_guard_env.py`
- Menyisipkan `env: RELEASE_TAG: ${{ needs.contracts.outputs.tag }}` dan `RELEASE_SHA: ${{ needs.contracts.outputs.release_sha }}` HANYA pada step yang menyebut `RELEASE_SHA` dan belum punya blok `env:`, dibatasi pada job yang `needs: contracts`.
- Validator fail-closed: setiap `steps.<id>.outputs` wajib punya `id: <id>` di job yang sama (exit 1 bila tidak).

## 3. Verifikasi yang WAJIB dijalankan setelah patch

1. `python3 docs/devops/_apply_r2_guard_env.py` -> harus mencetak `PATCHED_STEPS: [...]` dan `STEP_ID_OUTPUTS_OK`.
2. `python3 -m unittest discover -s tests -v` -> harus exit=0 dengan output TIDAK kosong/terpotong.

Catatan kejujuran: run unittest sebelumnya exit=1 dengan stderr terpotong, sehingga full-suite BELUM boleh diklaim hijau (selfdev-5).

## 4. Handoff

- Publish/PR: MANUAL_HANDOFF_REQUIRED (orkestrator: pre-push check -> konfirmasi human -> push/PR).
- Gate #2 (environment `production-release`) tetap butuh approval manusia sebelum publish release.
