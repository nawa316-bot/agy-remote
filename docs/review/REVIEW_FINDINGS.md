# REVIEW FINDINGS — Publish Release v1.0.0 (proj-0c5e8d5b)

| Severity | File | Finding | Recommendation | Status |
|---|---|---|---|---|
| Info | .github/workflows/release.yml | Semua checkpoint memakai `refs/tags/${{ ... }}`; gate cert SHA256 fail-closed (`-z` + `::error::` + `exit 1`); `git ls-remote --tags` guard; `gh release create --verify-tag`; `RELEASE_SHA` dari `git rev-parse TAG^{commit}`. | Tidak ada perubahan kode yang diperlukan; release gate statis siap. | VERIFIED |
| Info | .github/release-versions.json | v1.0.0 -> applicationId `com.agy.remote`, baselineVersionCode 1. | Pastikan tag v1.0.0 dibuat dari main `a9e469683e43f394edc63558834e05ee320689bf`. | VERIFIED |
| High | release execution | `git ls-remote --tags origin` kosong: tag v1.0.0 belum ada; run #17 `53184497682` adalah `Android CI Build` (build.yml), bukan release.yml. Sandbox architect tidak dapat melakukan git push. | Orkestrator/devops: `git tag -a v1.0.0 -m "Release v1.0.0" a9e469683e43f394edc63558834e05ee320689bf` lalu push tag; atau trigger `workflow_dispatch` input tag=v1.0.0. Jangan klaim release sebelum run release.yml sukses dan aset ada. | MANUAL_HANDOFF_REQUIRED |
