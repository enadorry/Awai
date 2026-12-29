#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify downloaded public inputs and inventory the upstream components used by Awai."""
import argparse
import csv
import hashlib
import json
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
COMMIT = '25f4a1f91c0fea1f25644b5b2d8d18b59966aae9'
PREVIEW = 'd5c8e4d89a65fce9c980dec235001e00fb7fbf30'
TAG = 'android-v0.1.0-preview.1'
RELEASE = 'https://github.com/meltype/Meltype/releases'
UPSTREAM = 'https://codeload.github.com/meltype/Meltype/zip/'
INPUTS = dict(
    current=('current.zip',UPSTREAM+COMMIT,'14d7a754743a38cf1c3332288e7483795b881327ce67272980d4c808f8151117'),
    preview=('reference.zip',UPSTREAM+PREVIEW,'a67879718d06a5a13ab56dadff236a528308a6254ff31fd3ca2ea305a43d8e0d'),
    release=('reference.apk',RELEASE+'/download/'+TAG+'/Meltype.apk','a4e46a6cbae6d0e70cd1867e2964cee48876813e01d97b1c9b9a38ee6ee5fe73'))
COMPONENTS = (
    ('engine/src', 'src'), ('engine/dictionaries', 'dictionaries'), ('engine/native/mozc', 'native/mozc'),
    ('engine/android/app/src', 'android/app/src'), ('engine/android/tools', 'android/tools'),
    ('app/src/main/kotlin/app', 'android/app/src/main/kotlin/app'),
    ('app/src/test/kotlin/app', 'android/app/src/test/kotlin/app'),
    ('mozc/src/main/kotlin','android/mozc/src/main/kotlin'),
    ('mozc/src/main/proto','android/mozc/src/main/proto'),
    ('tools/build-mozc.sh','android/tools/build-mozc.sh'))

def sha(data):
    return hashlib.sha256(data).hexdigest()

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('inputs',type=Path,help='Directory with current.zip, reference.zip, reference.apk')
    parser.add_argument('--output',type=Path,default=ROOT/'build/results/origins')
    args=parser.parse_args()
    meta={'retrieved':'2026-12-28','repository':'https://github.com/meltype/Meltype',
          'sourceRevision':COMMIT,'sourceRevisionTime':'2026-12-28T03:06:09Z',
          'referenceRevision':PREVIEW,'referenceTag':TAG,'referencePublished':'2026-11-21T17:47:15Z',
          'referencePackage':'app.meltype.keyboard','referenceVersionCode':3511,
          'referenceRelease':RELEASE+'/tag/'+TAG,
          'mozcRevision':(ROOT/'mozc/MOZC_COMMIT').read_text().strip(),'artifacts':{}}
    for key,(name,url,wanted) in INPUTS.items():
        src=args.inputs/name
        if sha(src.read_bytes())!=wanted:
            raise ValueError('Unexpected input '+name)
        meta['artifacts'][key]=dict(filename=name,url=url,sha256=wanted,bytes=src.stat().st_size)
    rows=[]
    with zipfile.ZipFile(args.inputs/'current.zip') as z:
        contents=set(z.namelist())
        for here,there in COMPONENTS:
            root=ROOT/here
            for f in sorted([root] if root.is_file() else root.rglob('*')):
                if not f.is_file() or {'bin','obj','build','__pycache__'}.intersection(f.relative_to(root).parts):
                    continue
                path=there if f==root else there+'/'+f.relative_to(root).as_posix()
                up=f'Meltype-{COMMIT}/'+path
                digest=sha(f.read_bytes())
                prior=sha(z.read(up)) if up in contents else ''
                status='unchanged' if prior==digest else 'modified' if prior else 'new'
                rows.append([f.relative_to(ROOT).as_posix(),path if prior else '',status,prior,digest])
    for k in ('new','modified','unchanged'):
        print(k,sum(row[2]==k for row in rows))
    args.output.mkdir(parents=True,exist_ok=True)
    (args.output/'provenance.json').write_text(json.dumps(meta,indent=2)+'\n',encoding='utf-8')
    with (args.output/'upstream-files.tsv').open('w',encoding='utf-8',newline='') as fp:
        writer=csv.writer(fp,delimiter='\t',lineterminator='\n')
        writer.writerow(['file','upstream','status','upstreamSha256','awaiSha256'])
        writer.writerows(sorted(rows))

if __name__=='__main__':
    main()
