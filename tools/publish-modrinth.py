"""Manual ClubClient release sync. Uses the public GitHub release and its manifest."""
import hashlib
import io
import json
import os
from pathlib import Path
import re
import sys
import time
from urllib.error import HTTPError
from urllib.parse import quote, urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener, urlopen
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PROJECT = 'MqdRRPHj'
API = 'https://api.modrinth.com/v2'
PATH = '/project/' + PROJECT
REPO = 'ClubClient/clubclient'
GH = 'https://github.com/' + REPO
UA = {'User-Agent': 'ClubClient/clubclient/0.1.8 (' + GH + ')'}
TOKEN = os.environ.get('MODRINTH_TOKEN', '').strip()


def require(condition, message):
    if not condition:
        raise SystemExit(message)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def mr(route, method='GET', data=None, mime='application/json', **query):
    # A cached pre-upload gallery can hide completed writes for several minutes.
    if method == 'GET':
        query['release_check'] = time.time_ns()
    url = API + route + ('?' + urlencode(query) if query else '')
    headers = dict(UA)
    if method != 'GET':
        require(TOKEN, 'Missing MODRINTH_TOKEN')
        headers.update({'Authorization': TOKEN, 'Content-Type': mime})
    if isinstance(data, dict):
        data = json.dumps(data).encode()
    try:
        req = Request(url, data=data, method=method, headers=headers)
        with build_opener(NoRedirect()).open(req, timeout=90) as response:
            payload = response.read()
            return json.loads(payload) if payload else None
    except HTTPError as err:
        message = err.read().decode('utf-8', 'replace')[:380]
        if TOKEN:
            message = message.replace(TOKEN, '[redacted]')
        raise SystemExit(f'Modrinth {method} {route}: {err.code} {message}') from None


def fetch(url):
    with urlopen(Request(url, headers=UA), timeout=90) as response:
        return response.read()


def payload(meta, filename, content):
    boundary = uuid.uuid4().hex
    start = ('--' + boundary + '\r\n').encode()
    body = (start + b'Content-Disposition: form-data; name="data"\r\n'
            b'Content-Type: application/json\r\n\r\n' + json.dumps(meta).encode() + b'\r\n'
            + start + f'Content-Disposition: form-data; name="jar"; filename="{filename}"\r\n'.encode()
            + b'Content-Type: application/java-archive\r\n\r\n' + content
            + b'\r\n--' + boundary.encode() + b'--\r\n')
    return body, 'multipart/form-data; boundary=' + boundary


def check_version(item, game, filename, jar):
    require(item['project_id'] == PROJECT and item['version_type'] == 'release'
            and item['game_versions'] == [game] and item['loaders'] == ['fabric'],
            'Unexpected metadata for ' + filename)
    require(any(d.get('project_id') == 'P7dR8mSH' and d['dependency_type'] == 'required'
                for d in item['dependencies']), 'Fabric API dependency missing')
    require(any(f['filename'] == filename and f['primary']
                and f['hashes']['sha512'] == hashlib.sha512(jar).hexdigest()
                for f in item['files']), 'Different primary file: ' + filename)


def publish_version(game, filename, jar, notes, published):
    number = filename.removeprefix('club-').removesuffix('.jar')
    meta = dict(name='ClubClient ' + number, version_number=number, project_id=PROJECT,
                version_type='release', game_versions=[game], loaders=['fabric'],
                featured=False, changelog=notes, primary_file='jar', file_parts=['jar'],
                dependencies=[dict(project_id='P7dR8mSH', dependency_type='required')])
    matches = [v for v in published if v['version_number'] == number]
    require(len(matches) <= 1, 'Multiple versions with the same number')
    if matches:
        item = matches[0]
    else:
        body, mime = payload(meta, filename, jar)
        item = mr('/version', 'POST', body, mime)
    check_version(item, game, filename, jar)
    print(f"Verified {number} https://modrinth.com/mod/clubclient/version/{item['id']}", flush=True)


def image_key(image):
    return Path(image.get('raw_url') or image['url']).stem.split('_')[0]


def sync_gallery(config):
    existing = {image_key(i): i for i in mr(PATH)['gallery']}
    wanted = {}
    for index, (filename, title, caption) in enumerate(config['gallery']):
        blob = (ROOT / 'docs/gallery' / filename).read_bytes()
        key = hashlib.sha1(blob).hexdigest()
        options = dict(title=title, description=caption, featured=str(index == 0).lower(), ordering=index)
        wanted[key] = (blob, options)
    require(len(wanted) == 6, 'Expected six distinct images')
    path = PATH + '/gallery'
    for key, (blob, opts) in wanted.items():
        if key not in existing:
            mr(path, 'POST', blob, 'image/jpeg', ext='jpg', **opts)
        elif any(str(existing[key].get(k)).lower() != str(v).lower() for k, v in opts.items()):
            mr(path, 'PATCH', url=existing[key]['url'], **opts)
        print('Gallery:', opts['title'], flush=True)
    for _ in range(6):
        current = {image_key(i): i for i in mr(PATH)['gallery']}
        if all(key in current and current[key]['title'] == opts['title']
               and current[key]['ordering'] == opts['ordering']
               and current[key]['featured'] == (opts['featured'] == 'true')
               for key, (_, opts) in wanted.items()):
            break
        time.sleep(3)
    else:
        raise SystemExit('Gallery verification pending. Previous gallery preserved.')
    # Only replace the previous images archived with the release sources. Keep unrelated additions.
    for key in config['previous_gallery']:
        if key in current and key not in wanted:
            mr(path, 'DELETE', url=current[key]['url'])
    updated = {image_key(i): i for i in mr(PATH)['gallery']}
    require(wanted.keys() <= updated.keys(), 'New gallery incomplete')
    require(not (set(config['previous_gallery']) - wanted.keys()) & updated.keys(),
            'Some previous covers are still visible')
    print('Gallery updated')


def main():
    conf = json.loads((ROOT / 'docs/modrinth-release.json').read_text('utf-8'))
    tag = conf['tag']
    require(re.fullmatch(r'v\d+\.\d+\.\d+', tag) and sys.argv[1:] == [tag], 'Unexpected release tag')
    require('mod_version=' + tag[1:] in (ROOT / 'gradle.properties').read_text('utf-8').splitlines(),
            'Wrong source version')
    project = mr(PATH)
    require(project['id'] == PROJECT and project['slug'] == 'clubclient'
            and project['source_url'].rstrip('/').lower() == GH.lower(), 'Wrong project')
    body = (ROOT / 'docs/MODRINTH.md').read_text('utf-8').strip()
    log = (ROOT / 'docs/CHANGELOG.md').read_text('utf-8').split('## ' + tag + '\n', 1)[1]
    notes = log.split('\n## ', 1)[0].strip()
    base = GH + '/releases/download/' + tag + '/'
    manifest = fetch(base + 'club-SHA256SUMS.txt').decode('utf-8-sig')
    entries = {s.split()[1]: s.split()[0] for s in manifest.splitlines() if s.strip()}
    require(len(entries) == len(conf['games']), 'Wrong number of release files')
    files = []
    for version in conf['games']:
        filename = 'club-' + tag[1:] + '+mc' + version + '.jar'
        jar = fetch(base + quote(filename))
        require(hashlib.sha256(jar).hexdigest() == entries[filename], 'SHA-256 mismatch ' + filename)
        with zipfile.ZipFile(io.BytesIO(jar)) as z:
            mod = json.loads(z.read('fabric.mod.json'))
            require(mod['id'] == 'club' and mod['version'] == tag[1:] + '+mc' + version,
                    'Wrong mod metadata')
        files.append((version, filename, jar))
    current = mr(PATH + '/version')
    for game, filename, jar in files:
        publish_version(game, filename, jar, notes, current)
    if project['description'] != conf['summary'] or project['body'].strip() != body:
        mr(PATH, 'PATCH', dict(description=conf['summary'], body=body))
    sync_gallery(conf)
    print('Published', tag)


if __name__ == '__main__':
    main()
