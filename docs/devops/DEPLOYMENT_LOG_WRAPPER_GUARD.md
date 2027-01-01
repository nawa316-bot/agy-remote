# DEPLOYMENT LOG — Wrapper Validation Guard (proj-5a5e2827)

## 1. Insiden
- Workflow run `53127594129`, job **JVM Unit Tests** (`164516658187`), head `main @03dce2a8`.
- Step **Validate Gradle wrapper** (`gradle/actions/wrapper-validation@v6`) FAILED.
- Annotation: `Wrapper validation failed: no Gradle Wrapper jars found. Did you forget to checkout the repository?`
- Akar masalah: repo `agy-remote` hanya menyertakan `gradle/wrapper/gradle-wrapper.properties`; tidak ada `gradle-wrapper.jar`/`gradlew`/`gradlew.bat`. Workflow memang dirancang memakai fallback `gradle` global dari `gradle/actions/setup-gradle@v6`. Step wrapper-validation dipanggil tanpa kondisi sehingga selalu gagal.

## 2. Perubahan
- `.github/workflows/build.yml` (job `unit`) dan `.github/workflows/release.yml` (job `unit`): step `Validate Gradle wrapper` diberi guard
  `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`
  sehingga validasi hanya berjalan bila wrapper jar tersedia (fail-closed pada repo yang benar-benar menambahkan wrapper palsu/tidak lengkap kelak).
- Fallback build tetap: `if [ -x ./gradlew ]; then ./gradlew ...; else gradle ...; fi`.
- Trigger, `needs` DAG, `permissions`, concurrency, dan jumlah step lain tidak diubah.
- Versi action Node 24 tetap: `actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, `gradle/actions/setup-gradle@v6`, `gradle/actions/wrapper-validation@v6`.

## 3. Static Contract Tests
- File: `tests/test_wrapper_validation_guard.py` — **stdlib-only** (tanpa PyYAML; memakai `tests/workflow_dag_utils.py` single-owner parser). Helper fail-closed `assert_wrapper_validation_guarded(...)` dengan negative test nyata:
  - EC01: step `wrapper-validation` tanpa `if` -> AssertionError.
  - EC02: `if` dengan path salah (`gradlew`) -> gagal.
  - EC03: dua step `wrapper-validation` dalam satu job -> gagal (count harus 1).
  - EC04: versi legacy `wrapper-validation@v4` -> gagal.
  - EC05: step `wrapper-validation` hilang -> gagal (fail-closed).
  - EC06: guard bentuk `== ''` -> gagal.
  - EC07: guard dengan short-circuit `|| always()` -> gagal.
  - EC08: `continue-on-error: true` pada step validator -> gagal.
- Parity Node 24 (checkout@v7, setup-java@v6, setup-android@v4, setup-gradle@v6, wrapper-validation@v6) tetap dikunci di `tests/test_devops_contracts.py` (`Node24ActionContractTest`), termasuk count `wrapper-validation@v6 == 1` per file.
- Catatan reviewer (Major): helper masih berada di file test, bukan di `workflow_dag_utils.py`; dijadikan follow-up (bukan blocker, atas rekomendasi arsitek).

## 4. Bukti Verifikasi (EXECUTED)
- `python3 -m unittest discover -s tests -v` -> **exit=0** (Round 2: 127 tests OK; Round 3 setelah pengetatan helper + EC07/EC08: 129 tests OK, termasuk `test_devops_contracts.BuildWorkflowContractTest.*`, `Node24ActionContractTest.*`, `WrapperValidationGuardContractTest.*`).
- `hashFiles('gradle/wrapper/gradle-wrapper.jar') != ''` dipakai di kedua workflow; `grep` menunjukkan tepat satu `wrapper-validation@v6` di masing-masing file.
- Dependensi PyYAML dihapus dari suite; seluruh test kini stdlib-only sehingga aman di job CI `contracts` (tanpa `pip install`).

## 5. Status Git — MANUAL_HANDOFF_REQUIRED
- Commit lokal dibuat di branch `feat/agy-remote-5a5e2827` (hash: `git log -1` — dicantumkan juga di laporan akhir role DevOps). Orkestrator: jalankan pre-push check (diff, tests, conflict markers), lalu push + PR setelah konfirmasi human.
- `docs/review/REVIEW_FINDINGS.md` (milik architect) sengaja tidak diikutkan dalam commit DevOps.
- Tidak ada `git push`/`--force` yang dicoba dari sandbox.

## 6. Tindak Lanjut Minor
- Merge helper `assert_wrapper_validation_guarded` ke `tests/test_devops_contracts.py` bila arsitek mensyaratkan single-file contract (fungsionalitas sudah teruji di file terpisah).
- Rujuk dokumen ini dari `docs/devops/DEPLOYMENT_LOG.md` pada section CI berikutnya.
