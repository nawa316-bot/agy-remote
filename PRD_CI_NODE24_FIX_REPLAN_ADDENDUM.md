# PRD Addendum — Replanning Pasca QA REJECT (proj-bb10f596)

**Proyek:** agy-remote  
**Branch:** feat/agy-remote-1add1ead (PR #1)  
**State:** QA_VERIFICATION → REPLANNING  
**Trigger:** QA REJECT BUG-01 Major  

## 1. Change Control & Decision
- QA menemukan duplikasi step `actions/upload-artifact@v4` pada job `assemble-release` di `.github/workflows/release.yml` (sekitar baris 199 dan 206).
- Ini bukan regresi struktur trigger/DAG/permissions, melainkan duplikasi artifact upload yang melanggar EC-02 anti-duplikasi.
- Keputusan replanning: JANGAN menonaktifkan test `test_no_duplicate_steps_in_any_job`. Perbaiki workflow dengan satu langkah upload-artifact per artifact unik, atau gunakan struktur step yang tidak memicu parser duplikasi `uses` identik dalam job yang sama. Devops wajib memilih pendekatan yang mempertahankan dua artifact terpisah (`agy-remote-release-candidate` dan `agy-remote-r8-mapping-internal`) tanpa menghapus guard fail-closed.

## 2. Root Cause
Dua kebutuhan upload berbeda (release APK + SHA256 vs R8 mapping) ditulis sebagai dua step dengan `uses` yang sama persis, sehingga parser static contract mendeteksi keduanya sebagai duplikasi step key.

## 3. Task Replan
- **T-FIX-01 (devops)**: Perbaiki `.github/workflows/release.yml` job `assemble-release` agar tidak ada duplikasi `uses: actions/upload-artifact@v4`. Pertahankan struktur job/needs/DAG, permissions, trigger, concurrency, langkah sdkmanager, dan guard fail-closed. Jangan mengubah logika release/signing selain versi action.
- **T-FIX-02 (devops)**: Rerun `python3 -m unittest discover -s tests -v` (exit 0) dan validasi sintaks YAML kedua workflow menggunakan parser existing.
- **T-FIX-03 (devops)**: Tulis ringkasan perubahan + hasil test di `docs/devops/DEPLOYMENT_LOG.md` bagian CI fix; lakukan commit lokal di branch `feat/agy-remote-1add1ead`; laporkan commit hash. JANGAN git push/force.

## 4. Budget Token & Risiko per Fase
- Estimasi tambahan: **~15,000 token** (perbaikan YAML + rerun unittest + update log).
- Risiko R1: Perbaikan duplikasi dapat mempengaruhi artifact name/path; mitigasi: pertahankan dua artifact name berbeda dan `path` unik.
- Risiko R2: Static contract parser masih menganggap beberapa upload-artifact sebagai duplikasi jika hanya dibedakan `with.name`; mitigasi: verifikasi ekspektasi parser di `tests/workflow_dag_utils.py` / `tests/test_devops_contracts.py` terlebih dahulu; jika perlu konsolidasikan dua upload dalam satu step dengan `path` array tanpa menghapus logika fail-closed.
- Risiko R3: Sandbox tidak menjalankan Android SDK/Gradle; verifikasi hanya static contract + YAML parser. Mitigasi: jalankan semaksimal mungkin secara lokal lalu serahkan verifikasi JVM/Android ke CI.

## 5. Acceptance Criteria Update (tetap mengikuti brief awal)
- AC-01..AC-06 tetap berlaku; khusus AC-04/AC-05 wajib exit 0 setelah perbaikan duplikasi.
- Tidak ada perubahan test untuk membuat lulus palsu.

## 6. Team Plan
- devops: 1 personel — fokus T-FIX-01..T-FIX-03.
- Role lain tidak diaktifkan karena scope hanya perbaikan duplikasi workflow.