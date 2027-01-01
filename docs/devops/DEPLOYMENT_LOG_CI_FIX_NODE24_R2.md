## CI Fix Node 24 — Re-verification Round 2 (devops)

- Branch: `feat/agy-remote-1add1ead` (PR #1)
- Scope: bump action major versions ke Node 24-compatible; tidak ada perubahan logika release/signing, DAG, permissions, trigger, concurrency, sdkmanager.

### 1. Perubahan action

| Action | Sebelum | Sesudah |
|---|---|---|
| actions/checkout | v4 | v7 |
| actions/setup-java | v4 | v6 (distribution: temurin, java-version: "17") |
| android-actions/setup-android | v3 | v4 |
| gradle/actions/setup-gradle | v4 | v6 |
| gradle/actions/wrapper-validation | v3 | v6 |

### 2. Static contract test

`tests/test_devops_contracts.py :: Node24ActionContractTest` mengunci:
- build.yml counts: checkout@v7 x4, setup-java@v6 x3, setup-android@v4 x3, wrapper-validation@v6 x1, setup-gradle@v6 x3
- release.yml counts: checkout@v7 x5, setup-java@v6 x4, setup-android@v4 x4, wrapper-validation@v6 x1, setup-gradle@v6 x3
- negative test fail-closed untuk action legacy (mis. `actions/checkout@v4`)
- anti-duplikasi step per job tetap dipertahankan

### 3. Verifikasi lokal (perintah terpisah, tanpa operator shell)

1. `python3 -m unittest discover -s tests -v`
2. `python3 -c "import yaml;print('YAML_SYNTAX_OK' if all(yaml.safe_load(open(f,encoding='utf-8')) for f in ['.github/workflows/build.yml','.github/workflows/release.yml']) else 'YAML_SYNTAX_FAIL')"`

Catatan: percobaan sebelumnya menggabungkan dua verifikasi dengan operator `;` dan ditolak sandbox (exit 126, `SANDBOX_DENIED: Blocked shell operator ';'`). Perintah kemudian dipecah menjadi dua eksekusi terpisah.

### 4. Status publish

- Commit lokal: dibuat di `feat/agy-remote-1add1ead` (lihat hash di komentar commit `ci(workflows): bump actions to Node 24 compatible majors`).
- Push / PR update: **MANUAL_HANDOFF_REQUIRED** — sub-agent tidak menjalankan `git push`/force; orkestrator menangani push + update PR #1 setelah konfirmasi human.
- Gate #2 artifacts tersedia: `docs/devops/ROLLBACK_PLAN.md`, `docs/devops/RELEASE_AND_ROLLBACK.md`.
