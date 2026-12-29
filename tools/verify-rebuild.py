#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Compare a fresh Gradle release with the published Awai APK and its recorded tests."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
VER = ROOT / 'verification'
SIGNATURES = {'META-INF/MANIFEST.MF', 'META-INF/AWAI.SF', 'META-INF/AWAI.RSA'}


def check(condition, message):
    if not condition:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def payload(path, signed):
    # Only the known signature records are excluded. Other META-INF files are app data.
    with zipfile.ZipFile(path) as apk:
        names = set(apk.namelist())
        check(len(names) == len(apk.namelist()), 'Duplicate APK entry')
        check((names & SIGNATURES) == (SIGNATURES if signed else set()), 'Unexpected signature files')
        return {n: digest(apk.read(n)) for n in sorted(names - SIGNATURES)}


def check_tests(build):
    with (VER / 'evidence/unit-tests.tsv').open(encoding='utf-8') as handle:
        expected = [(r['suite'], r['test']) for r in csv.DictReader(handle, delimiter='\t')
                    if r['result'] == 'PASS']
    found = []
    for xml in (build / 'test-results/testDebugUnitTest').glob('TEST-*.xml'):
        for test in ET.parse(xml).getroot().findall('testcase'):
            check(not any(test.find(e) is not None for e in ('failure', 'error', 'skipped')),
                  'Test failed or skipped: ' + test.attrib['name'])
            found.append((test.attrib['classname'], test.attrib['name']))
    check(expected and sorted(found) == sorted(expected), 'Unit test cases differ')
    lint = (build / 'reports/lint-results-debug.txt').read_text(encoding='utf-8').strip()
    check(lint == 'No issues found.', 'Check Android Lint results')
    return {'unitTestsPassed': len(found), 'androidLint': lint}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path, help='Original signed Awai APK')
    parser.add_argument('--project', type=Path, default=ROOT, help='Rebuilt source directory')
    parser.add_argument('--core', action='store_true', help='Also check output of tools/measure-core.sh')
    args = parser.parse_args()
    build = args.project / 'app/build'
    release = build / 'outputs/apk/release/app-release-unsigned.apk'
    reference = json.loads((VER / 'apk.json').read_text(encoding='utf-8'))
    sha = digest(args.apk.read_bytes())
    check(sha == reference['sha256'], 'Input APK is not this recorded release')
    before = payload(args.apk, True)
    after = payload(release, False)
    changed = sorted(n for n in before.keys() | after.keys() if before.get(n) != after.get(n))
    check(not changed, 'Different or missing APK entries: ' + ', '.join(changed))
    for key, lib in reference['nativeLibraries'].items():
        check(after[key] == lib['sha256'], 'Library mismatch: ' + key)
    data = {'signedApkSha256': sha, 'matchedEntries': len(before), 'excluded': sorted(SIGNATURES),
            **check_tests(build), 'entriesSha256': before}
    if args.core:
        results = {}
        for name in ['awai-core.txt', 'preserve-core.txt', 'awai-spaces.txt', 'awai-boundaries.txt',
                     'awai-core.jsonl', 'preserve-core.jsonl']:
            expected = VER / ('results' if name.endswith('.jsonl') else 'evidence') / name
            actual = args.project / 'build/results/core' / name
            results[name] = digest(actual.read_bytes())
            check(results[name] == digest(expected.read_bytes()), 'Core measurement differs: ' + name)
        data['coreOutputSha256'] = results
    print(json.dumps(data, indent=2, ensure_ascii=False))


if __name__ == '__main__':
    main()
