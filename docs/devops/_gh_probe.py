import json, os, shutil, urllib.request, urllib.error

VARS_NEEDED = ['AGY_RELEASE_CERT_SHA256']
SECRETS_NEEDED = ['AGY_KEYSTORE_BASE64', 'AGY_KEYSTORE_PASSWORD', 'AGY_KEY_ALIAS', 'AGY_KEY_PASSWORD']

env = {}
p = '/home/nawa316/ai-dev-team/.env'
try:
    with open(p) as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith('#') and '=' in line:
                k, v = line.split('=', 1)
                env[k.strip()] = v.strip().strip('"').strip("'")
except Exception as e:
    print('ENV_READ_ERROR', type(e).__name__, str(e)[:200])

tok = env.get('GITHUB_TOKEN') or os.environ.get('GITHUB_TOKEN', '')
print('TOKEN_PRESENT', bool(tok))
print('BIN_GH', bool(shutil.which('gh')), 'BIN_KEYTOOL', bool(shutil.which('keytool')), 'BIN_JAVA', bool(shutil.which('java')))
print('BIN_OPENSSL', bool(shutil.which('openssl')))
if not tok:
    raise SystemExit(2)

def get(path):
    req = urllib.request.Request('https://api.github.com' + path, headers={
        'Authorization': 'Bearer ' + tok,
        'Accept': 'application/vnd.github+json',
        'X-GitHub-Api-Version': '2022-11-28',
    })
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()[:200]
    except Exception as e:
        return -1, type(e).__name__ + ':' + str(e)[:200]

repo = '/repos/nawa316-bot/agy-remote'

s, d = get(repo)
print('REPO', s, (d.get('full_name'), d.get('default_branch'), d.get('private')) if isinstance(d, dict) else d)

s, d = get(repo + '/actions/variables')
names = [v.get('name') for v in d.get('variables', [])] if isinstance(d, dict) else []
print('VARS', s, names, 'MISSING', [n for n in VARS_NEEDED if n not in names])

s, d = get(repo + '/actions/secrets')
snames = [v.get('name') for v in d.get('secrets', [])] if isinstance(d, dict) else []
print('SECRETS', s, snames, 'MISSING', [n for n in SECRETS_NEEDED if n not in snames])

s, d = get(repo + '/tags')
print('TAGS', s, [t.get('name') for t in d] if isinstance(d, list) else d)

s, d = get(repo + '/releases')
print('RELEASES', s, [(r.get('tag_name'), r.get('draft')) for r in d] if isinstance(d, list) else d)

s, d = get(repo + '/actions/workflows')
print('WORKFLOWS', s, [(w.get('id'), w.get('name'), w.get('path')) for w in d.get('workflows', [])] if isinstance(d, dict) else d)

s, d = get(repo + '/git/ref/tags/v1.0.0')
print('TAG_REF_V100', s, d if s != 200 else d.get('object', {}).get('sha'))
