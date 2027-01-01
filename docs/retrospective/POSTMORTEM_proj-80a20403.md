# Postmortem — agy-remote CI Trigger & Publish Bootstrap (proj-80a20403)

**Proyek:** agy-remote (`proj-80a20403`)
**State:** RETROSPECTIVE
**Fokus:** CI workflow untuk push main dan pull request; publish repository ke GitHub
**Tanggal:** (sesuai run)

---

## 1. Ringkasan
- Workflow `build.yml` final: trigger `push` branches `[main]` dan `pull_request` branches `[main]` types `[opened, synchronize, reopened]`. DAG 4 job: `contracts -> unit -> lint -> assemble-debug`. Least privilege `permissions.contents: read`. `concurrency.cancel-in-progress: true`.
- Static contract test suite (91 tests) PASS secara deterministik di sandbox (`Ran 91 tests ... OK` 0.205s).
- Publish repository ke GitHub terkendala sandbox (binary `git`/`gh` diblokir, exit 126) -> **MANUAL_HANDOFF_REQUIRED**; perintah siap-salin tersedia di `docs/devops/PUBLISH_HANDOFF.md`.
- Review Architect R6 FINAL APPROVED; PM Final Sign-off APPROVED.

## 2. Data Faktual
- File workflow: `.github/workflows/build.yml`, `.github/workflows/release.yml`.
- Bukti test: `python3 -m unittest discover -s tests -v` -> exit=0, 91 test PASS (lihat `DEPLOYMENT_LOG.md` §4.1).
- Release resolver parity check: `python3 .github/scripts/resolve_release.py --tag v1.0.0` -> exit=0, output `{"tag":"v1.0.0","application_id":"com.agy.remote","version_name":"1.0.0","version_code":1}`.
- Review: `docs/review/ARCHITECT_REVIEW_CI_TRIGGER_R6_FINAL.md`; `docs/review/PM_FINAL_SIGNOFF_CI_PUBLISH.md`.

## 3. Analisis Akar Masalah & Pelajaran

### 3.1 Lingkungan sandbox membatasi git/gh -> manual handoff (bukan kegagalan kode)
- **Gejala:** Pembuatan repo, push, dan branch protection tidak dapat dieksekusi di sandbox.
- **Akar masalah:** Sandbox tidak mengizinkan binary `git` dan `gh` untuk role devops/architect (`SANDBOX_DENIED` exit 126); tidak ada kredensial GitHub.
- **Tahap pencegahan:** Handoff documentasi sejak awal untuk langkah memerlukan akses eksternal.
- **Pelajaran:** Dokumentasi manual handoff dengan perintah idempoten (Opsi A/B) dan batasan sandbox yang jelas.

### 3.2 Static contract testing sebagai gerbang pra-CI terbukti efektif (pola >= 2 proyek)
- **Gejala:** Tidak dapat menjalankan `./gradlew testDebugUnitTest` di sandbox karena tidak ada Android SDK/Gradle.
- **Akar masalah:** Ketiadaan toolchain native di sandbox.
- **Tahap pencegahan:** Menulis static contract tests (Python stdlib unittest) yang memvalidasi workflow, DAG, least-privilege, version parity, dan aturan keamanan sebelum CI nyata.
- **Pelajaran:** Static contract tests deterministik menjadi gate pertama di `build.yml` dan `release.yml`, terbukti 91/91 PASS.

### 3.3 Single parser untuk validasi workflow mencegah duplikasi/divergensi
- **Gejala:** Risiko parser YAML duplikat/divergen antar test.
- **Akar masalah:** Tidak ada pemilik tunggal parser.
- **Tahap pencegahan:** Penggunaan modul bersama `tests/workflow_dag_utils.py` untuk semua validasi DAG/trigger.
- **Pelajaran:** QA dan DevOps wajib mengimpor dari modul bersama, bukan menyalin logika validasi.

### 3.4 Config trigger tanpa `closed` dan `pull_request_target` mencegah build ganda & risiko secret
- **Gejala:** Potensi build penuh ganda jika menambah `pull_request.closed`; risiko secret exposure jika `pull_request_target`.
- **Akar masalah:** Kurangnya pemahaman awal tentang mekanisme trigger GitHub Actions.
- **Tahap pencegahan:** Keputusan final D-CI-01 oleh Architect: `push main` + PR types `opened/synchronize/reopened`, TANPA `closed`, TANPA `target`.
- **Pelajaran:** Konfigurasi trigger dikunci; perubahan wajib ADR baru.

## 4. Klasifikasi Pelajaran
- **Episodic Only:** Manual publish handoff untuk proyek ini.
- **Playbook / Role Update:** Usulan promosi static contract testing, DAG validation, dan version parity gate (pending approval Architect/User).
- **Template Update:** Tidak ada perubahan template baru.

## 5. Role Evolutions (Rekomendasi antar peran)
1. **qa-tester → devops:** Gunakan `tests/workflow_dag_utils.py` sebagai satu-satunya parser; jangan duplikasi logika validasi di `test_devops_contracts.py` atau `test_qa_contracts.py`.
2. **devops → architect:** Dokumentasikan manual publish handoff dengan perintah idempoten dan batas sandbox; jangan otomasi pembuatan repo di workflow CI (chicken-and-egg & least privilege).
3. **architect → devops:** Jaga trigger `build.yml` sesuai D-CI-01; penambahan `pull_request.closed`/`pull_request_target` wajib ADR/amandemen PRD baru.
4. **pm → devops:** Final sign-off harus mengonfirmasi static contract suite 100% dan langkah manual publish sudah terdokumentasi sebelum gitflow dijalankan.

## 6. Evidence
- `build.yml` L4-L8: trigger `push[main]` + `pull_request[main, types=opened/synchronize/reopened]`.
- `build.yml` L10-L15: `permissions.contents: read`, `concurrency.cancel-in-progress: true`.
- `DEPLOYMENT_LOG.md` §4.1: `Ran 91 tests ... OK` (exit 0).
- `ARCHITECT_REVIEW_CI_TRIGGER_R6_FINAL.md` §2: resolusi final AC-CI-03/AC-CI-04.
- `PUBLISH_HANDOFF.md` §0: status MANUAL_HANDOFF_REQUIRED.

## 7. Next Actions
- **Operator/Human:** Jalankan `docs/devops/PUBLISH_HANDOFF.md` §1.1-§1.4 (`gh auth`, `gh repo create`, `git push -u origin main`, branch protection).
- Setelah run pertama CI hijau, update `DEPLOYMENT_LOG.md` dengan ID run sebagai bukti.
- **Follow-up:** Commit Gradle wrapper 8.9 (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`) untuk menyederhanakan fallback `setup-gradle`.
