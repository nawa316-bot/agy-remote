# PRD — CI Fix: Guard Gradle Wrapper Validation pada Repo Tanpa Wrapper (proj-5a5e2827)

**Versi:** 1.0.0 (PLANNING)
**Pemilik:** PM (instance=pm)
**Status:** Menunggu Human Approval Gate #1
**Referensi bukti:** GitHub Actions run 53127594129, job "JVM Unit Tests" (164516658187), head main @03dce2a8, step "Validate Gradle wrapper" FAILED.

---

## 1. Latar Belakang & Akar Masalah (terverifikasi dari repo)

- Annotation kegagalan: `Wrapper validation failed: no Gradle Wrapper jars found. Did you forget to checkout the repository?`
- `.github/workflows/build.yml` (L53–L54) dan `.github/workflows/release.yml` (L60–L61) memanggil `gradle/actions/wrapper-validation@v6` **tanpa kondisi**.
- Repo hanya memiliki `gradle/wrapper/gradle-wrapper.properties`; **tidak ada** `gradlew`, `gradlew.bat`, maupun `gradle/wrapper/gradle-wrapper.jar`. Workflow memang dirancang memakai fallback `gradle` global dari `gradle/actions/setup-gradle@v6` (`if [ -x ./gradlew ]; then ./gradlew ...; else gradle ...; fi`).
- Setelah regresi Node 24 diperbaiki (setup-android@v4 dkk), job berjalan lebih jauh dan kini berhenti di step wrapper-validation yang *selalu* gagal pada repo tanpa wrapper jar ini.

## 2. Tujuan & Scope

**In scope**
1. Menjadikan step `Validate Gradle wrapper` kondisional: hanya berjalan bila `gradle/wrapper/gradle-wrapper.jar` ada, pada **kedua** workflow (`build.yml`, `release.yml`, seluruh job yang memilikinya).
2. Mempertahankan fallback `gradle` global untuk job unit/lint/assemble.
3. Memperbarui static contract tests (`tests/test_devops_contracts.py`, termasuk `Node24ActionContractTest`) agar memverifikasi guard kondisi dan tetap mengunci paritas action Node 24.
4. Kept: trigger, DAG/`needs`, `permissions`, `concurrency`, nama artifact, versi action.

**Non-goals (eksplisit)**
- Tidak menambahkan `gradle-wrapper.jar`/`gradlew` binary palsu atau hasil unduhan yang tidak terverifikasi checksum-nya.
- Tidak menghapus step wrapper-validation (repo tetap harus tervalidasi bila wrapper ditambahkan kelak).
- Tidak memakai `continue-on-error: true` (akan menyembunyikan wrapper tidak valid → melanggar fail-closed).
- Tidak mengubah versi action, trigger branch/tag, atau struktur DAG job.

## 3. User Stories

- **US-01** Sebagai maintainer, saya ingin CI `main` hijau kembali sehingga JVM Unit Tests, Android Lint, dan Assemble Debug APK berjalan.
- **US-02** Sebagai maintainer, saya ingin repo yang menambahkan Gradle wrapper di masa depan tetap otomatis tervalidasi (fail-closed bila jar tidak valid).
- **US-03** Sebagai QA, saya ingin regresi "step wrapper-validation tanpa guard" langsung tertangkap static contract test lokal (tanpa perlu menunggu GitHub Actions).

## 4. Acceptance Criteria (objektif, dapat diuji QA)

- **AC-01** Setiap step dengan `uses: gradle/actions/wrapper-validation@v6` di `build.yml` dan `release.yml` memiliki key `if` yang bergantung pada keberadaan `gradle/wrapper/gradle-wrapper.jar` (mis. `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`).
- **AC-02** Jumlah kemunculan action terkunci: `actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, `gradle/actions/setup-gradle@v6`, `gradle/actions/wrapper-validation@v6` = 1 per workflow untuk wrapper-validation (tidak 0, tidak >1); tidak ada referensi action legacy Node 20.
- **AC-03** `tests/test_devops_contracts.py` menyediakan helper (mis. `assert_wrapper_validation_guarded(workflow)`) yang: (a) lulus bila semua step wrapper-validation punya guard `if`; (b) **raise AssertionError** bila ada step wrapper-validation tanpa guard (negative test EC-01); (c) dipanggil di dalam method `unittest` yang benar-benar dieksekusi.
- **AC-04** Test tetap mengunci fallback gradle: teks step unit/lint/assemble memuat pola `if [ -x ./gradlew ]` dengan cabang `else` yang memanggil `gradle`.
- **AC-05** `python3 -m unittest discover -s tests -v` exit 0 dan kedua file workflow valid menurut `yaml.safe_load` (atau `tests/workflow_dag_utils.load_workflow` bila PyYAML absen) tanpa mengubah DAG `needs` yang ada.
- **AC-06** `docs/devops/DEPLOYMENT_LOG.md` memuat entri: root cause, file yang diubah, hasil test (exit code), commit hash lokal, dan status `MANUAL_HANDOFF_REQUIRED`.
- **AC-07** Perubahan di-commit lokal di branch kerja; tidak ada `git push`/force (diblokir sandbox).

## 5. Edge Case & Skenario Negatif (wajib diverifikasi)

- **EC-01 (negatif inti)** Step wrapper-validation **tanpa** `if` → test kontrak harus gagal (AssertionError), bukan lulus diam-diam.
- **EC-02** `gradle-wrapper.jar` **tidak ada** → step di-skip (outcome `skipped`), job lanjut ke `setup-gradle@v6` + `gradle testDebugUnitTest` (fallback). CI tidak boleh merah.
- **EC-03** `gradle-wrapper.jar` **ada** → step berjalan dan tetap fail-closed bila jar tidak valid (tanpa `continue-on-error`).
- **EC-04** Parser YAML kustom `tests/workflow_dag_utils.py` gagal mem-parse ekspresi `${{ ... }}` berisi kutip pada `if:` → DevOps wajib verifikasi via unittest; alternatif aman: `if: hashFiles('gradle/wrapper/gradle-wrapper.jar') != ''` (tanpa `${{ }}`), atau step `run` pendeteksi + `if: steps.<id>.outputs.present == 'true'`.
- **EC-05** Divergensi workflow: guard ditambahkan di `build.yml` tapi lupa di `release.yml` (atau sebaliknya) → test wajib iterasi kedua workflow.
- **EC-06** Duplikasi step (mis. dua wrapper-validation dalam satu job karena patch ganda) → `duplicate_step_keys` + count assertion harus gagal.
- **EC-07** `./gradlew` ada tapi tidak executable → fallback `gradle` tetap dipakai; tidak ada perubahan perilaku.

## 6. Rencana Task (DAG acyclic)

| ID | Owner | Task | Depends on |
|----|-------|------|------------|
| T-01 | devops | Tambah guard `if` pada step `Validate Gradle wrapper` di `build.yml` dan `release.yml` (satu bentuk kondisi identik di kedua file) | — |
| T-02 | devops | Tambah helper fail-closed + test di `tests/test_devops_contracts.py` (guard, negative test, paritas v6 tetap, fallback gradle) | T-01 |
| T-03 | qa-tester | Jalankan `python3 -m unittest discover -s tests -v`, validasi YAML build+release, tulis `docs/qa/QA_REPORT_WRAPPER_GUARD.md` | T-02 |
| T-04 | architect | Review kontrak (fail-closed, no masking, DAG/trigger/permissions tidak berubah) → `docs/review/ARCHITECT_REVIEW_WRAPPER_GUARD.md` | T-02 |
| T-05 | devops | Update `docs/devops/DEPLOYMENT_LOG.md` + commit lokal, laporkan hash | T-03, T-04 |

Tidak ada dependensi sirkular.

## 7. Team Plan (right-sized, dinamis)

| Role | Count | Model / Provider | Effort | Fokus |
|------|-------|------------------|--------|-------|
| architect | 1 | `Claude Sonnet 5.5 (High)` [antigravity] | high | Review fail-closed guard, konsistensi kontrak build/release, memastikan tidak ada masking kegagalan (eksplorasi Claude Antigravity; kuota Claude fresh 100%) |
| devops | 1 | `ds/deepseek-flash` [9router] | medium | Implementasi guard `if` di 2 workflow + helper/test kontrak + DEPLOYMENT_LOG (model code-specialist murah, terbukti 100% success di ledger) |
| qa-tester | 1 | `openrouter/moonshotai/kimi-k3.2-flash` [9router] | low | Verifikasi unittest exit 0 + validasi YAML + QA report (keluarga model berbeda, low-cost, kandidat eksplorasi ledger) |
| ui-ux / frontend / mobile / data-engineer / security-engineer | 0 | — | — | Tidak relevan: murni CI/CD YAML + Python test |

Alasan: scope hanya 2 file YAML + 1 file test + 1 dokumen log → 3 role cukup. Pembagian provider: antigravity 1/3 (33%), 9router 2/3 (67%) → memenuhi batas ≤70% per provider; tidak memakai Antigravity Gemini (weekly 0%) maupun `ds/deepseek-v4-pro` (riwayat reject/error tinggi).

## 8. Budget Token & Risiko per Fase

| Fase | Estimasi token | Catatan biaya/risiko |
|------|----------------|----------------------|
| Planning (PM) | ~12–20k | Dokumen ini; tanpa tool berat |
| Implementasi (devops) | ~35–55k | Edit terarah (edit_file slice), hindari baca ulang file penuh |
| QA verifikasi | ~20–35k | 1x run unittest + 1x validasi YAML; jangan ulang penuh log |
| Review (architect) | ~20–30k | Slice diff + grep, bukan seluruh repo |
| Commit & log | ~10–15k | 1 commit lokal |
| **Total** | **~100–155k** | Cukup dalam kuota 9router saat ini (~2.7 USD DeepSeek, ~4.2 USD OpenRouter) + kuota Claude Antigravity |

Risiko & mitigasi:
- **R-01** Parser YAML kustom `workflow_dag_utils.py` tidak menangani ekspresi `if` → mitigasi EC-04 (alternatif tanpa `${{ }}`).
- **R-02** Guard keliru diganti `continue-on-error` → melanggar AC-01/AC-03, ditolak di review architect.
- **R-03** Divergensi `build.yml` vs `release.yml` → test iterasi kedua workflow (EC-05).
- **R-04** Sandbox memblokir `git push`/`gh pr create` → commit lokal saja, status `MANUAL_HANDOFF_REQUIRED` dicatat; orkestrator menangani push/PR setelah konfirmasi human (tidak menahan approval).
- **R-05** Test baru ditulis tapi tidak dieksekusi (helper orphan) → AC-03(c) wajib.
- **R-06** Fallback `gradle` global berubah tanpa sengaja saat patch → AC-04 + EC-07.
