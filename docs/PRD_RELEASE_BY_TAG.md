# PRD — Release APK Lengkap Berdasarkan Tag (`agy-remote`, proj-cbcfddd5)

**Versi:** 1.4.0 (REPLANNING R4 — `qa_rejected/CODE_FAILURE` lokal EXIT=1; addendum wajib: `docs/PRD_RELEASE_BY_TAG_REPLAN_R4.md`)
**Pemilik:** PM (instance=pm)
**Status:** REVISED — menunggu re-review architect (Gate #2 publish tetap ditahan)
**Addendum wajib baca:** `docs/PRD_RELEASE_BY_TAG_REPLAN_R1.md` (decision log D-01..D-08, EC-R1-01..EC-R1-08, team_plan v1.1.0, budget & risiko per fase)
**Brief user:** "ternyata di workflow sekarang belum membuat release berdasarkan tag, coba ubah workflow yang ada hingga sampai release apk lengkap beserta isi keterangannya"
**Referensi bukti:** `.github/workflows/release.yml`, `.github/scripts/resolve_release.py`, `.github/release-versions.json`, `.github/workflows/build.yml`, `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md`, `docs/devops/RELEASE_AND_ROLLBACK.md`

---

## 1. Latar Belakang & Akar Masalah (terverifikasi dari repo)

`.github/workflows/release.yml` **sudah** ter-trigger oleh push tag `v[0-9]+.[0-9]+.[0-9]+` dan sudah membangun APK release signed + verifikasi metadata + memanggil `gh release create`. Namun alur *release berdasarkan tag* belum lengkap/praktis karena 5 celah nyata:

| # | Celah | Bukti di repo | Dampak |
|---|-------|---------------|--------|
| G-01 | Keterangan rilis hanya 1 baris inline: `--notes "Release ${TAG} (versionCode ..., SHA-256: ...)"` | `release.yml` L348–L349 | User tidak mendapat "isi keterangan" lengkap: tidak ada daftar aset, ukuran, changelog, langkah instalasi/verifikasi |
| G-02 | `resolve_release.py` **fail-closed** bila tag belum direservasi di `release-versions.json` | L81–L85 | Push tag baru (mis. `v1.0.1`) → job `contracts` FAIL → tidak ada release APK sama sekali |
| G-03 | Job `publish` **tidak melakukan checkout** (hanya download artifact) | `release.yml` L317–L322 | Tidak ada riwayat git → mustahil membangun changelog tag-sebelumnya..tag |
| G-04 | `gh release create` **tidak idempoten** | L345 | Re-run workflow setelah kegagalan parsial → error `release already exists` → release macet |
| G-05 | Tidak ada jalur retry manual | `on:` hanya `push.tags` (L3–L6) | Tidak bisa mem-publish ulang release suatu tag yang gagal tanpa membuat tag baru |

---

## 2. Tujuan & Non-Goals

### Tujuan
- **T-1:** Setiap push tag SemVer `vMAJOR.MINOR.PATCH` menghasilkan **GitHub Release** berisi **APK release signed**, checksum SHA-256, dan **release notes Markdown lengkap**.
- **T-2:** Release notes dibuat otomatis (tanpa dependensi eksternal, Python 3 stdlib) dan memuat: identitas versi (tag, versionName, versionCode, package, min/target SDK), tabel aset + SHA-256, changelog (Conventional Commits) antar-tag, langkah verifikasi & instalasi, catatan provenance build.
- **T-3:** Menghilangkan friksi "tag belum direservasi" lewat alokasi `versionCode` deterministik (opsional `--auto-allocate`), sambil mempertahankan aturan reservasi eksplisit sebagai jalur prioritas.
- **T-4:** Publish **idempoten** + dapat di-retry manual (`workflow_dispatch` dengan input `tag`).

### Non-Goals (eksplisit)
- Tidak mengubah kode aplikasi (`app/**`) maupun UI/UX.
- Tidak menambah upload ke Google Play / distribusi pihak ketiga.
- Tidak mempublikasikan R8 `mapping.txt` ke release (tetap internal per ADR-006 §5).
- Tidak mengubah `build.yml` (CI PR/main) selain bila contract test menuntut penyesuaian kecil.
- Tidak merotasi/mengganti signing key atau secrets.
- Tidak menambahkan dependensi Python pihak ketiga (wajib stdlib + fallback stdlib bila PyYAML tidak ada).

---

## 3. User Stories

- **US-01 (Release dari tag):** Sebagai maintainer, ketika saya push tag `v1.0.1`, workflow otomatis membangun APK release signed, memverifikasi metadata+signature, lalu menerbitkan GitHub Release untuk tag tersebut.
- **US-02 (Keterangan lengkap):** Sebagai pengguna, halaman GitHub Release menampilkan ringkasan versi, tabel aset + SHA-256, daftar perubahan sejak tag sebelumnya, serta langkah verifikasi & instalasi APK.
- **US-03 (Tag baru tanpa reservasi manual):** Sebagai maintainer, saya bisa push tag SemVer yang belum tercatat di `release-versions.json` dan tetap mendapat release, dengan `versionCode` yang deterministik, unik, dan monoton.
- **US-04 (Retry aman):** Sebagai maintainer, saya dapat menjalankan ulang workflow (`workflow_dispatch`, input `tag`) untuk tag yang sudah punya release tanpa error duplikat; aset di-upload ulang dan notes diperbarui.

---

## 4. Acceptance Criteria (terukur)

- **AC-01** `release.yml` ter-trigger oleh: (a) `push.tags: v[0-9]+.[0-9]+.[0-9]+`, (b) `workflow_dispatch.inputs.tag` (required, string). Tag efektif = `inputs.tag || github.ref_name`; pada jalur dispatch, checkout memakai `refs/tags/<tag>`.
- **AC-02** Job `contracts` menjalankan `resolve_release.py --tag "$TAG" --auto-allocate` dan menghasilkan output `tag`, `application_id`, `version_name`, `version_code`, **dan `version_code_source`** (`reserved` | `auto_allocated`).
- **AC-03** `resolve_release.py` menyediakan pure function `allocate_version_code(tag, manifest) -> (int, str)`:
  - tag ada di `releases` → nilai reserved dipakai, source=`reserved` (perilaku lama tidak berubah);
  - tag tidak ada dan `--auto-allocate` aktif → `major*1_000_000 + minor*1_000 + patch` (wajib `minor <= 999`, `patch <= 999`), divalidasi: `>= baselineVersionCode`, `> lastDistributedVersionCode`, `<= maxVersionCode`, dan **tidak berkolisi** dengan nilai reserved mana pun;
  - tag tidak ada dan `--auto-allocate` TIDAK aktif → tetap fail-closed dengan pesan lama (backward compatible).
- **AC-04** Script baru `.github/scripts/generate_release_notes.py` (stdlib only) dengan kontrak CLI:
  `--tag --version-name --version-code --apk-name --apk-sha256 --apk-size-bytes [--previous-tag] [--repo] [--run-url] [--changelog] --output`; pure function `render_release_notes(...) -> str` wajib ada untuk diuji JVM/CI-agnostik (unit test Python).
  Validasi fail-closed: `--apk-sha256` harus 64 hex lowercase; `--version-code` integer ≥ 1; `--tag` cocok regex SemVer `^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$`; pelanggaran → exit 1.
- **AC-05** Output release notes memuat **wajib** bagian: (1) judul `# AGY Remote <tag>`, (2) blok identitas versi `tag`, `versionName`, `versionCode`, `package`, `minSdk/API 21`, `targetSdk/API 35`, (3) tabel aset (`*.apk`, `*.apk.sha256`, `release-notes.md`) dengan SHA-256, (4) bagian `## Verifikasi` berisi perintah `sha256sum -c` dan `apksigner verify --print-certs`, (5) bagian `## Perubahan` (changelog terkelompok: feat/fix/perf/docs/refactor/test/chore/other, urutan deterministik), (6) bagian `## Instalasi`, (7) catatan provenance (`run-url`, catatan `mapping.txt` internal), (8) bila `version_code_source=auto_allocated`: baris peringatan "versionCode dialokasikan otomatis; tambahkan reservasi ke .github/release-versions.json".
- **AC-06** Job `publish` (`needs: [contracts, verify-metadata]`): (a) `actions/checkout@v7` dengan `fetch-depth: 0` dan `fetch-tags: true`; (b) mengunduh artifact `agy-remote-release-candidate`; (c) verifikasi paritas SHA (step lama dipertahankan); (d) menjalankan `generate_release_notes.py` → `release-notes.md`; (e) **idempoten**: bila `gh release view "$TAG"` sukses → `gh release upload "$TAG" <assets> --clobber` lalu `gh release edit "$TAG" --title ... --notes-file release-notes.md`; bila belum ada → `gh release create "$TAG" <assets> --title ... --notes-file release-notes.md --latest --verify-tag`; (f) aset yang dipublikasikan **tepat**: `agy-remote-v<VERSION_NAME>.apk`, `agy-remote-v<VERSION_NAME>.apk.sha256`, `release-notes.md`, dan **tidak** menyertakan `mapping.txt`; (g) DILARANG memakai `--notes` inline untuk teks panjang (wajib `--notes-file`).
- **AC-07** `permissions: contents: write` tetap **hanya** pada job `publish`; job lain `contents: read`. Tidak ada `continue-on-error: true` pada step mana pun. Job `unit` dan `lint` tetap menjadi prasyarat (`needs`) sehingga release tidak bisa terbit bila test/lint merah.
- **AC-08** Static contract test suite (`python3 -m unittest discover -s tests -v`) mencakup minimal: `tests/test_release_version_alloc_contract.py` (reserved/auto/kolisi/bounds), `tests/test_release_notes_contract.py` (semua bagian AC-05, rilis pertama tanpa previous tag, sha invalid → error, changelog grouping deterministik), `tests/test_release_tag_workflow_contract.py` (trigger, DAG, `--notes-file`, `fetch-depth: 0`, idempotensi, larangan mapping.txt di aset, `contents: write` hanya di publish). Semua parser YAML/DAG **wajib** memakai helper terstruktur (`tests/workflow_dag_utils.py`), DILARANG assertion substring pada `str(dict)`. Full-suite wajib exit 0 dilaporkan apa adanya.
- **AC-09** Dokumentasi diperbarui: `docs/devops/RELEASE_AND_ROLLBACK.md` memuat "Cara membuat release dari tag" (langkah: reservasi opsional → push tag → verifikasi release + aset), "Retry via workflow_dispatch", dan "Rollback release"; `docs/architecture/ADR-006-QUALITY-AND-RELEASE.md` mencatat addendum aturan alokasi `versionCode` (reserved prioritas + auto-allocate deterministik) dan kontrak release notes.

---

## 5. Edge Cases / Skenario Negatif (wajib diuji QA)

- **EC-01 — Tag tidak valid:** tag `1.0.0` (tanpa `v`), `v1.0`, `v1.0.0-rc1`, `v01.0.0` → tidak ter-trigger via push glob; bila dipaksa lewat `workflow_dispatch` → `resolve_release.py` exit 1 dengan pesan jelas, tidak ada release/aset. (Unit test `parse_release_tag` + assert workflow tidak menerima input tag invalid.)
- **EC-02 — Tag valid tapi belum direservasi:** `v1.2.3` tanpa entri di `release-versions.json` → `--auto-allocate` menghasilkan `1002003`, source=`auto_allocated`; notes memuat peringatan reservasi. Bila hasilnya **berkolisi** dengan nilai reserved (mis. reserved `1.0.0: 1002003`) → FAIL-CLOSED exit 1 dengan instruksi "reserve manually".
- **EC-03 — Metadata/signature mismatch:** `applicationId`/`versionName`/`versionCode` APK ≠ hasil resolusi, atau `apksigner` gagal / `vars.AGY_RELEASE_CERT_SHA256` tidak cocok → job `verify-metadata` FAIL → `publish` tidak berjalan (tidak ada GitHub Release).
- **EC-04 — Riwayat git tidak tersedia / tidak ada tag sebelumnya:** `--previous-tag` kosong atau `git log` gagal → script **tetap exit 0** dan notes memuat `## Perubahan` dengan teks fallback deterministik (mis. "Rilis pertama — tidak ada tag sebelumnya." / "Riwayat perubahan tidak tersedia di lingkungan build."); bagian lain tetap lengkap.
- **EC-05 — Re-run tag yang sudah punya release:** `gh release view` sukses → jalur `edit`/`upload --clobber`; tidak boleh muncul error `release already exists`; hasil akhir punya tepat 3 aset (APK, .sha256, release-notes.md) dengan SHA terbaru.
- **EC-06 — SHA mismatch sebelum publish:** checksum artifact ≠ `verify-metadata.outputs.apk_sha256` → step verifikasi hash exit 1, release tidak terbit/diperbarui.
- **EC-07 — Kredensial/izin tidak memadai (token tanpa `contents: write` atau environment `production-release` menolak):** publish gagal dengan pesan error jelas; artifact `agy-remote-release-candidate` tetap tersedia (retention 90 hari) untuk `workflow_dispatch` retry.
- **EC-08 — Status CI pasca-push tidak dapat diverifikasi di sandbox (`CI_CONFIRM_PENDING`):** pelaksana TIDAK boleh mengklaim run baru hijau. Wajib status `CI_CONFIRM_PENDING` + bukti log dari orkestrator (`check_ci_status`); bila tool tidak tersedia di sandbox role, tulis sumber bukti alternatif (log `python3 -m unittest discover -s tests -v` lokal exit 0 + validasi `yaml.safe_load`) dan tandai eksplisit sebagai belum terverifikasi di GitHub Actions.

---

## 6. Risiko & Mitigasi

| Risiko | Level | Mitigasi |
|--------|-------|----------|
| Sandbox tidak memiliki Android SDK/Gradle maupun akses eksekusi GitHub Actions live → validasi hanya statis | Tinggi | Semua logika diletakkan di pure function Python 3 stdlib (`resolve_release.py`, `generate_release_notes.py`) + static contract tests; verifikasi live ditandai `CI_CONFIRM_PENDING` menunggu orkestrator/human (EC-08) |
| Sub-agent tidak bisa `git push`/`gh` (diblokir sandbox) → perubahan hanya commit lokal | Tinggi | Orkestrator melakukan pre-push check + publish; catat `MANUAL_HANDOFF_REQUIRED` di summary & Deployment Log; jangan tahan approval karena push diblokir |
| Perubahan skema alokasi versionCode dapat bentrok dengan ADR-006 §4 (reservasi monoton) | Sedang | Reserved selalu prioritas; auto-allocate deterministik + cek kolisi + `version_code_source` diekspos di output; addendum ADR wajib (AC-09) |
| Dua tag baru berurutan dengan patch/minor berbeda bisa memetakan code berurutan tapi tidak sama dengan urutan `lastDistributedVersionCode` manual | Sedang | Validasi `> lastDistributedVersionCode` fail-closed; operator wajib memperbarui `lastDistributedVersionCode` setelah distribusi |
| Docker/test regresi akibat perubahan `release.yml` memutus contract test lama | Sedang | Wajib full-suite `python3 -m unittest discover -s tests -v` exit 0 dilaporkan mentah (tanpa klaim parsial), memakai `tests/workflow_dag_utils.py` |
| Notes berisi data sensitif (mapping/path lokal) | Rendah | `mapping.txt` tidak dipublikasikan; notes hanya memuat metadata publik + commit subject |
| Quota/provider Antigravity Claude rendah (5h=15%) | Rendah | Alokasi model digeser ke 9router untuk devops/qa dan Gemini-family untuk architect |

---

## 7. Team Plan (dinamis, right-sizing)

Scope murni CI/CD & scripting (tidak ada perubahan `app/**`) → role `mobile`, `frontend`, `backend`, `ui-ux`, `data-engineer`, `security-engineer` = **0**.

| Role | Count | Fokus | Provider | Model | Effort |
|------|-------|-------|----------|-------|--------|
| devops | 1 | Implementasi `.github/scripts/resolve_release.py` (auto-allocate), `.github/scripts/generate_release_notes.py`, perubahan `.github/workflows/release.yml` (dispatch, notes-file, idempotensi, fetch-depth 0), update docs | 9router | `ds/deepseek-v4.1-flash` | medium |
| architect | 1 | Review kontrak & addendum ADR-006: aturan alokasi versionCode, batas keamanan publish (permissions, fail-closed, tanpa mapping.txt), kesesuaian DAG | antigravity | `Gemini Neon (High)` | high |
| qa-tester | 1 | 3 file static contract tests (alloc, notes, workflow DAG) memakai `tests/workflow_dag_utils.py`, verifikasi EC-01..EC-08, traceability matrix | 9router | `openrouter/google/gemini-helium` | medium |

**Alasan alokasi:** devops = implementasi CI cepat & murah, model dengan skor ledger tertinggi (88.36) dan token efisien; architect = reasoning berat (hukum paritas ADR + keamanan publish) memakai kuota Antigravity Gemini yang masih 100% tersedia sambil mengeksplorasi `Gemini Neon (High)` yang belum pernah dicoba; qa-tester = penulisan test statis yang butuh ketelitian sedang, model low-cost deep-reasoning kandidat eksplorasi. Komposisi provider: antigravity 1/3 (33%), 9router 2/3 (67%) → tidak ada provider/model dominan >70%.

---

## 8. Rencana Task (DAG, tanpa dependensi sirkular)

- **T-01 (architect)** — Addendum ADR-006: aturan `allocate_version_code` (reserved prioritas + auto-allocate deterministik + kolisi fail-closed) & kontrak release notes. Prasyarat: PRD disetujui Gate #1.
- **T-02 (devops)** — `resolve_release.py`: `allocate_version_code`, flag `--auto-allocate`, output `version_code_source`, pesan error kolisi. Depends: T-01.
- **T-03 (devops)** — `generate_release_notes.py` (pure function + CLI + validasi fail-closed + fallback changelog). Depends: T-01.
- **T-04 (devops)** — `release.yml`: `workflow_dispatch`, TAG resolution, `--auto-allocate`, `publish` checkout `fetch-depth: 0`, `--notes-file`, idempotensi create/edit+upload, aset 3 file. Depends: T-02, T-03.
- **T-05 (devops)** — Update `docs/devops/RELEASE_AND_ROLLBACK.md` (cara release dari tag, retry, rollback) + `docs/devops/DEPLOYMENT_LOG_RELEASE_BY_TAG.md`. Depends: T-04.
- **T-06 (qa-tester)** — 3 file static contract tests + traceability matrix + laporan QA (EC-01..EC-08). Depends: T-02, T-03, T-04.
- **T-07 (architect)** — Code review final terhadap T-02..T-05 & validasi kepatuhan ADR (checklist code-review: scope, keamanan, kualitas, test). Depends: T-04, T-06.
- **T-08 (qa-tester)** — Verifikasi traceability & gate: full-suite `python3 -m unittest discover -s tests -v` exit 0 + status `CI_CONFIRM_PENDING`. Depends: T-07.

Tidak ada siklus: T-01 → {T-02, T-03} → T-04 → {T-05} & T-06 → T-07 → T-08.

---

## 9. Budget Token & Risiko per Fase

| Fase | Role | Estimasi Token | Risiko utama |
|------|------|----------------|--------------|
| Planning (PRD ini) | pm | ~40k | Ambiguitas briefing; dijawab dengan asumsi tertulis pada §1–§2 |
| Design/ADR addendum | architect | ~120k–200k | Drift aturan paritas dengan ADR-006 |
| Implementasi (2 script + workflow + docs) | devops | ~250k–400k | Script gagal validasi YAML / regresi contract test lama |
| QA static contracts & traceability | qa-tester | ~150k–250k | False-negative parser YAML (wajib pakai `workflow_dag_utils.py`) |
| Review + fix ronde 1 | architect + devops | ~100k–200k | Retry berulang (jika >1 retry, eskalasi ke self-improvement) |
| **Total estimasi** | — | **~660k–1.09M** | Release live tetap butuh verifikasi orkestrator (`CI_CONFIRM_PENDING`) |

---

## 10. Definition of Done & Gate

- Semua AC-01..AC-09 memiliki bukti uji objektif (file test + output exit code mentah).
- EC-01..EC-08 terdokumentasi hasilnya di `docs/qa/QA_REPORT_RELEASE_BY_TAG.md` (termasuk `CI_CONFIRM_PENDING` untuk verifikasi live).
- Tidak ada klaim "hijau" tanpa log; tidak ada task dengan dependensi sirkular.
- Risiko dari proyek sebelumnya (dual-mode YAML parser parity, tool CI tidak tersedia di sandbox, publish diblokir sandbox) sudah dicatat di §5–§6.
- Publish ke remote tetap tanggung jawab orkestrator/human; perubahan sub-agent berupa commit lokal dengan status `MANUAL_HANDOFF_REQUIRED` bila orkestrator belum mem-publish.
- **Human Approval Gate #1:** PRD ini menunggu persetujuan sebelum implementasi (khususnya keputusan addendum alokasi versionCode otomatis).
