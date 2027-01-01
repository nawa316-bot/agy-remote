# Post-Mortem & Retrospective — proj-5a5e2827 (CI blocker: Gradle Wrapper Validation)

**Role:** knowledge-curator (instance=knowledge-curator)  
**Milestone:** CI Fix — Guard wrapper-validation pada repo tanpa Gradle wrapper jar  
**Status:** CLOSED (perbaikan & verifikasi selesai; sisa: usulan SOP menunggu approval human)  
**Klasifikasi insiden:** **Major (CI blocker, 0 data loss)** — job `JVM Unit Tests` gagal sebelum seluruh unit/lint/assemble berjalan.

---

## 1. Fakta & Bukti

| Item | Nilai |
|---|---|
| GitHub Actions run | `53127594129` |
| Job gagal | `JVM Unit Tests` (`164516658187`) |
| Head commit | `main @03dce2a8` |
| Step gagal | `Validate Gradle wrapper` (`gradle/actions/wrapper-validation@v6`) |
| Annotation | `Wrapper validation failed: no Gradle Wrapper jars found. Did you forget to checkout the repository?` |
| Step sebelumnya | `Set up Android SDK 35` + `Install SDK components` **PASS** (kegagalan Node 24 sudah teratasi lebih dulu) |
| Isi `gradle/wrapper/` | hanya `gradle-wrapper.properties` (tidak ada `gradlew`, `gradlew.bat`, `gradle-wrapper.jar`) |
| Desain workflow | fallback `gradle` global dari `gradle/actions/setup-gradle@v6` (`if [ -x ./gradlew ]` ... `else gradle ...`) |
| Perbaikan | guard `if: ${{ hashFiles('gradle/wrapper/gradle-wrapper.jar') != '' }}` di `build.yml` L53–L57 dan `release.yml` L60–L64 |
| Commit/PR | commit `89e6035`, branch `feat/agy-remote-5a5e2827`, PR https://github.com/nawa316-bot/agy-remote/pull/4 |
| Verifikasi | `QA_REPORT_WRAPPER_GUARD.md`: `python3 -m unittest discover -s tests` → `Ran 127 tests`, **OK**, exit 0; YAML `build.yml`/`release.yml` ter-parse sebagai mapping dengan key `jobs` |
| Traceability | `docs/qa/TRACEABILITY_MATRIX_WRAPPER_GUARD.md`; QA sign-off APPROVED (0 Critical / 0 Major) |

## 2. Metrik Proyek (milestone ini)

| Metrik | Nilai | Catatan |
|---|---|---|
| Task selesai | 1 insiden CI (fix + kontrak + laporan) | scope terbatas |
| Retry uptime CI | 1 run gagal (53127594129) | 0 rollback deployment |
| `qa_reject_rate` | 0/1 sign-off (APPROVED) | 1 observasi minor EC-07 |
| `avg_retry_per_task` | ~1 (satu ronde fix wrapper guard) | stabilitas setelah guard dipasang |
| Jumlah test suite | 127 test | exit 0 |
| Tokens proyek (s/d runtime) | 1.495.623 (devops 727k, architect 348k, qa 290k, pm 129k) | **indikasi biaya koordinasi tinggi** dibanding ukuran insiden 1 file workflow |
| Sumber kejadian sebelumnya | `DEPLOYMENT_LOG_WRAPPER_GUARD.md`, `DEPLOYMENT_LOG_CI_WRAPPER_GUARD_R2.md`, `ep-ee164778`, `ep-05dc452e`, `ep-2fab047b` | pola **>= 3x** sejenis |

## 3. 5 Whys

1. **Apa yang gagal?** Step `gradle/actions/wrapper-validation@v6` exit non-zero: tidak menemukan `gradle-wrapper.jar`.
2. **Mengapa bisa lolos ke job?** Step dipanggil tanpa kondisi, padahal repo memang tidak menyertakan wrapper jar.
3. **Mengapa repo tidak punya wrapper jar?** Desain proyek sengaja memakai `gradle` global dari `setup-gradle@v6` (hanya `gradle-wrapper.properties` yang disimpan).
4. **Mengapa desain itu tidak tercermin di CI?** Kontrak statis sebelumnya mengunci *keberadaan* action & versi Node 24, tetapi tidak mengunci *kondisi eksekusi* step berbasis artefak (artifact-dependent step).
5. **Mengapa tidak terkunci?** Belum ada aturan SOP: “step validator yang bergantung pada file harus ber-guard `hashFiles(...)` + negative test fail-closed”, sehingga setiap pengetatan action (Node 24 bump) memunculkan blocker baru di step berikutnya.

**Titik pencegahan paling awal:** tahap **Design/DevOps (CI design)** — coding kontrak uji statis.

## 4. Analisis Tambahan (proses, bukan hanya kode)

- **Pembacaan log terpotong saat budget tipis** → pengetatan negative test sempat ditinggal tanpa verifikasi ulang (`exit=1` tidak terbaca). Ini *process smell*, bukan sekadar bug kode.
- **Laporan QA pernah di-commit sebagai placeholder (`0799f7f`)**, lalu diganti; ini risiko jejak fakta salah di `main`.
- **Biaya token koordinasi** (1,49M untuk 1 fix YAML) menunjukkan ronde PM→Architect→DevOps→QA terlalu sedalam untuk kategori perubahan ini.

## 5. Klasifikasi Pelajaran

| Kategori | Isi | Rute |
|---|---|---|
| **Episodic only** | Kegagalan konkret run 53127594129, guard `hashFiles` di 2 workflow, guard pada `gradle-wrapper.jar` (bukan `gradlew`) | `episodic_memories` (`ep-ee164778`, `ep-05dc452e`, `ep-2fab047b`) — tersimpan |
| **Role/Playbook update (pola >= 2x)** | (a) Step GitHub Action berbasis artefak WAJIB ber-guard `if: ${{ hashFiles('<path>') != '' }}` + negative test fail-closed; (b) Repo boleh memakai fallback tooling global asal didokumentasikan & dikunci test; (c) Setelah mengetatkan negative test, wajib jalankan ulang full suite & tampilkan log utuh | PR ke `team-brain/playbooks/static-contract-testing.md` + `team-brain/roles/devops.md` (**MENUNGGU_APPROVAL_HUMAN**) |
| **Template update** | Belum ada — tidak ada boilerplate reuse baru pada milestone ini | — |

## 6. Keputusan & Tindak Lanjut

| ID | Tindakan | Owner | Status |
|---|---|---|---|
| RM-01 | Guard `hashFiles('gradle/wrapper/gradle-wrapper.jar')` di `build.yml` & `release.yml`, tanpa ubah DAG/trigger/permissions | devops | **DONE** (commit `89e6035`) |
| RM-02 | Kunci kontrak: parity Node 24 (`checkout@v7`, `setup-java@v6`, `setup-android@v4`, `setup-gradle@v6`, `wrapper-validation@v6`), count=1/action, fallback `gradle` global, EC-01..EC-06 fail-closed | devops + qa | **DONE** (127 test OK) |
| RM-03 | Definisi eksplisit EC-07 agar tidak ada named EC tanpa test method | pm | OPEN (observasi QA) |
| RM-04 | Usulan SOP artifact-guard → `team-brain/` | knowledge-curator | **MENUNGGU_APPROVAL_HUMAN** |
| RM-05 | Larang commit dokumen laporan dalam keadaan placeholder; verifikasi log test utuh sebelum commit | semua role | **MENUNGGU_APPROVAL_HUMAN** |
| RM-06 | Pertimbangkan penyederhanaan ronde untuk perubahan CI 1 file (budget token) | pm + architect | OPEN |

## 7. Kondisi DoD Retrospective
- [x] Post-mortem tersimpan dengan metrik proyek.
- [x] Setiap usulan SOP memiliki bukti (run id, commit `89e6035`, log 127 test OK, file EC test).
- [x] Tidak ada perubahan SOP langsung ke `team-brain/` (menunggu persetujuan Architect/User).
- [x] Tanpa perubahan kode produksi Android; ruang lingkup tetap pada CI + static contract test.
- [ ] RM-03/RM-06 perlu keputusan PM/Architect pada siklus berikutnya.

**Status handoff:** `MANUAL_HANDOFF_REQUIRED` untuk `git push`/PR dokumentasi — sandbox memblokir push; orkestrator menangani commit+push setelah konfirmasi human.