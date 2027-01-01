# Review Findings — agy-remote

## Ronde: RELEASE_V1_0_0 R1 (proj-0c5e8d5b, architect)

SHA acuan: `a9e469683e43f394edc63558834e05ee320689bf` (origin/main)
SCOPE_VERDICT: **APPROVED** | PUBLISH_VERDICT: **MANUAL_HANDOFF_REQUIRED + CI_CONFIRM_PENDING**

| Severity | File | Finding | Recommendation | Status |
|---|---|---|---|---|
| Medium | (proses, bukan file) | Tag `v1.0.0` belum ada di remote (`git ls-remote --tags origin` kosong) dan belum ada run `release.yml`; release belum dapat diklaim terbit | Orkestrator: set vars/secrets signer, buat annotated tag `v1.0.0` @a9e4696, push tag, konfirmasi tuple (release.yml, push tag, run id, job verdict) + aset + APK SHA256 | OPEN — handoff |
| Low | .github/workflows/release.yml | Elevasi `permissions: contents: write` pada job publish tidak diverifikasi ulang pada ronde ini (slice terpotong); workflow-level `contents: read` (L14–L15) terverifikasi | Devops: konfirmasi job publish memiliki `contents: write` saat run pertama; bila tidak, `gh release create` akan 403 | OPEN — evidence gap |
| Info | .github/workflows/release.yml | Gate rilis patuh: 6x checkout `refs/tags/<tag>` (L39/77/119/158/289/+publish), `RELEASE_SHA` dari `TAG^{commit}` (L57) + cross-assert (L427), `git ls-remote --tags` guard (L442), `gh release create --verify-tag` (L492), cert gate fail-closed `-z`+`::error::`+`exit 1` (L183, L369) | Pertahankan; jangan longgarkan assertion/gate | VERIFIED |
| Info | docs/devops/*, docs/qa/* | Run #17 `53184497682` adalah `build.yml` (Android CI Build) push main — bukan bukti `release.yml` | Jangan gunakan sebagai bukti rilis (ep-1ab98464, SOP-C3) | NOTED |

### Temuan lama (tidak diulang tanpa bukti baru)
Temuan High pada ronde proj-cbcfddd5 (checkout tidak tag-bound, `--verify-tag` absen, fail-open cert gate, duplicate `outputs:`/`needs:`) **sudah tertutup** pada SHA ini — diverifikasi ulang lewat grep/read langsung, bukan diasumsikan. Tidak dibuka kembali.
