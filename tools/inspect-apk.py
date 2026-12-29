#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check the signed APK. Requires Android SDK build-tools 36 on PATH."""
import argparse
import hashlib
import json
import re
import struct
import subprocess
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]

def verify(check, why):
    if not check:
        raise ValueError(why)

def digest(blob):
    return hashlib.sha256(blob).hexdigest()

def inspect(apk):
    def run(*args):
        return subprocess.run([*args,str(apk)],check=True,capture_output=True,text=True).stdout
    evidence=[]
    badging=run('aapt2','dump','badging')
    package=re.search("package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'",badging)
    verify(package and package[1]=='jp.awai.ime','Wrong package')
    sdk=int(re.search(r"(?:minSdkVersion|sdkVersion):'([0-9]+)'",badging)[1])
    target=int(re.search(r"targetSdkVersion:'([0-9]+)'",badging)[1])
    permissions=sorted(set(re.findall(r"uses-permission[^:]*: name='([^']+)'",badging)))
    verify(permissions==['android.permission.VIBRATE'],permissions)
    verify('application-debuggable' not in badging and sdk==26 and target==36,'Check release flags / SDK')
    evidence += [x for x in badging.splitlines() if x.startswith(('package:','minSdk','sdkVersion','targetSdk','uses-permission','native-code'))]
    manifest=run('aapt2','dump','xmltree','--file','AndroidManifest.xml')
    for flag in ('allowBackup','usesCleartextTraffic'):
        verify(re.search(r'android:'+flag+r'\(0x[0-9a-f]+\)=false',manifest),flag)
    verify('android:dataExtractionRules(' in manifest and 'android:fullBackupContent(' in manifest,'Missing backup exclusions')
    service=manifest.split('E: service (')
    verify(len(service)==2 and all(x in service[1] for x in
        ['"jp.awai.ime.AwaiService"','"android.permission.BIND_INPUT_METHOD"',
         '"android.view.InputMethod"','"android.view.im"']),'Missing protected input service')
    verify('":samples"' in service[0] and '"jp.awai.ime.CheckActivity"' in service[0],'Missing sample process')
    evidence.extend(['AwaiService with BIND_INPUT_METHOD', 'allowBackup=false, usesCleartextTraffic=false',
                     'Sample process :samples, backup and transfer rules present'])
    signature=run('apksigner','verify','--verbose','--print-certs')
    evidence += signature.splitlines()
    for v in [2,3]:
        verify(re.search(r'Verified using v%d scheme .*: true'%v,signature),'Missing v%d signature'%v)
    signer=re.search(r'Signer #1 certificate SHA-256 digest: ([a-fA-F0-9]{64})',signature)[1]
    run('zipalign','-c','-P','16','4')
    evidence.append('zipalign -c -P 16 4 passed')
    abis={'arm64-v8a':183,'x86_64':62}
    libs={}
    with zipfile.ZipFile(apk) as z:
        verify(z.testzip() is None,'CRC error')
        if int(package[2]) >= 2:
            verify('META-INF/version-control-info.textproto' not in z.namelist(),
                   'Release contains checkout-specific VCS metadata')
        for name in z.namelist():
            file=Path(name)
            verify(not any(part.lower().startswith(('.env','.git','id_rsa','id_ed25519','id_ecdsa'))
                           for part in file.parts), 'Unexpected local file in APK')
            verify(file.name.lower() not in ('credentials.json','local.properties','google-services.json',
                                            'secrets.properties','keystore.properties','signing.properties')
                   and file.suffix.lower() not in ('.jks','.key','.pem','.keystore','.p12','.pfx','.pkcs12','.p8'),
                   'Unexpected credential file in APK')
        verify(len(set(z.namelist()))==len(z.namelist()),'Duplicate ZIP entries')
        for path in ('LICENSE','MOZC_NOTICES.txt','THIRD-PARTY-NOTICES.md','CORE-NOTICES.md','AWAI.txt','ThirdPartyNotices.txt'):
            verify(len(z.read('assets/'+path))>256,'Missing license '+path)
        verify(z.read('assets/cases.tsv')==(ROOT/'app/src/main/assets/cases.tsv').read_bytes(),'Different samples')
        verify(not any(n.startswith('assets/') and n.endswith(('.tsv','.jsonl')) and n!='assets/cases.tsv'
                       for n in z.namelist()),'Unexpected test data in release')
        for line in (ROOT/'verification/mozc.sha256').read_text().splitlines():
            wanted,filename=line.split()
            verify(wanted==digest(z.read(filename)),'Different Mozc artifact '+filename)
        for path in sorted(name for name in z.namelist() if name.endswith('.so')):
            _,abi,library=path.split('/')
            data=z.read(path)
            module='mozc' if library=='libmozc.so' else 'app'
            verify(data==(ROOT/module/'src/main/jniLibs'/abi/library).read_bytes(),path+' source binary mismatch')
            verify(data[:6]==b'\x7fELF\x02\x01' and struct.unpack_from('<H',data,18)[0]==abis[abi],path+' wrong ABI')
            off=struct.unpack_from('<Q',data,32)[0]
            size,n=struct.unpack_from('<HH',data,54)
            align=[]
            for i in range(n):
                typ,flags,offset,vaddr,_,_,_,a=struct.unpack_from('<II6Q',data,off+i*size)
                if typ==1:
                    verify(a>=16384 and (vaddr-offset)%16384==0,path+' LOAD alignment')
                    align.append(a)
            verify(align,path+' missing LOAD sections')
            libs[path]={'alignment':min(align),'sha256':digest(data)}
            evidence.append('%s  PT_LOAD >= %d' % (path,min(align)))
        expected={'lib/'+abi+'/'+name for abi in abis for name in ['libmozc.so','libMeltypeNative.so','libmeltype_jni.so']}
        verify(set(libs)==expected,'Missing native library')
    result=dict(package=package[1],versionCode=int(package[2]),version=package[3],minSdk=sdk,targetSdk=target,
        permissions=permissions,abi=list(abis),bytes=apk.stat().st_size,sha256=digest(apk.read_bytes()),
        certificateSha256=signer,signatures=['v2','v3'],nativeLibraries=libs)
    evidence.append('APK SHA-256 '+result['sha256'])
    return result,'\n'.join(evidence)+'\n'

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk',type=Path)
    parser.add_argument('--save',action='store_true',help='Update verification/apk.json and verification/evidence/apk-checks.txt')
    args=parser.parse_args()
    result,report=inspect(args.apk)
    print(report,end='')
    if args.save:
        (ROOT/'verification/apk.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
        (ROOT/'verification/evidence/apk-checks.txt').write_text(report)
