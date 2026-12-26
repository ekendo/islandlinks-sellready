"""Offline analysis of cached Maven evidence. --fetch fills the evidence cache."""
import csv, hashlib, io, re, sys, zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.request import urlopen
from xml.etree import ElementTree as ET

cache = Path(sys.argv[1])
cache.mkdir(exist_ok=True, parents=True)
locks = {}
for lock in Path('.').glob('*/gradle.lockfile'):
    for line in lock.read_text().splitlines():
        if line.count(':') == 2 and '=' in line:
            gav, configs = line.split('=')
            locks.setdefault(gav, set()).update(configs.split(','))
app = Path('app/gradle.lockfile').read_text().splitlines()
release = {x.split('=')[0] for x in app if 'releaseRuntimeClasspath' in x and ':' in x}
runtime = release | {x.split('=')[0] for x in app if 'debugRuntimeClasspath' in x and ':' in x}
verified = {}
for node in ET.parse('gradle/verification-metadata.xml').findall('.//{*}component'):
    key = ':'.join(node.get(k) for k in ('group','name','version'))
    verified[key] = {artifact.get('name'): artifact.find('{*}sha256').get('value') for artifact in node}
coords = sorted(locks.keys() | verified.keys())


def files(gav):
    group, name, version = gav.split(':')
    yield f'{name}-{version}.pom'
    if gav in runtime:
        for filename in verified.get(gav, {}):
            if filename.endswith(('.aar', '.jar')) and not filename.endswith(('-sources.jar','-javadoc.jar')):
                yield filename


def get(gav):
    group, name, version = gav.split(':')
    base = 'https://dl.google.com/dl/android/maven2' if group.startswith(('com.android', 'androidx.', 'com.google.testing.', 'com.google.android.')) else 'https://repo.maven.apache.org/maven2'
    for filename in files(gav):
        path = cache / (group + '.' + filename)
        if path.exists():
            continue
        try:
            remote = f'{name}-{version}.' + filename.split('.')[-1] if '-metadata-' in filename or filename.endswith('-release.aar') else filename
            with urlopen(f"{base}/{group.replace('.', '/')}/{name}/{version}/{remote}", timeout=15) as r:
                data = r.read(64 * 1024 * 1024)
            if filename.endswith('.pom'):
                ET.fromstring(data)
            path.write_bytes(data)
        except Exception as ex:
            print(gav, filename, ex, flush=True)


if '--fetch' in sys.argv:
    with ThreadPoolExecutor(max_workers=5) as pool:
        list(pool.map(get, coords))

def pom(gav):
    group, name, version = gav.split(':')
    return cache / f'{group}.{name}-{version}.pom'


def license_for(gav, depth=0):
    path = pom(gav)
    if not path.is_file() or depth > 5:
        return 'UNRESOLVED', gav
    doc = ET.parse(path)
    names = [node.text.strip() for node in doc.findall('./{*}licenses/{*}license/{*}name') if node.text]
    if names:
        return ' | '.join(names), gav
    parent = doc.find('{*}parent')
    if parent is None:
        return 'UNRESOLVED', gav
    return license_for(':'.join(parent.findtext('{*}'+key, '') for key in ('groupId','artifactId','version')), depth + 1)


notices = {}


def inspect(data, location, depth=0):
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        found = []
        for name in archive.namelist():
            if name.endswith('/'):
                continue
            if re.search(r'(^|/)(licenses?|notice|copying|copyright|third.party)([._-]|$)', name, re.I):
                content = archive.read(name)
                sha = hashlib.sha256(content).hexdigest()
                notices.setdefault(sha, (content, []))[1].append(location+'!'+name)
                found.append(sha)
            if depth == 0 and name.endswith('.jar'):
                found.extend(inspect(archive.read(name), location+'!'+name, 1))
        return found


rows = []
for gav in coords:
    group = gav.split(':')[0]
    kind = 'release' if gav in release else 'debug' if gav in runtime else 'tool/test/metadata'
    declared, source = license_for(gav)
    hashes, evidence = [], set()
    for filename in files(gav):
        path = cache / (group + '.' + filename)
        if not path.exists():
            raise ValueError(f'Missing {path}')
        data = path.read_bytes()
        digest = hashlib.sha256(data).hexdigest()
        expected = verified.get(gav, {}).get(filename)
        if expected and digest != expected:
            raise ValueError(f'Unexpected hash {gav} {filename}')
        if not filename.endswith('.pom'):
            assert expected
            evidence.update(inspect(data, gav+'!'+filename))
            hashes.append(filename+'='+digest)
    rows.append([kind, gav, declared, source, hashlib.sha256(pom(gav).read_bytes()).hexdigest(),
                 ';'.join(hashes), ';'.join(sorted(evidence))])
print('coordinates', len(rows), 'release', len(release), 'runtime', len(runtime), 'distinct notices', len(notices))

import json
out = Path('docs/audit')
out.mkdir(exist_ok=True, parents=True)
with (out/'dependencies.tsv').open('w') as stream:
    writer = csv.writer(stream, delimiter='\t', lineterminator='\n')
    writer.writerow('scope coordinate declaration declaredBy pomSHA256 runtimeArchives embeddedNotices'.split())
    writer.writerows([cell or "-" for cell in row] for row in rows)
components = []
for kind, gav, declared, source, pom_hash, hashes, evidence in rows:
    if gav not in runtime:
        continue
    assert 'Apache' in declared and '2.0' in declared, gav
    group, name, version = gav.split(':')
    component = dict(type='library', group=group, name=name, version=version,
                     purl=f'pkg:maven/{group}/{name}@{version}',
                     licenses=[{'license':{'id':'Apache-2.0'}}],
                     properties=[dict(name='sellready:classpath', value=kind),
                                 dict(name='sellready:pomSHA256', value=pom_hash)])
    if hashes:
        component['properties'].append(dict(name='sellready:archives', value=hashes))
    components.append(component)
components.append(
    dict(type='data', name='Unicode CLDR currency labels', version='48',
         licenses=[{'license': {'id': 'Unicode-3.0'}}],
         externalReferences=[dict(type='vcs', url='https://github.com/unicode-org/cldr/blob/acd6d88ae493633240e19a87a721076a8a75c310/common/main/en.xml')],
         properties=[dict(name='sellready:classpath', value='release')])
)
app_version = re.search(r'versionName = "([^"]+)"', Path('app/build.gradle.kts').read_text()).group(1)
bom = dict(bomFormat='CycloneDX', specVersion='1.5', version=1,
           metadata=dict(component=dict(type='application', name='com.yournerds.sellready', version=app_version)),
           components=components)
(out/'sbom.cdx.json').write_text(json.dumps(bom,indent=2)+'\n')
assets = Path('app/src/main/assets')
assets.mkdir(exist_ok=True)
with (assets/'THIRD_PARTY_NOTICES.txt').open('w') as stream:
    print('SellReady runtime components (including debug tooling)\nApache License 2.0\n', file=stream)
    print(*sorted(runtime), sep='\n', file=stream)
    for content, origins in notices.values():
        print('\nEmbedded text from the following archives', *sorted(origins), content.decode().rstrip(), sep='\n', file=stream)

    print('\nCurrency display labels: Unicode CLDR 48 (Unicode-3.0). See UNICODE-LICENSE.txt.', file=stream)
