# Review Findings — CI Wrapper Validation Guard (proj-5a5e2827)

Reviewer: architect | Scope: fail-closed guard `gradle/actions/wrapper-validation@v6` di `build.yml` & `release.yml`
Verdict: **REQUEST CHANGES** — guard belum ada di working tree; tidak ada yang bisa di-approve.
Bukti: `build.yml` L52-L53 dan `release.yml` L59-L60 masih memanggil `wrapper-validation@v6` tanpa `if:`; `tests/test_devops_contracts.py` belum memiliki test guard; `docs/devops/DEPLOYMENT_LOG.md` belum diperbarui; tidak ada handoff/commit dari DevOps/QA.

| Severity | File | Finding | Recommendation | Status |
| --- | --- | --- | --- | --- |
| Critical | .github/workflows/build.yml | Step `Validate Gradle wrapper` (job `unit`) masih tanpa kondisi; gagal deterministik karena repo tidak punya `gradle/wrapper/gradle-wrapper.jar` (run 53127594129). | Tambahkan `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` pada step itu saja (fail-closed: jar ada -> wajib tervalidasi; jar tidak ada -> skip, fallback `gradle` global). Jangan `continue-on-error`. | Open |
| Critical | .github/workflows/release.yml | Step yang sama di job `unit` release belum di-guard; tag release akan gagal di gate yang sama. | Guard identik dengan build.yml (string kondisi harus byte-identik). | Open |
| Major | tests/test_devops_contracts.py | Node24ActionContractTest hanya menghitung substring `wrapper-validation@v6` (==1); tidak mengunci kondisional, sehingga step tanpa guard atau dengan guard lemah (mis. `if: always()`, `continue-on-error`) lolos. | Tambah test per-job: step `uses: gradle/actions/wrapper-validation@v6` ada tepat 1x, hanya di job `unit`, dengan `if` == `${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`; `continue-on-error` tetap absen (assertNotIn sudah ada). Count versi Node 24 (checkout 4/5, setup-java 3/4, setup-android 3/4, setup-gradle 3/3, wrapper 1/1) dan DAG/trigger/permissions tidak berubah. | Open |
| Major | tests/test_devops_contracts.py | Belum ada negative test guard (EC-*): step tanpa `if`, `if` bergantung pada hal lain (`always()`, `true`, `hashFiles` path salah), atau `continue-on-error: true` harus ditolak. | Buat helper `validate_wrapper_validation_guard(wf)` (raise AssertionError) di tests/workflow_dag_utils.py (single-owner, dipakai DevOps & QA) + negative test via `parse_workflow_text`. Parser stdlib mengembalikan `if` sebagai string; bandingkan setelah strip. | Open |
| Major | tests/workflow_dag_utils.py | Parser stdlib menganggap `{` ... `}` di awal nilai sebagai flow mapping; nilai `${{ ... }}` diawali `$` sehingga aman, tetapi perlu dibuktikan lewat test (hindari regresi jika `if:` ditulis tanpa `${{ }}`). | Tambah test parse `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` -> string utuh; validator menerima bentuk `${{ expr }}` maupun `expr` hanya jika ekspresi ternormalisasi sama. | Open |
| Minor | docs/devops/DEPLOYMENT_LOG.md | Belum ada section fix wrapper-validation beserta bukti verifikasi (unittest exit 0, YAML valid). | Tambah section dengan run ID 53127594129, root cause, diff ringkas, hasil test, dan catatan follow-up: menambah wrapper valid (gradlew + jar) bersifat backlog terpisah; jangan commit binary tanpa verifikasi checksum resmi. | Open |
| Info | build.yml, release.yml | Job `lint`, `assemble-debug`, `assemble-release` tidak memakai wrapper-validation (hanya `unit`). Tidak perlu guard tambahan; jangan menambah step baru (ubah count test). | Pertahankan; DAG (`contracts->unit->lint->assemble`) dan permissions tidak boleh berubah. | Noted |
| Info | sandbox | Architect tidak boleh menjalankan `python3`; eksekusi `python3 -m unittest discover -s tests -v` + `yaml.safe_load` kedua workflow wajib dilakukan DevOps/QA dan dilaporkan sebagai bukti (exit 0). | Lampirkan output di DEPLOYMENT_LOG.md. | Open |

## ADR-to-Code Symbol Parity Check
- Action versions (ADR Node24): checkout@v7, setup-java@v6, setup-android@v4, setup-gradle@v6, wrapper-validation@v6 — **parity OK** di kedua workflow saat ini (belum berubah).
- Concurrency group `build-${{ github.workflow }}-${{ github.ref }}` / `release-...` — **parity OK**.
- Guard wrapper-validation — **BELUM ADA** (drift antara PRD_CI_WRAPPER_VALIDATION_FIX dan implementasi).

## Riwayat (ditutup)
- CI Node 24 Action Upgrade: Applied/Verified (lihat `docs/review/PM_FINAL_SIGNOFF_CI_NODE24.md`).

