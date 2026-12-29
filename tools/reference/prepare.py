#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Create a separate test-only project for the tagged, unmodified preview engine."""
import hashlib
import io
import shutil
import sys
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "build/reference"
SHA = 'd5c8e4d89a65fce9c980dec235001e00fb7fbf30'
SRC = 'https://codeload.github.com/meltype/Meltype/zip/' + SHA
APK = 'https://github.com/meltype/Meltype/releases/download/android-v0.1.0-preview.1/Meltype.apk'

def fetch(name, url, digest):
    if len(sys.argv) == 2:
        data = (Path(sys.argv[1]) / name).read_bytes()
    else:
        with urllib.request.urlopen(url, timeout=90) as response:
            data = response.read()
    if hashlib.sha256(data).hexdigest() != digest:
        raise SystemExit(f'Unexpected SHA-256 for {name}')
    return zipfile.ZipFile(io.BytesIO(data))

def write(path, data):
    dest = OUT / path
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(data)

source = fetch('reference.zip', SRC, 'a67879718d06a5a13ab56dadff236a528308a6254ff31fd3ca2ea305a43d8e0d')
binary = fetch('reference.apk', APK, 'a4e46a6cbae6d0e70cd1867e2964cee48876813e01d97b1c9b9a38ee6ee5fe73')
base = 'app/src/main/kotlin/io/github/ninjin0802/keyboard/app/'
for entry in source.namelist():
    prefix = f'Meltype-{SHA}/android/'
    if not entry.startswith(prefix) or entry.endswith('/'):
        continue
    path = entry[len(prefix):]
    if (path.startswith(('mozc/src/main/', base + 'core/', 'gradle/')) or
        path in ['mozc/MOZC_COMMIT', 'mozc/build.gradle.kts', 'mozc/consumer-rules.pro',
                 'build.gradle.kts', 'settings.gradle.kts', base + 'input/FieldPolicy.kt']):
        write(path, source.read(entry))
for entry in binary.namelist():
    if entry.startswith('lib/') and entry.endswith('.so'):
        target = 'mozc' if entry.endswith('/libmozc.so') else 'app'
        write(target + '/src/main/jniLibs/' + entry[4:], binary.read(entry))
    elif entry in ('assets/mozc.data','assets/MOZC_NOTICES.txt'):
        write('mozc/src/main/' + entry, binary.read(entry))
write('app/src/main/assets/cases.tsv', (ROOT/'app/src/main/assets/cases.tsv').read_bytes())
for item in ('controls.tsv','spacing.tsv','boundaries.tsv','holdout.tsv'):
    path = 'app/src/androidTest/assets/' + item
    write(path, (ROOT/path).read_bytes())
write('app/src/main/AndroidManifest.xml', b'<manifest><application android:allowBackup="false" xmlns:android="http://schemas.android.com/apk/res/android" /></manifest>')
write('gradle.properties', (ROOT/'gradle.properties').read_bytes())
for item in ['app.gradle.kts', 'PreviewTest.kt','PerfLog.kt']:
    dest = {'app.gradle.kts':'app/build.gradle.kts','PreviewTest.kt':'app/src/androidTest/kotlin/PreviewTest.kt',
            'PerfLog.kt':base + 'PerfLog.kt'}[item]
    write(dest, Path(__file__).with_name(item).read_bytes())
print(f'Prepared independent instrumented preview test at {OUT}')
