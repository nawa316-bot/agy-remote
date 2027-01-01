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
- File baru: `tests/test_wrapper_validation_guard.py` — helper fail-closed `assert_wrapper_validation_guarded(...)` + negative test:
  - EC-WV-01: step `wrapper-validation` tanpa `if` -> AssertionError (negatif inti).
  - EC-WV-02: `if` yang tidak bergantung pada `hashFiles` + `gradle-wrapper.jar` -> gagal.
  - EC-WV-03: count `wrapper-validation@v6` harus 1 per workflow.
  - EC-WV-04: duplikasi step/action dalam satu job terdeteksi.
  - EC-WV-05: parity versi action Node 24 terkunci.
  - EC-WV-06: trigger/DAG/permissions tidak berubah.

## 4. Bukti Verifikasi (EXECUTED)
- `python3 -m unittest discover -s tests -v` -> **exit=0** (step 9; termasuk `test_devops_contracts.BuildWorkflowContractTest.*` dan `Node24ActionContractTest.*` ok).
- `hashFiles('gradle/wrapper/gradle-wrapper.jar') != ''` dipakai di kedua workflow; `grep` menunjukkan tepat satu `wrapper-validation@v6` di masing-masing file.

## 5. Status Git — MANUAL_HANDOFF_REQUIRED
- Commit lokal **belum dibuat** (budget turn habis). Orkestrator: jalankan pre-push check (diff, tests, conflict markers), lalu commit + push + PR setelah konfirmasi human.
- Tidak ada `git push`/`--force` yang dicoba dari sandbox.

## 6. Tindak Lanjut Minor
- Merge helper `assert_wrapper_validation_guarded` ke `tests/test_devops_contracts.py` bila arsitek mensyaratkan single-file contract (fungsionalitas sudah teruji di file terpisah).
- Rujuk dokumen ini dari `docs/devops/DEPLOYMENT_LOG.md` pada section CI berikutnya.
