"""Check committed license coverage, provider boundaries and common secret patterns."""
import csv
import json
import re
import subprocess
import sys
from pathlib import Path
from xml.etree import ElementTree as ET


def git(*args):
    return subprocess.check_output(['git', *args])


def scan():
    key = re.compile(rb'-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----|(?:gh[pousr]_|github_pat_|AKIA|ASIA|AIza)[a-zA-Z0-9_]{16,}|xox[baprs]-[a-zA-Z0-9-]{12,}|(?:storePassword|keyPassword|client_secret)\s*[:=]\s*["\x27][^"\x27\n]+')
    names = re.compile(r'(^|/)(\.env(?:\..*)?|local\.properties|google-services\.json|key\.properties|id_rsa)$|\.(jks|keystore|p12|pfx|pem|key)$', re.I)
    if '--history' in sys.argv:
        objects = git('rev-list', '--objects', '--all').decode().splitlines()
        paths = (line.split(' ', 1) for line in objects if ' ' in line)
        entries = ((path, git('cat-file', 'blob', obj)) for obj, path in paths
                   if git('cat-file', '-t', obj).strip() == b'blob')
    else:
        entries = ((path, Path(path).read_bytes()) for path in git('ls-files', '-z').decode().split('\0') if path)
    count = 0
    for path, content in entries:
        count += 1
        if names.search(path) or key.search(content):
            raise SystemExit('Review potential credential in ' + path)
    print('Secret pattern scan passed for', count, 'objects')


scan()
manifest = ET.parse('app/src/main/AndroidManifest.xml')
android = '{http://schemas.android.com/apk/res/android}'
assert not manifest.findall('uses-permission')
app = manifest.find('application')
assert app.get(android+'allowBackup') == 'false' and app.get(android+'supportsRtl') == 'true'
assert app.get(android+'fullBackupContent') == 'false'
assert app.get(android+'dataExtractionRules') == '@xml/data_extraction_rules'
rules = ET.parse('app/src/main/res/xml/data_extraction_rules.xml').getroot()
domains = {'root', 'file', 'database', 'sharedpref', 'external', 'device_root', 'device_file',
           'device_database', 'device_sharedpref'}
assert {rule.tag for rule in rules} == {'cloud-backup', 'device-transfer'}
for rule in rules:
    assert {(entry.tag, entry.get('domain'), entry.get('path')) for entry in rule} == {
        ('exclude', domain, '.') for domain in domains}
provider, = app.findall('provider')
assert provider.get(android+'exported') == 'false'
assert provider.get(android+'grantUriPermissions') == 'true'
assert provider.get(android+'authorities') == '${applicationId}.capture'
assert provider.find('meta-data').get(android+'resource') == '@xml/capture_paths'
assert {(e.tag, e.get('path')) for e in ET.parse('app/src/main/res/xml/capture_paths.xml').getroot()} == {
    ('cache-path', path+'/') for path in ('capture','listing-share','listing-export')}

audit = Path('docs/audit')
with (audit/'dependencies.tsv').open() as stream:
    rows = {r['coordinate']: r for r in csv.DictReader(stream, delimiter='\t')}
verified = {':'.join(node.get(k) for k in ('group','name','version')):
            {a.get('name'): a.find('{*}sha256').get('value') for a in node}
            for node in ET.parse('gradle/verification-metadata.xml').findall('.//{*}component')}
locks = {line.split('=')[0] for path in Path('.').glob('*/gradle.lockfile')
         for line in path.read_text().splitlines() if ':' in line and '=' in line}
assert set(rows) == locks | verified.keys()
bom = json.loads((audit/'sbom.cdx.json').read_text())
app_version = re.search(r'versionName = "([^"]+)"', Path('app/build.gradle.kts').read_text()).group(1)
assert bom['metadata']['component']['version'] == app_version
cldr, = [component for component in bom['components'] if component['type'] == 'data']
assert (cldr['name'], cldr['version']) == ('Unicode CLDR currency labels', '48')
assert cldr['licenses'] == [{'license': {'id': 'Unicode-3.0'}}]
assert 'UNICODE LICENSE V3' in Path('app/src/main/assets/UNICODE-LICENSE.txt').read_text()
components = {':'.join(c[k] for k in ('group','name','version'))
              for c in bom['components'] if c['type'] != 'data'}
notices = Path('app/src/main/assets/THIRD_PARTY_NOTICES.txt').read_text().splitlines()
for scope in ['debug','release']:
    expected = {x.split('=')[0] for x in Path('app/gradle.lockfile').read_text().splitlines()
                if scope+'RuntimeClasspath' in x and ':' in x}
    if scope == 'release':
        assert expected == {gav for gav, row in rows.items() if row['scope'] == 'release'}
    if '--resolved' in sys.argv:
        with Path('app/build/reports/m0/runtime-components.tsv').open() as stream:
            actual = {':'.join(line.strip().split('\t')[1:]) for line in stream if line.startswith(scope)}
        assert actual == expected, actual ^ expected
assert components == {gav for gav, row in rows.items() if row['scope'] in ('debug','release')}
for gav in components:
    assert gav in notices and 'Apache' in rows[gav]['declaration']
    for pair in rows[gav]['runtimeArchives'].split(';'):
        if pair != '-':
            filename, digest = pair.split('=')
            assert verified[gav][filename] == digest
print('Verified provider scope,', len(rows), 'audit records and', len(components), 'SBOM components')

metadata = Path('fastlane/metadata/android')
for tag in ['en-US','es-ES','fr-FR','ht','pt-BR','zh-CN','ar']:
    for name, limit in [('title',30), ('short_description',80), ('full_description',4000)]:
        assert 0 < len((metadata/tag/(name+'.txt')).read_text().strip()) <= limit
