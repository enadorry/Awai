#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Package the local, signed release without any signing material, SDK, or build state."""
import argparse
import base64
import hashlib
import json
from pathlib import Path
import re
import shutil
import stat
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
VER = ROOT/'verification'
INCLUDE = ('.gitattributes','.gitignore','LICENSE','README.md','gradle','gradlew','gradlew.bat','gradle.properties',
           'build.gradle.kts','settings.gradle.kts','nuget.config','app/src','app/build.gradle.kts',
           'app/proguard-rules.pro','mozc/src','mozc/MOZC_COMMIT','mozc/consumer-rules.pro','mozc/build.gradle.kts',
           'editor-test/src','editor-test/build.gradle.kts','engine/src','engine/dictionaries',
           'engine/native/mozc','engine/android/app/src','engine/android/tools','docs','tools','verification')
EXCLUDE = {'.DS_Store','.gradle','.kotlin','.git','build','obj','bin','prebuilt','__pycache__','.idea','local.properties','.env','.envrc','.ssh','.aws','.secrets','.netrc','.npmrc','.git-credentials',
           'signing','signing.properties','keystore.properties','secrets.properties','google-services.json','credentials.json'}
FORBIDDEN = {'.key','.keystore','.jks','.pfx','.p12','.pem','.apk','.idsig','.aab','.store','.gpg',
             '.ppk','.pkcs12','.p8','.env','.token','.log','.sqlite','.db','.kdbx','.apks',
             '.der','.jwk','.keytab'}
ALLOWED_BINARIES = {'gradle/wrapper/gradle-wrapper.jar', 'mozc/src/main/assets/mozc.data'}
for target in ['arm64-v8a','x86_64']:
    ALLOWED_BINARIES.add('mozc/src/main/jniLibs/'+target+'/libmozc.so')
    for item in ['libmeltype_jni.so','libMeltypeNative.so']:
        ALLOWED_BINARIES.add('app/src/main/jniLibs/'+target+'/'+item)

def ensure(flag, msg):
    if not flag:
        raise ValueError(msg)

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def sources():
    result=[]
    for item in INCLUDE:
        path=ROOT/item
        ensure(path.exists(), 'Missing '+item)
        for src in ([path] if path.is_file() else path.rglob('*')):
            rel=src.relative_to(ROOT)
            if EXCLUDE.intersection(rel.parts) or rel.suffix=='.pyc': continue
            ensure(not any(p.lower() in EXCLUDE or p.lower().startswith(('.env.','id_rsa','id_ecdsa','id_ed25519',
                    'service-account','service_account','client_secret','secret.json','secrets.','.secrets','credentials'))
                    for p in rel.parts),
                   'Local credentials must stay out of the archive: '+str(rel))
            ensure(not src.is_symlink(), 'Unexpected symlink '+str(rel))
            if not src.is_file(): continue
            ensure(rel.suffix.lower() not in FORBIDDEN, 'Unexpected private or build file '+str(rel))
            if rel.as_posix() not in ALLOWED_BINARIES and rel.suffix not in {'.png','.webp'}:
                data=src.read_bytes()
                ensure(b'\x00' not in data and not re.search(br'-----BEGIN [^-]*PRIVATE KEY-----\s*\n',data),
                    'Unexpected binary or key '+str(rel))
                # Allow only the documented virtual Roslyn mapping in the NativeAOT builder.
                if rel.as_posix()=='tools/build-engine.sh':
                    data=data.replace(b'\ncanonical_root=/work'+b'space/Awai\n',b'\n',1)
                ensure(b'/work' + b'space/' not in data and b'/home/' + b'agent/' not in data,'Machine path '+str(rel))
            result.append(rel.as_posix())
    ensure(len(result)==len(set(result)) and ALLOWED_BINARIES<=set(result),'Missing binary or duplicate source path')
    return sorted(result)

def data_file(name):
    return (name in ['LICENSE','tools/report.py','tools/report/index.html','tools/check-sample-storage.py','tools/origins.py','tools/compare-run.py','mozc/MOZC_COMMIT','mozc/src/main/assets/MOZC_NOTICES.txt']
            or name.startswith(('docs/','verification/','app/src/main/assets/','app/src/androidTest/',
                                'editor-test/src/','tools/reference/'))
            or name.endswith(('/Replay.kt','/TypingKeys.cs','/JapaneseProductNames.cs')))

def archive(dest,base,paths,readme=None,*,source_dir=ROOT):
    with zipfile.ZipFile(dest,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        def add(name,data,mode):
            info=zipfile.ZipInfo(base+'/'+name,(2026,12,29,0,0,0))
            info.create_system=3
            info.external_attr=(stat.S_IFREG | mode) << 16
            z.writestr(info,data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=6)
        if readme: add('README.md',readme.encode(),0o644)
        for rel in paths:
            mode=0o755 if rel=='gradlew' or rel.endswith(('.sh','.py')) else 0o644
            add(rel,(source_dir/rel).read_bytes(),mode)
    with zipfile.ZipFile(dest) as z:
        ensure(z.testzip() is None,'Bad archive')
        ensure(len(set(z.namelist()))==len(z.namelist()),'Duplicate entries')
        ensure(all(n.startswith(base+'/') and '..' not in Path(n).parts for n in z.namelist()),'Unsafe name')

def guide(dest,meta):
    template=(ROOT/'tools/guide/index.html').read_text(encoding='utf-8')
    brand=(ROOT/'tools/report/index.html').read_text(encoding='utf-8')
    values={'mark':re.search(r'<svg .*?</svg>',brand,flags=re.S)[0]}
    for k in ('setup','choose','keyboard','dark','tools','options','choices','check','different'):
        raw=(ROOT/'docs/images'/(k+'.png')).read_bytes()
        ensure(raw.startswith(b'\x89PNG\r\n\x1a\n'),k)
        values[k]='data:image/png;base64,'+base64.b64encode(raw).decode('ascii')
    for k in ('version','certificateSha256','sha256'): values[k]=meta[k]
    for k,v in values.items():
        ensure('{{'+k+'}}' in template,'Guide missing '+k)
        template=template.replace('{{'+k+'}}',v)
    ensure('{{' not in template,'Unfilled guide value')
    dest.write_text(template,encoding='utf-8')

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=ROOT/'build/package')
    parser.add_argument('--apk',type=Path,help='Signed APK whose metadata is in verification/apk.json')
    parser.add_argument('--source-only',action='store_true',help='Prepare the buildable project, without re-generating the report')
    args=parser.parse_args()
    meta=json.loads((VER/'apk.json').read_text(encoding='utf-8'))
    prefix='Awai-'+meta['version']
    out=args.output.resolve()
    ensure(out!=ROOT and (ROOT not in out.parents or (ROOT/'build' in out.parents)), 'Choose an output directory outside the sources')
    out.mkdir(parents=True,exist_ok=True)
    files=[]
    def new(name):
        files.append(out/name)
        return files[-1]
    if not args.source_only:
        ensure(args.apk and digest(args.apk)==meta['sha256'],'Specify the APK matching verification/apk.json')
        subprocess.run([sys.executable,str(ROOT/'tools/inspect-apk.py'),str(args.apk)],check=True)
        subprocess.run([sys.executable,str(ROOT/'tools/report.py')],check=True)
        shutil.copyfile(args.apk,new(prefix+'.apk'))
        shutil.copyfile(VER/'report.html',new('Awai-report.html'))
        shutil.copyfile(VER/'comparison.tsv',new('Awai-results.tsv'))
        for src,name in [('keyboard','keyboard'),('ready','home'),('dark','dark')]:
            shutil.copyfile(ROOT/'docs/images'/(src+'.png'),new('Awai-'+name+'.png'))
    guide(new('Awai-guide.html'),meta)
    source=sources()
    archive(new(prefix+'-source.zip'),'Awai',source)
    if not args.source_only:
        # A raw HTML file on GitHub is served as plain text. Keep the interactive
        # guide and report together so they can be opened locally after extraction.
        archive(new('Awai-offline.zip'),'Awai',
                ['Awai-guide.html','Awai-report.html','Awai-results.tsv'],source_dir=out)
        data_readme=(
            '# あわいの検証データ\n\n'
            '最初に [検証レポート](verification/report.html) をブラウザーで開いてください。'
            ' [比較表](verification/comparison.tsv)、[集計](verification/metrics.json)、[仕様と出典](docs/SPEC.md) も参照できます。\n\n'
            '固定例文は app/src/main/assets と app/src/androidTest/assets、測定記録は verification にあります。'
            'オフラインで python3 tools/report.py を実行するとレポートと集計を再生成できます。'
            '配布版の署名とハッシュは verification/apk.json にあります。\n\n'
            'このZIPはデータと測定用のコードを収録しています。'
            'アプリをビルドしたり [再検証手順](docs/BUILD.md) を実行したりする場合は、'
            '同時に配布する '+prefix+'-source.zip を展開してください。\n')
        archive(new('Awai-verification.zip'),'AwaiVerification',[n for n in source if data_file(n)],data_readme)
    checks=''.join(digest(p)+'  '+p.name+'\n' for p in files)
    (out/'SHA256SUMS.txt').write_text(checks,encoding='utf-8')
    print('Source entries',len(source))
    print(checks,end='')

if __name__=='__main__':
    main()
