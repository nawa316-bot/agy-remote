# Review Findings — CI Wrapper Validation Guard (proj-5a5e2827) — Round 2

Reviewer: architect | Scope: guard `gradle/actions/wrapper-validation@v6` di `build.yml` & `release.yml` + kontrak test.
Verdict: **REQUEST CHANGES (1 blocker)** — perbaikan workflow sudah benar; test baru tidak boleh di-merge karena bergantung pada PyYAML yang tidak tersedia di job CI `contracts`.

Catatan proses: architect tidak boleh menjalankan `python3`; klaim "exit=0" di DEPLOYMENT_LOG_WRAPPER_GUARD.md berasal dari sandbox DevOps (yang jelas memiliki PyYAML). Perintah `git status` ditolak, jadi status commit lokal tidak terverifikasi oleh architect.

| Severity | File | Finding | Recommendation | Status |
| --- | --- | --- | --- | --- |
| Critical | tests/test_wrapper_validation_guard.py | `import yaml` (PyYAML, non-stdlib) di L19. Seluruh suite adalah stdlib-only (test_qa/test_security/test_devops + `workflow_dag_utils.py`); job CI `contracts` hanya memakai `actions/setup-python@v5` tanpa `pip install`. Di runner, `unittest discover` akan gagal `ModuleNotFoundError: yaml` -> job `contracts` merah -> seluruh DAG (`unit`, `lint`, `assemble`) dan release terblokir. Lolos di sandbox lokal hanya karena PyYAML kebetulan terpasang (false green). | Hapus `import yaml`. Pakai `from tests.workflow_dag_utils import load_workflow, parse_workflow_text` (dengan fallback `except ImportError` seperti test_devops_contracts.py). `yaml.safe_load(text)` -> `parse_workflow_text(text)`; `load_workflow(path)` untuk file. Parser stdlib sudah mengembalikan `if` sebagai string utuh (`${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`) sehingga assertion yang ada tetap berlaku. Jangan menambah `pip install pyyaml` ke workflow (mengubah scope CI & supply chain). | Open |
| Major | tests/test_wrapper_validation_guard.py | Helper `assert_wrapper_validation_guarded` berdiri sendiri di file test, bukan di modul bersama `tests/workflow_dag_utils.py` (aturan single-owner helper). Risiko divergensi DevOps vs QA. | Pindahkan helper + konstanta `WRAPPER_VALIDATION`/`JAR_PATH` ke `workflow_dag_utils.py` (atau import dari sana) dan biarkan file test hanya berisi test. Boleh ditunda jadi follow-up jika blocker di atas ditutup, tetapi catat di log. | Open |
| Minor | tests/test_wrapper_validation_guard.py | Helper hanya memeriksa substring `hashFiles`, path, `!=`, `''`. Ekspresi seperti `${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' || always() }}` masih lolos; `continue-on-error` pada step itu tidak dicek di helper (hanya lewat assertNotIn raw-text di test_devops_contracts). | Bandingkan `if` setelah normalisasi spasi dan kutip terhadap literal `${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}`; assert `"continue-on-error" not in step`. Tambah negative test `|| always()` dan `continue-on-error: true`. | Open |
| Minor | docs/devops/DEPLOYMENT_LOG_WRAPPER_GUARD.md | Drift dokumen vs kode: §3 mendaftar EC-WV-01..06 (termasuk "duplikasi step", "parity Node 24", "trigger/DAG/permissions tidak berubah") yang tidak cocok dengan test sebenarnya (EC01 unguarded, EC02 wrong path, EC03 duplicate wrapper step, EC04 legacy version, EC05 missing step, EC06 `== ''`). §5 menyatakan commit lokal belum dibuat. | Selaraskan daftar EC dengan test nyata; tulis hash commit setelah commit. | Open |
| Minor | docs/devops/DEPLOYMENT_LOG.md | Task 5 meminta ringkasan di `docs/devops/DEPLOYMENT_LOG.md`; fix hanya ditulis ke file terpisah, dan DEPLOYMENT_LOG.md tidak merujuknya. (Log lama adalah versi 1.0.0; dokumen terpisah dapat diterima bila dirujuk.) | Tambah satu section/tautan ke DEPLOYMENT_LOG_WRAPPER_GUARD.md. | Open |
| Info | .github/workflows/build.yml, release.yml | Guard `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` ada tepat 1x per workflow (job `unit`), identik di kedua file, tanpa `continue-on-error`. Fail-closed: jika jar ditambahkan, validasi otomatis aktif. | Tidak ada. | Closed (Verified) |
| Info | build.yml, release.yml | DAG (`contracts->unit->lint->assemble-*`; release 6 job), trigger, `permissions`, concurrency, versi action Node 24 (checkout@v7, setup-java@v6, setup-android@v4, setup-gradle@v6, wrapper-validation@v6) tidak berubah; fallback `if [ -x ./gradlew ] ... else gradle ...` utuh; job lint/assemble tidak memakai wrapper-validation. | Tidak ada. | Closed (Verified) |
| Info | tests/test_devops_contracts.py | Node24ActionContractTest tidak diubah (count wrapper-validation@v6 == 1 per file tetap valid karena `if:` bukan baris `uses`); EC-CI-* tetap relevan. | Tidak ada. | Closed (Verified) |

## ADR-to-Code Symbol Parity Check
- Action versions: parity OK. Concurrency group `build-${{ github.workflow }}-${{ github.ref }}` / `release-...`: parity OK.
- PRD_CI_WRAPPER_VALIDATION_FIX (guard hashFiles) vs workflow: parity OK.
- Log (EC-WV-01..06) vs test (EC01..06): drift (lihat Minor di atas).

## Syarat approval (re-review)
1. Hapus dependensi PyYAML dari `tests/test_wrapper_validation_guard.py` (stdlib-only via `workflow_dag_utils`).
2. DevOps/QA jalankan ulang `python3 -m unittest discover -s tests -v` (exit 0) dan laporkan; idealnya pada interpreter tanpa PyYAML.
3. Commit lokal; push/PR: MANUAL_HANDOFF_REQUIRED (orkestrator).
