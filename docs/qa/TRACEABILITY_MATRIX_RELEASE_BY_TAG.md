# Traceability Matrix — Release By Tag (proj-cbcfddd5, efektif PRD v1.2.0 / R2)

Matriks utama dan bukti perintah lengkap: **`docs/qa/TRACEABILITY_MATRIX.md`** (bagian 1–2) dan **`docs/qa/QA_REPORT_RELEASE_BY_TAG_R2.md`**.

| ID | Fokus | Bukti Test / Artefak | Status |
|---|---|---|---|
| T-R2-05 | Guard duplicate YAML key, duplicate needs, run-step env parity, flag parity R-A6 — dual-mode + full-suite exit=0 | `tests/workflow_dag_utils.py` (helper stdlib), `tests/test_release_r2_static_guards.py` (19 test, positif + negatif fail-closed); PyYAML 6.0.3: 180/180 PASS exit=0; stdlib fallback (`yaml` diblokir): 180/180 PASS exit=0; `unittest discover -s tests -v` exit=0 | PASS |
| V-01 / G-01 | Duplicate `outputs:` / YAML key ganda ditolak | `tests/test_workflow_static_guards.py` (G-01) + `tests/test_release_r2_static_guards.py` | PASS |
| V-02 | Duplicate item pada `needs:` ditolak | `tests/test_release_r2_static_guards.py` + `validate_needs_dag` | PASS |
| V-03 / G-03 | Variabel `run:` tanpa `env:` (hanya di step lain) ditolak | `tests/test_workflow_static_guards.py` (G-03) + `tests/test_release_r2_static_guards.py` | PASS |
| V-04 / G-02 | `steps.<id>.outputs.*` tanpa step id / output hantu ditolak | `tests/test_workflow_static_guards.py` (G-02) | PASS |
| D-08 / R-A6 | Semua invocasi `resolve_release.py` memakai `--auto-allocate` | `tests/test_release_by_tag_contract.py` (L126–128) + `tests/test_release_r2_static_guards.py` | PASS |
| D-07 | Warning auto-allocated versionCode di notes | `tests/test_release_by_tag_contract.py` (L115–117) | PASS |
| D-01..D-06 | Checkout tag, RELEASE_SHA tag, `--verify-tag`, notes lengkap, publish idempoten | `tests/test_release_by_tag_contract.py`, `tests/test_devops_contracts.py` | PASS lokal |
| EC-R1-01..EC-R1-08 | Named EC Addendum R1 (terdefinisi di PRD R1) | Tercakup dalam suite release-by-tag & static guards (180/180 PASS dual-mode); judul normatif mengacu `docs/PRD_RELEASE_BY_TAG_REPLAN_R1.md` (tidak diarang ulang) | Tercakup (PASS lokal) |
| EC-R2-* | Named EC khusus R2 | **Tidak didefinisikan** di Addendum R2 (R2 memakai V-01..V-04 & T-R2-05) | N/A eksplisit |
| CI build branch | Run #14 `53159915088` @ `3629325b8104` (`Android CI Build`) | `check_ci_status`: 4/4 job success (Static Contract Suite, JVM Unit Tests, Android Lint, Assemble Debug APK) | PASS |
| CI release tag | Run `release.yml` dari push tag `v*` baru | Belum ada run pasca-push tag; push dilakukan orkestrator/human | `CI_CONFIRM_PENDING` / `MANUAL_HANDOFF_REQUIRED` |
