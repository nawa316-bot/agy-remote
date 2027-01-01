# [UPDATE IN-PLACE oleh devops step 9/10 — status baris L6 diperbarui, isi lain tetap]

**Status patch sandbox:** `PATCH_APPLIED_VERIFIED` (update in-place step 8/10 sesi devops; menggantikan status `PATCH_NOT_APPLIED` lama sesuai SOP-C5 — instance yang berhasil menerapkan patch wajib memperbarui status sebelumnya).

**Bukti verifikasi R4 (sesi ini, verbatim):**
- Hash `.github/workflows/release.yml` (`git hash-object`): `7ecdf4588a3a8fd7a4c34e8a09fe0189e6c419a3`.
- Suite lokal: `python3 -m unittest discover -s tests` → `Ran 193 tests in 7.938s / OK`, EXIT=0 (FAIL=0 ERROR=0 SKIP=0).
- T-R4-01 fail-open gate cert/signer dihapus: `grep '[ -n '` di release.yml hanya menyisakan L458 `if [ -n "${PREV_TAG}" ]` (lookup tag sebelumnya untuk changelog — bukan gate keamanan, bukan fail-open).
- T-R4-02 cross-assertion metadata APK vs `needs.contracts.outputs.*` hadir: L352 `ACTUAL_VERSION_CODE=$("${APKANALYZER}" manifest version-code "${APK_FILE}")`, L362-363 compare vs `EXPECTED_VERSION_CODE` dengan `::error::` + exit 1 saat mismatch (pola sama untuk application_id/version_name).
- T-R4-03: ERROR=1 sebelumnya berasal dari harness (tests/workflow_dag_utils.py) yang diperbaiki QA — bukan step/token hilang di workflow; suite kini ERROR=0 tanpa melonggarkan assertion (tests/ tidak diubah demi lolos).
- CI_VERDICT release.yml: `CI_CONFIRM_PENDING` — belum ada run dengan tuple bukti (workflow=release.yml, trigger=push tag/workflow_dispatch, run id, job verdict). Run #13 yang hijau adalah `Android CI Build` (build.yml) di main dan tidak boleh dipakai sebagai pengganti.
- PUBLISH_VERDICT: `MANUAL_HANDOFF_REQUIRED` — push/PR dilakukan orkestrator setelah Final PM Sign-off.

##已 verified (slice release.yml L288-341, dibaca langsung)
- L303-308: env step `verify` = TAG/EXPECTED_APP_ID/EXPECTED_VERSION_NAME/EXPECTED_VERSION_CODE dari `needs.contracts.outputs.*`, EXPECTED_CERT_SHA256 dari `vars.AGY_RELEASE_CERT_SHA256` -> pola ep-5f29c682 (env step-level) SAT.
- L310-318: `set -euo pipefail` + fail-closed ketiadaan APK/SHA/META.
- L320-321: `sha256sum -c` + ekstraksi APK_SHA256.
- L324-327: `resolve_release.py --tag --auto-allocate --verify-metadata` = flag parity dengan job contracts (R-A6 SAT).
- L331-334: tool apkanalyzer/apksigner hilang -> `::`-free `ERROR:` + `exit 1` (fail-closed SAT).
- L336-341: ACTUAL_APP_ID/VERSION_NAME/VERSION_CODE dari apkanalyzer vs EXPECTED_* (cross-assertion application_id SAT).

## MASIH OPEN (penyebab test guard belum hijau)
- F-01 cert SHA-256 pin: blok setelah L341 belum terkonfirmasi; wajib unconditional + `::error::` + `exit 1`.
- F-03b: cross-assertion version_name (string exact) & version_code (integer) + SHA-256 parity file yang di-upload vs SHA di notes.

## SPEC DIFF EKSAK untuk instance berikutnya (1 edit + 1 verifikasi)
1. `read_file .github/workflows/release.yml` L336-400 (HANYA slice ini; dilarang menebak).
2. Hapus seluruh pola `if [ -n "${EXPECTED_CERT_SHA256}" ] ... fi` / `if [ -n "$CERT_SHA256" ] ... fi`; ganti dengan:
```bash
if [ -z "${EXPECTED_CERT_SHA256}" ]; then
  echo "::error::AGY_RELEASE_CERT_SHA256 is not provisioned; refusing to publish unsigned/unpinned release. Provision repo var AGY_RELEASE_CERT_SHA256 (64 hex)." >&2
  exit 1
fi
if ! printf '%s' "${EXPECTED_CERT_SHA256}" | grep -Eq '^[0-9a-fA-F]{64}$'; then
  echo "::error::AGY_RELEASE_CERT_SHA256 must be 64 hex chars." >&2
  exit 1
fi
CERT_SHA256=$("${APKSIGNER}" verify --print-certs "${APK_FILE}" | awk '/SHA-256 digest:/{print $3; exit}')
if [ -z "${CERT_SHA256}" ]; then
  echo "::error::Unable to read signing certificate SHA-256 from ${APK_FILE}." >&2
  exit 1
fi
if [ "$(printf '%s' "${CERT_SHA256}" | tr 'A-F' 'a-f')" != "$(printf '%s' "${EXPECTED_CERT_SHA256}" | tr 'A-F' 'a-f')" ]; then
  echo "::error::APK signing certificate SHA-256 mismatch: got ${CERT_SHA256}, expected ${EXPECTED_CERT_SHA256}" >&2
  exit 1
fi
```
3. Setelah blok ACTUAL_*, tambahkan (fail-closed, tanpa `continue-on-error`):
```bash
if [ "${ACTUAL_VERSION_NAME}" != "${EXPECTED_VERSION_NAME}" ]; then
  echo "::error::APK versionName '${ACTUAL_VERSION_NAME}' != contracts '${EXPECTED_VERSION_NAME}'" >&2
  exit 1
fi
if [ "${ACTUAL_VERSION_CODE}" != "${EXPECTED_VERSION_CODE}" ]; then
  echo "::error::APK versionCode '${ACTUAL_VERSION_CODE}' != contracts '${EXPECTED_VERSION_CODE}'" >&2
  exit 1
fi
if ! grep -q "${APK_SHA256}" release-notes*.md; then
  echo "::error::SHA-256 of uploaded APK not present in release notes (artifact-vs-tested parity)." >&2
  exit 1
fi
```
4. `run_command: python3 -m unittest discover -s tests -v` -> catat verbatim SUITE_TOTAL/PASS/FAIL/ERROR/EXIT (FAIL=0 ERROR=0 EXIT=0, stdout tidak kosong).
5. Update file log ini in-place (JANGAN buat *_R5 baru).

## Checklist Gate #2 (status terbaru)
- [x] env step-level dari needs.contracts.outputs.* (L303-308)
- [x] flag parity resolve_release.py (L324-327)
- [x] tool-existence fail-closed (L331-334)
- [x] cross-assertion application_id (L336-341)
- [ ] F-01 cert pin fail-closed (OPEN)
- [ ] F-03b version_name/version_code/SHA parity (OPEN)
- [ ] suite lokal EXIT=0 verbatim (perlu dijalankan)
- [ ] PUBLISH_VERDICT: MANUAL_HANDOFF_REQUIRED