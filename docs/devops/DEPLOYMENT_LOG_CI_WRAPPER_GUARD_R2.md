# Deployment Log — CI Fix: Guard `wrapper-validation` pada Repo Tanpa Gradle Wrapper Jar (R2)

**Proyek:** agy-remote (`proj-5a5e2827`)  
**Role:** devops  
**Status:** LOCAL_VERIFIED — commit lokal dibuat, `MANUAL_HANDOFF_REQUIRED` untuk push/PR (orkestrator).

---

## 1. Insiden

| Item | Nilai |
|---|---|
| Workflow run | 53127594129 |
| Job | JVM Unit Tests (164516658187) |
| Head | `main` @ `03dce2a8` |
| Step gagal | Validate Gradle wrapper (`gradle/actions/wrapper-validation@v6`) |
| Annotation | `Wrapper validation failed: no Gradle Wrapper jars found. Did you forget to checkout the repository?` |

**Root cause:** repo hanya menyimpan `gradle/wrapper/gradle-wrapper.properties` dan memakai fallback `gradle` global dari `gradle/actions/setup-gradle@v6` (`if [ -x ./gradlew ]; then ./gradlew ...; else gradle ...; fi`). Step `wrapper-validation` dipanggil tanpa kondisi sehingga selalu gagal setelah regresi Node 24 diperbaiki.

## 2. Perubahan

- `.github/workflows/build.yml` & `.github/workflows/release.yml`: step `gradle/actions/wrapper-validation@v6` diberi guard
  `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`.
- Tidak memakai `continue-on-error`, step tidak dihapus, tidak ada file binary palsu (gradle-wrapper.jar) yang ditambahkan.
- Versi action Node 24 tetap terkunci: `actions/checkout@v7`, `actions/setup-java@v6`, `android-actions/setup-android@v4`, `gradle/actions/setup-gradle@v6`, `gradle/actions/wrapper-validation@v6`.
- Trigger/DAG/permissions tidak berubah (`build.yml`: push main + PR opened/synchronize/reopened; tanpa `pull_request.closed`/`pull_request_target`).
- `tests/test_wrapper_validation_guard.py`: guard helper dipertahankan ketat (literal comparison + anti `continue-on-error`), pakai stdlib-only, plus negative test EC-07/EC-08 (fail-closed bila guard hilang atau `continue-on-error` dipakai).
- `tests/test_devops_contracts.py`: kesepakatan versi action + count=1 per action per workflow tetap dikunci; tidak menduplikasi parser DAG (memakai `tests/workflow_dag_utils.py`).

## 3. Verifikasi Lokal (bukti)

| Perintah | Exit code | Ringkasan |
|---|---|---|
| `python3 -m unittest discover -s tests -v` | 0 | `Ran 129 tests in 5.959s` — `OK` |
| Validasi YAML `yaml.safe_load` (build.yml, release.yml) | 0 | `[('.github/workflows/build.yml', 'dict', 4), ('.github/workflows/release.yml', 'dict', 6)]` |

## 4. Status Distribusi

- Commit lokal dibuat di branch kerja (lihat `git log --oneline -1`).
- `git push` / PR: **MANUAL_HANDOFF_REQUIRED** — sandbox memblokir push; orkestrator menangani pre-push check + konfirmasi human.
- Rencana rollback & checklist rilis: lihat `docs/devops/RELEASE_AND_ROLLBACK.md` (tidak berubah oleh fix ini; guard bersifat aditif dan dapat di-rollback dengan revert commit).

## 5. Rollback Prosedur (ringkas untuk fix ini)

1. Revert commit guard → step wrapper-validation kembali tanpa kondisi (hanya lakukan jika wrapper jar sudah tersedia di repo).
2. Alternatif bila wrapper ditambahkan: hapus guard pada build.yml & release.yml lalu jalankan ulang workflow untuk memastikan validasi berjalan.
