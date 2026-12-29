#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Obtain only the matching OSS Mozc artifacts from the verified upstream build."""
import hashlib
from pathlib import Path
import shutil
import sys
import tempfile
import urllib.request
import zipfile

BASE = Path(__file__).resolve().parents[1] / 'mozc'
VERSION = 'android-v0.1.0-preview.1'
URL = f'https://github.com/meltype/Meltype/releases/download/{VERSION}/Meltype.apk'
DIGEST = 'a4e46a6cbae6d0e70cd1867e2964cee48876813e01d97b1c9b9a38ee6ee5fe73'
MOZC = 'a069a88d4cb5c011de0f9aebb6c149a1c808d904'

def prepare(path):
    if (BASE / 'MOZC_COMMIT').read_text().strip() != MOZC:
        raise SystemExit('The Mozc source revision has changed. Rebuild from source.')
    with path.open('rb') as stream:
        if hashlib.sha256(stream.read()).hexdigest() != DIGEST:
            raise SystemExit('SHA-256 mismatch for upstream release')
    with zipfile.ZipFile(path) as package:
        for name in ['lib/arm64-v8a/libmozc.so', 'lib/x86_64/libmozc.so',
                     'assets/mozc.data', 'assets/MOZC_NOTICES.txt']:
            target = BASE / 'src/main' / name.replace('lib/', 'jniLibs/')
            target.parent.mkdir(parents=True, exist_ok=True)
            data = package.read(name)
            print(hashlib.sha256(data).hexdigest(), name)
            target.write_bytes(data)

if __name__ == '__main__':
    if len(sys.argv) > 1:
        prepare(Path(sys.argv[1]))
    else:
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'Meltype.apk'
            with urllib.request.urlopen(URL, timeout=90) as response, path.open('wb') as dst:
                shutil.copyfileobj(response, dst)
            prepare(path)
