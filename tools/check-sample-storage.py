#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Inspect bounded counts only in the isolated synthetic converter of a test emulator.

No keyboard profile, real editor, settings contents, word list, or input log is read.
Run after the fixed suites finish, with no other instrumentation running.
"""
import hashlib
import json
import os
import subprocess

def require(ok, reason):
    if not ok:
        raise SystemExit(reason)

def adb(*args):
    return subprocess.check_output(['adb',*args],timeout=60)

def sample(*args):
    return adb('exec-out','run-as','jp.awai.ime.debug',*args)

def main():
    require(bool(os.environ.get('ANDROID_SERIAL')), 'Set ANDROID_SERIAL to a dedicated emulator.')
    require(adb('shell','getprop','ro.kernel.qemu').strip()==b'1','Use a dedicated test emulator.')
    api=int(adb('shell','getprop','ro.build.version.sdk').strip())
    # The settings test removes its temporary config. The fixed suite writes
    # only the settings schema here. Never print unexpected files or contents.
    core=sample('ls','-A','no_backup/sample_core').decode().splitlines()
    require(core==['config.schema.json'],'Unexpected test profile. Inspect the isolated test setup.')
    summary={'api':api,'package':'jp.awai.ime.debug','sampleCoreSchemaOnly':True,'files':{}}
    # Fixed sizes for this specific revision of Mozc. These files are created
    # on open. Inspect whether any bytes following the 12-byte header were set.
    for name,size in [('boundary.db',80012),('segment.db',320012),('cform.db',2060)]:
        data=sample('cat','no_backup/sample_mozc/profile/'+name)
        require(len(data)==size,'Unexpected table size for '+name)
        count=sum(v!=0 for v in data[12:])
        summary['files'][name]={'bytes':len(data),'nonzeroAfter12':count,
                                'sha256':hashlib.sha256(data).hexdigest()}
        require(count==0,'Nonempty sample table '+name)
    print(json.dumps(summary,indent=2))

if __name__=='__main__':
    main()
