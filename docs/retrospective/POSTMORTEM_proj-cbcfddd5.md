# Postmortem — Release APK Lengkap Berdasarkan Tag (proj-cbcfddd5)

**Status akhir:** PR #6 (commit `08c3cfb`, branch `feat/agy-remote-cbcfddd5`) dibuat orkestrator; handoff RESOLVED. QA R4 `APPROVED_LOCAL`, suite 193/193 EXIT=0.

## Metrik

| Metrik | Nilai |
|---|---|
| Total token proyek | 12,278,105 (devops 3,708,855; architect 3,374,333; pm 2,666,109; qa-tester 2,528,808) |
| Replanning | R1..R4 (4 addendum PRD) |
| Suite final | 193 PASS / 0 FAIL / 0 ERROR / EXIT=0 (PyYAML + stdlib-fallback) |

## Akar masalah (5 Whys ringkas)

1. **Gejala:** release berdasarkan tag tidak lengkap/terverifikasi; empat ronde replanning.
2. **Mengapa:** gate identitas artefak ditulis opsional (fail-open), `outputs:` ganda pada job `contracts`, dan bukti CI dipakai lintas workflow.
3. **Mengapa lolos:** tidak ada aturan yang mengikat verdict pada tuple bukti; tidak ada mekanisme supersession aturan lama.
4. **Akar:** proses review/QA menerima pernyataan tanpa bukti verbatim, dan pipeline belum menguji gate keamanan dengan fixture negatif.
5. **Tahap pencegahan ideal:** Planning + QA (guard ditulis sebelum implementasi, verdict wajib bukti).

## Pelajaran (kandidat aturan)

- PM: verdict penolak tanpa (kelas kegagalan + nama test/file + exit code verbatim + SHA) diperlakukan bukan defect -> NO_DELTA_REUSE (sudah di living SOP).
- devops: gate keamanan wajib fail-closed mutlak (`-z` + `::error::` + `exit 1`) sebelum langkah build/publish.
- architect/reviewer: setiap step yang memakai `${VAR}` wajib punya `env:` pada step yang sama; `outputs:` hanya satu blok per job.
- qa-tester: klaim status CI wajib menyertakan tuple (workflow, trigger, run id, job verdict).
