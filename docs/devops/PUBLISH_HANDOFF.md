# Remote / Publish Handoff — agy-remote (proj-80a20403)

**Status:** MANUAL_HANDOFF_REQUIRED  
**Ruang lingkup:** publikasi repo + aktivasi CI `Android CI Build`  
**Referensi:** PRD_CI_PUBLISH.md, docs/devops/DEPLOYMENT_LOG.md, docs/review/ARCHITECT_REVIEW_CI_TRIGGER_R5_FINAL.md

---

## 0. Ringkasan Status (tidak boleh dicampur)

| Kategori | Isi |
|---|---|
| **EXECUTED (di repo)** | `.github/workflows/build.yml` final (D-CI-01: `push[main]` + `pull_request[main, types=opened/synchronize/reopened]`, 4-job DAG `contracts -> unit -> lint -> assemble-debug`), `tests/test_devops_contracts.py`, dokumen ini, seksi handoff di `DEPLOYMENT_LOG.md`. |
| **AUTOMATED_BY_GITFLOW** | Commit & Pull Request ditangani `orchestrator/gitflow.py` setelah Final PM Sign-off; **bukan** oleh DevOps di sandbox. |
| **MANUAL_HANDOFF_REQUIRED** | `gh auth`, `gh repo create` / `git remote add`, `git push main`, aktivasi branch protection, dan `gradle wrapper --gradle-version 8.9`. Semua perintah ini diblokir di sandbox (SANDBOX_DENIED exit 126). |

---

## 1. Perintah Siap-Salin (Operator / User)

### 1.1 Autentikasi GitHub CLI
```bash
gh auth login
gh auth status
```

### 1.2 Buat repo & pasang remote (pilih salah satu)
```bash
# Opsi A — buat repo sekaligus set remote origin
gh repo create <owner>/agy-remote --public --source=. --remote=origin --description "AGY Remote — Android WebView client"

# WAJIB sebelum push ke repo PUBLIC (SEC-PUB-01 — history hygiene):
# 1) Tulis-ulang riwayat menjadi 1 commit bersih (orphan) tanpa `.sandbox-logs/`:
git checkout --orphan clean-main
git add -A
git -c user.name="nawa316-bot" -c user.email="nawa316-bot@users.noreply.github.com" commit -m "chore: publish agy-remote public baseline"
git branch -M clean-main main
# 2) Aktifkan secret scanning + push protection (WAJIB untuk repo public):
gh api --method PATCH repos/<owner>/agy-remote -f 'security_and_analysis[secret_scanning][status]=enabled' -f 'security_and_analysis[secret_scanning_push_protection][status]=enabled'
# 3) Gate sebelum push (keduanya harus bersih):
git log --all --name-only --pretty=format: -- .sandbox-logs
python3 security/prepublish_scan.py
# Catatan workflow: hanya boleh memakai ${{ secrets.* }} (tanpa literal) dan permissions least-privilege (top-level contents: read, eskalasi contents: write hanya pada job release).

# Opsi B — repo sudah ada, set remote manual (idempoten, EC-PUB-01/EC-PUB-02)
git remote -v                                                 # cek origin yang ada lebih dulu
git remote add origin git@github.com:<owner>/agy-remote.git   # bila origin sudah ada: git remote set-url origin <url>
git remote -v

# Opsi C — repo sudah ada tetapi belum public: ubah visibility menjadi PUBLIC
gh repo edit <owner>/agy-remote --visibility public --accept-visibility-change-consequences

# Verifikasi visibility (AC-PUB-02)
gh repo view <owner>/agy-remote --json name,visibility,url
# ekspektasi: {"name":"agy-remote","visibility":"PUBLIC","url":"https://github.com/<owner>/agy-remote"}
```

### 1.3 Push branch `main`
```bash
git branch -M main
git push -u origin main
```

### 1.4 Aktivasi branch protection (setelah run pertama terdaftar)
```bash
# Tunggu run pertama workflow 'Android CI Build' muncul di tab Actions, lalu:
gh api -X PUT repos/<owner>/agy-remote/branches/main/protection \
  -H "Accept: application/vnd.github+json" \
  -f 'required_status_checks[strict]=true' \
  -f 'required_status_checks[contexts][]=Android CI Build' \
  -F 'enforce_admins=true' \
  -F 'required_pull_request_reviews[required_approving_review_count]=0' \
  -F 'restrictions=' 

# Verifikasi
gh api repos/<owner>/agy-remote/branches/main/protection --jq '.required_status_checks.contexts'
```
> Nama status check harus persis `Android CI Build` (nama workflow di `.github/workflows/build.yml`).

---

## 2. Verifikasi Pasca-Push (urutan wajib)

0. **Verifikasi nama & visibility repo (`proj-1add1ead`, AC-PUB-02):**
   ```bash
   gh repo view <owner>/agy-remote --json name,visibility,url
   # ekspektasi: name=agy-remote, visibility=PUBLIC
   ```
   Sebelum publish: jalankan `python3 -m unittest discover -s tests -v` (termasuk `tests/test_security_contracts.py`) dan pastikan tidak ada `.jks`/`.keystore`/`.env`/token ter-track (EC-PUB-04).

1. **Actions -> `Android CI Build`** trigger `push` ke `main` (dan `pull_request` ke `main` untuk types `opened`, `synchronize`, `reopened`).
2. Pastikan 4 job berjalan berurutan sesuai DAG: `contracts` -> `unit` -> `lint` -> `assemble-debug`.
3. Konfirmasi `contracts` menjalankan `python3 -m unittest discover -s tests -v` dan hijau sebelum job JVM.
4. Unduh artifact APK debug dari job `assemble-debug` sebagai bukti build reproducible.
5. `pull_request.closed` **tidak** dipakai: merge ke `main` tercakup oleh `push[main]` (keputusan final D-CI-01).

---

## 3. Item Maintanabilitas (next commit)

Fallback `gradle/actions/setup-gradle@v4` di `build.yml` masih diperlukan selama wrapper binary belum ada di repo. Di mesin dengan JDK 17 + internet, jalankan:

```bash
gradle wrapper --gradle-version 8.9
# lalu commit gradlew, gradlew.bat, gradle/wrapper/gradle-wrapper.jar
git add gradlew gradlew.bat gradle/wrapper/gradle-wrapper.jar
git commit -m "chore(ci): add gradle wrapper 8.9"
```

Setelah wrapper ter-commit, job `unit`/`lint`/`assemble-debug` dapat memakai `./gradlew` dan fallback binary bisa dipertahankan sebagai jaring pengaman.

---

## 4. Rollback

- **CI salah trigger / pipeline merah massal:** `gh workflow disable "Android CI Build"` (atau revert commit workflow via PR) lalu `gh workflow enable "Android CI Build"` setelah perbaikan.
- **Branch protection memblokir hotfix:** `gh api -X DELETE repos/<owner>/agy-remote/branches/main/protection` (sementara, catat di DEPLOYMENT_LOG) lalu aktifkan kembali.
- **Rilis APK bermasalah:** lihat `docs/devops/RELEASE_AND_ROLLBACK.md` (tag/release workflow terpisah dari `build.yml`).

---

## 5. Guardrail

- DevOps **tidak** menjalankan `git push`, `gh pr create`, atau `gh repo create` di sandbox (diblokir role policy + exit 126).
- Tidak ada secret/token yang ditulis ke repo, log, atau dokumen ini.
- Deploy produksi tetap memerlukan **Human Approval Gate #2**.
