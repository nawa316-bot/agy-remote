# QA Report — Public Repository Visibility (`agy-remote`)

**Role:** qa-tester  
**State:** QA_VERIFICATION  
**Referensi:** `PRD_PUBLIC_REPO_PUBLISH.md`, `PRD_CI_PUBLISH_PUBLIC_ADDENDUM.md`, `docs/review/ARCHITECT_REVIEW_PUBLIC_PUBLISH.md`, `docs/security/SECURITY_AUDIT_PREPUBLIC_FINAL.md`

---

## 1. Hasil Eksekusi Static Contract Suite (aktual, sandbox tanpa Android SDK/Gradle)

| Perintah | Hasil |
|---|---|
| `python3 -m unittest discover -s tests -v` | **exit=0 (full suite, 0 failure/error)** |
| `python3 -m unittest discover -s tests -p test_devops_contracts.py` | **17/17 PASS** (0.066s) |
| `python3 -m unittest discover -s tests -p test_public_visibility_contracts.py` | **14/14 PASS** (0.011s) |
| `python3 -m unittest discover -s tests -p test_security_contracts.py` | **49/49 PASS** (0.120s) |
| `python3 -m unittest discover -s tests -p test_security_publish_hygiene.py` | **5/5 PASS** (1.203s) |
| `python3 -m unittest discover -s tests -p test_qa_contracts.py` | dijalankan ulang untuk sinkronisasi angka (lihat `commands`) |

---

## 2. Tinjauan Assertion Terkait Visibility

Seluruh kontrak visibility terkonsentrasi di `tests/test_public_visibility_contracts.py` (validator murni `visibility_violations()` + test kontrak dokumen):

| Test | Kontrak yang dikunci |
|---|---|
| `test_docs_present` | Dokumen publish (handoff/deployment log) tersedia |
| `test_zero_visibility_violations` | 0 pelanggaran visibility pada seluruh dokumen publish |
| `test_every_create_command_is_public_for_agy_remote` | Setiap `gh repo create` wajib `--public` dan nama repo tepat `agy-remote` |
| `test_edit_command_offers_public_visibility_and_consequences_flag` | Perubahan visibility wajib `--visibility public` + `--accept-visibility-change-consequences` |
| `test_proof_command_uses_gh_repo_view_json_visibility` | Bukti visibility diambil dari `gh repo view --json name,visibility,url` (bukan klaim naratif) |
| `test_no_private_*` | Tidak ada instruksi/perintah yang mengarahkan repo kembali ke private |
| **Negative tests** (L120-131) | `visibility_violations()` menolak: repo name selain `agy-remote`, `git push --force`, dan `gh repo edit ... --visibility private` |
| **Positive test** (L132-142) | Sample kepatuhan penuh (`gh repo view` fallback `gh repo create --public`, `gh repo edit --visibility public --accept-visibility-change-consequences`, tanpa `--force`) menghasilkan `visibility_violations() == []` |

**Observasi lintas-suite:** `grep_search` untuk `public` dan `visibility` pada `tests/test_qa_contracts.py` dan `tests/test_devops_contracts.py` → **NO_MATCHES**. Artinya tidak ada duplikasi aturan visibility yang berisiko drift; satu sumber kebenaran = suite visibility.

---

## 3. Regresi & Exploratory (Negative Path)

1. **Regresi lintas kontrak:** full suite exit=0 → kontrak DAG `needs`, permissions least-privilege, trigger main-only, dan security publish hygiene tetap utuh setelah penambahan kontrak visibility.
2. **Negatif input tidak valid:** reproduksi manual lewat unit test validator (repo name salah, `--force`, `--visibility private`) seluruhnya **tertangkap** (true positive, bukan false pass).
3. **False-positive guard:** sample kepatuhan dipastikan tetap lolos validator (no false negative).
4. **Empty/absent state:** `test_docs_present` mencegah klaim publish tanpa dokumen pendukung.
5. **Batas sandbox:** pengujian live GitHub API/perilaku `gh repo edit` di luar jangkauan sandbox → tercatat sebagai handoff verifikasi manual (Gate #2) di `docs/devops/PUBLISH_HANDOFF.md`; tidak menghalangi sign-off kontrak statis.

---

## 4. Daftar Bug

| ID | Severity | Deskripsi | Status |
|---|---|---|---|
| — | — | Tidak ditemukan bug Critical/Major pada cakupan visibility & static contracts | — |

---

## 5. Release Sign-off

**PASS — QA SIGN-OFF diberikan.** Seluruh Acceptance Criteria terkait publikasi repo `agy-remote` bertipe **public** tercakup oleh automated static contract tests (positif + negatif), full suite exit=0, **0 bug Critical/Major** tersisa. Catatan pemeliharaan: jalankan `unittest discover -s tests` sebagai step pertama CI agar suite visibility tidak pernah terlewat.
