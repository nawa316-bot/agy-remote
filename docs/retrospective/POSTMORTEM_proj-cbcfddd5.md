# Postmortem — Release APK Lengkap Berdasarkan Tag (proj-cbcfddd5)

**Status akhir:** `SCOPE_VERDICT=APPROVED_LOCAL`; `PUBLISH_HANDOFF=RESOLVED`; `RELEASE_CI=CI_CONFIRM_PENDING`.

Orkestrator telah menyelesaikan GitFlow/publish: commit `01d215a` (`01d215a9bbdd` pada data run), branch `feat/agy-remote-cbcfddd5`, PR #6: https://github.com/nawa316-bot/agy-remote/pull/6. QA R4 menyetujui scope lokal dengan suite 193/193 dan EXIT=0.

**Batas bukti CI:** pada pemeriksaan terakhir, Run #16/id `53183838502` adalah workflow **Android CI Build** (`.github/workflows/build.yml`), branch `feat/agy-remote-cbcfddd5` @ `01d215a9bbdd`, status `in_progress`; job Static Contract Suite `164693455377` = success dan JVM Unit Tests `164693501093` = in_progress. Run ini **bukan** run `.github/workflows/release.yml` dan tidak melunasi verifikasi release berdasarkan tag.

## Metrik

| Metrik | Nilai |
|---|---|
| Total token proyek | 12.329.433 |
| Token per role | devops 3.708.855; architect 3.374.333; pm 2.717.437; qa-tester 2.528.808; knowledge-curator 0 pada data sesi |
| Replanning fitur | R1–R4 |
| Suite final QA R4 | SUITE_TOTAL=193; PASS=193; FAIL=0; ERROR=0; SKIP=0; EXIT=0 |
| Mode verifikasi suite | PyYAML 6.0.3 dan stdlib-fallback; keduanya 193/193 EXIT=0 |
| Publish | Commit `01d215a` pushed; PR #6 dibuat orkestrator |
| CI target release | `CI_CONFIRM_PENDING`; belum ada tuple run release.yml yang hijau |

## Insiden dan akar masalah

1. **Kontrak workflow tidak konsisten:** job `contracts` sempat memiliki blok `outputs:` ganda, `needs:` menduplikasi contracts, dan beberapa step memakai variabel tanpa `env:` pada step yang sama.
2. **Gate identitas artefak fail-open:** pola opsional pada pemeriksaan sertifikat dan belum lengkapnya cross-assertion metadata APK terhadap `needs.contracts.outputs.*` memungkinkan kontrol keamanan dilewati.
3. **Harness dan pelaporan bukti:** run sebelumnya memiliki 2 FAIL dan 1 ERROR. Dua FAIL berkaitan dengan guard implementasi; ERROR tidak memiliki traceback yang dapat dikutip verbatim. Setelah perbaikan implementasi dan harness, suite menjadi 193/193 tanpa melonggarkan assertion guard.
4. **Bukti CI tertukar:** run build.yml pernah diperlakukan seolah-olah dapat memverifikasi release.yml, padahal workflow dan trigger berbeda.
5. **Loop proses tanpa delta:** verdict penolak tanpa nama test/exit code/SHA dan eskalasi tanpa delta artefak memicu ronde baru. Ini adalah masalah proses, bukan defect fitur tambahan.

### 5 Whys ringkas

- **Gejala:** release-by-tag memerlukan empat replanning dan beberapa eskalasi proses.
- **Mengapa:** kontrak workflow dan gate keamanan belum lengkap, sementara verdict tidak selalu terikat pada artefak dan bukti verbatim.
- **Mengapa lolos:** review/QA belum konsisten memakai tuple suite, SHA, dan CI; log status juga dapat menjadi basi.
- **Akar:** tidak ada kontrak bukti dan supersession yang tegas pada Planning/QA/review.
- **Pencegahan ideal:** guard ditulis sebelum implementasi, delegasi atomik, verdict terikat SHA/test/exit code, dan CI diverifikasi berdasarkan workflow serta trigger target.

## Klasifikasi pelajaran

- **Episodic only:** commit `01d215a`, PR #6, Run #16/id `53183838502`, job ID, hash release.yml `7ecdf4588a3a8fd7a4c34e8a09fe0189e6c419a3`, dan hasil suite R4.
- **Playbook/role update:** pola fail-closed, env/outputs parity, tuple bukti CI, NO_DELTA_REUSE, SUPERSEDED_BY_DELTA, dan terminal closure sudah tercatat pada living SOP (antara lain SOP-B3, SOP-C3–C7, SOP-C9–C13). Tidak dibuat aturan atau PR team-brain duplikat.
- **Template update:** tidak ada usulan template baru dengan bukti yang belum tercakup aturan existing.

## Tindakan dan sisa verifikasi

- Gate sertifikat dan metadata APK telah diperbaiki menjadi fail-closed; guard R2/R3 tidak diregresi atau dilonggarkan.
- Publish branch/PR telah dilakukan orkestrator; sub-agent tidak melakukan push.
- Satu-satunya verifikasi remote yang masih terbuka adalah run **release.yml** dengan tuple `(workflow, trigger=push tag v*.*.* atau workflow_dispatch, run id, job verdict)`. Sampai tuple itu hijau, jangan menulis bahwa release remote telah sukses.
- Tidak ada IMPL_DEFECT terbuka pada bukti QA R4; status CI pending bukan alasan retry implementasi.

## Rule impact tracking

Baseline yang tercatat pada living SOP mencakup retry akibat git_blocked ≥4, duplikasi ID SOP dua pasang, eskalasi tanpa delta, dan penumpukan file `_R*` per iterasi. **Hasil sesudah validasi: BELUM_TERUKUR.** Tidak ada output `tim-dev --selfdev-impact` atau `/selfdev-impact` dalam bukti yang tersedia dan curator tidak menjalankan command; karena itu tidak diklaim bahwa seluruh metrik sudah turun menjadi nol.

## Pelajaran utama

- PM/reviewer: verdict wajib mengikat kelas kegagalan, file/test, exit code verbatim, dan SHA; tanpa delta jangan membuka ronde baru.
- DevOps: gate keamanan artefak wajib fail-closed sebelum build/publish dan metadata APK harus dicocokkan dengan contracts outputs.
- Architect/QA: satu job hanya memiliki satu blok `outputs:`; setiap `${VAR}` pada run script harus memiliki env yang sesuai.
- Semua role: run build.yml tidak pernah menggantikan run release.yml; pisahkan scope lokal, publish, dan CI target.
- Curator: perbarui living postmortem/log in-place ketika ada bukti publish atau CI lebih baru; jangan membuat file `_R5` atau SOP duplikat.
