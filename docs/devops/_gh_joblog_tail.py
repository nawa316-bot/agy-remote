#!/usr/bin/env python3
"""Ambil log satu job GitHub Actions lalu cetak HANYA baris penanda kegagalan.
Token dibaca dari .env dan TIDAK pernah dicetak."""
import json, os, re, sys, urllib.request

TOKEN = None
for line in open('/home/nawa316/ai-dev-team/.env', encoding='utf-8', errors='ignore'):
    line = line.strip()
    if line.startswith('GITHUB_TOKEN='):
        TOKEN = line.split('=', 1)[1].strip().strip('"').strip("'")
if not TOKEN:
    print('NO_TOKEN')
    sys.exit(1)

REPO = 'nawa316-bot/agy-remote'
job_id = sys.argv[1]


def get(url, accept='application/vnd.github+json'):
    req = urllib.request.Request(url, headers={
        'Authorization': 'Bearer ' + TOKEN,
        'Accept': accept,
        'X-GitHub-Api-Version': '2022-11-28',
        'User-Agent': 'devops-probe',
    })
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()

# metadata step gagal
base = f'https://api.github.com/repos/{REPO}/actions/jobs/{job_id}'
meta = json.loads(get(base))
print('JOB', meta.get('name'), meta.get('conclusion'))
for s in meta.get('steps', []):
    print(' STEP', s.get('number'), s.get('conclusion'), s.get('name'))

try:
    raw = get(base + '/logs').decode('utf-8', 'replace')
except Exception as e:
    print('LOG_FETCH_ERROR', type(e).__name__)
    sys.exit(2)

lines = raw.splitlines()
markers = re.compile(r'(::error|FAIL|Error:|error:|\u274c|\u2717|not found|No such file|unexpected|mismatch|Signature|apksigner|apkanalyzer|sha256|checksum)', re.I)
hits = [i for i, l in enumerate(lines) if markers.search(l)]
if not hits:
    print('NO_MARKER_LINES; total', len(lines))
    for l in lines[-40:]:
        print(l[:220])
else:
    lo = max(0, min(hits) - 4)
    hi = min(len(lines), max(hits) + 6)
    if hi - lo > 160:
        lo = max(0, max(hits) - 100)
        hi = min(len(lines), max(hits) + 40)
    print('LOG_EXCERPT', lo, hi, 'of', len(lines))
    for l in lines[lo:hi]:
        print(l[:220])
