#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Validate independent measurement runs and build an offline Japanese report."""
import csv
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TEST = ROOT / 'app/src/androidTest/assets'
VER = ROOT / 'verification'
RESULTS = VER / 'results'
EVIDENCE = VER / 'evidence'
SOURCES = {
    'main': ('基本', ROOT/'app/src/main/assets/cases.tsv', 'awai-26', 151, 'ca04995003fad6bdb2316f865d5d75642315639a4856b66c0b22b9041e368be5'),
    'extra': ('追加', TEST/'controls.tsv', 'controls-26', 36, 'ab04a391ad86ddd84975ed6da4faf0f17d6086cd16799106db7fc55b578c1660'),
    'spaces': ('空白', TEST/'spacing.tsv', 'spacing-26', 72, '4bd8675e1e514e955978848c0e915ab63822da50b5ca2e7ea2898075866645e9'),
    'boundary': ('境界', TEST/'boundaries.tsv', 'boundaries-26', 32, 'e819253b1b93b4df1562d4ff38543d2a2dd06087ba06fb23eecf711f0f18a18a'),
    'holdout': ('応用', TEST/'holdout.tsv', 'holdout-26', 60, '1629de95c6e91d90e733a3bbf1cb4bed8800510dcd988a7ab5118b009d22e1c7'),
}
FILES = dict(main='samples',extra='controls',spaces='spacing',boundary='boundaries',holdout='holdout')

def require(ok, msg):
    if not ok:
        raise ValueError(msg)

def tsv(path):
    with path.open(encoding='utf-8', newline='') as f:
        return list(csv.DictReader(f, delimiter='\t'))

def lines(path):
    return [json.loads(x) for x in path.read_text(encoding='utf-8').splitlines()]

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def metric(row):
    return 'no_latin' if row['group']=='空白・日本語' else 'exact'

def matches(row, key='actual'):
    if metric(row)=='no_latin':
        return bool(row[key]) and not re.search('[a-zA-Z]',row[key])
    return row['expected']==row[key]

def latin(text):
    return re.findall('[a-zA-Z]+', text.lower())

def score(rows):
    rows = list(rows)
    exact = [x for x in rows if metric(x)=='exact']
    engine = [x for x in rows if x['field'] in ('text','private')]
    mixed = [x for x in rows if x['group'] in ('日英混在','応用・日英混在','追加・混在')]
    return dict(count=len(rows), passed=sum(map(matches,rows)),
        exact=sum(x['actual']==x['expected'] for x in exact), exactTotal=len(exact),
        caseless=sum(x['actual'].casefold()==x['expected'].casefold() for x in exact),
        live=sum(matches(x,'live') for x in rows),
        engineTotal=len(engine), enginePass=sum(map(matches,engine)),
        recordedSteps=sum(len(x['steps']) for x in rows),
        latinPreserved=sum(latin(x['actual'])==latin(x['expected']) for x in mixed),
        mixedTotal=len(mixed))

def trace(row):
    return {k:row[k] for k in ('actual','live','candidates','steps','atKey') if k in row}

def checked(name, refs, results=RESULTS, evidence=EVIDENCE, detailed=False):
    require('OK (1 test)' in (evidence/(name+'.txt')).read_text(),name+' run failed')
    rows=lines(results/(name+'.jsonl'))
    require(len(rows)==len(refs),name+' row count')
    for r,base in zip(rows, refs):
        tag=name+' '+base['id']
        require(all(r[k]==v for k,v in base.items()),tag+' changed case')
        direct=r['field'] not in ('text','private')
        if not name.startswith('preview-'):
            require(r['route']==('direct' if direct else 'engine'),tag+' wrong route')
        if direct and not name.startswith('preview-'):
            require(r['keys']==r['actual'] and not r['steps'] and not r['candidates'],tag+' not literal')
        else:
            require([s[0] for s in r['steps']]==[r['keys'][:i+1] for i in range(len(r['keys']))],tag+' invalid keystrokes')
        if detailed:
            require(len(r['atKey'])==len(r['steps']),tag+' candidate trace length')
            for step in r['atKey']:
                require(isinstance(step['waiting'],bool) and len(step['candidates'])<=12,tag+' invalid candidate trace')
        require(bool(r['actual']) and len(r['candidates'])<=12,tag+' missing result or candidate limit')
    return rows

def english_replays(name, refs):
    raw=(EVIDENCE/name).read_text(encoding='utf-8').splitlines()
    texts=[line.split('Enter: ',1)[1] for line in raw if line.startswith('>   Enter: ')]
    require(len(texts)==len(refs),name+' wrong count')
    return [matches(dict(base,actual=out)) for base,out in zip(refs,texts)]

def write_tsv(path, rows):
    with path.open('w',encoding='utf-8',newline='') as f:
        out=csv.DictWriter(f,list(rows[0]),delimiter='\t',lineterminator='\n')
        out.writeheader()
        out.writerows(rows)

def groups(rows):
    return {g:score(r for r in rows if r['group']==g) for g in dict.fromkeys(x['group'] for x in rows)}

def correction(row, probes):
    """Use only completed attempts with the original keys and a successful selection at every step."""
    labels={'縮':'縮める','次':'次の文節','前':'前の文節','確定要求':'確定'}
    for probe in probes:
        steps=probe['steps']
        actions=[s['action'] for s in steps[1:]]
        keys=probe['keys']+''.join(a.removeprefix('入力　') for a in actions if a.startswith('入力　'))
        if (keys==row['keys'] and steps[-1]['committed']==row['expected']
                and not any(a.startswith('候補なし') for a in actions)):
            return ' → '.join(labels.get(a,a) for a in actions)
    return ''

def build():
    data = {}
    comparisons = []
    facts = {'sets':{},'baselines':{},'editor':{},'judgeOnly':{}}
    seen=set()
    previous_inputs=set()
    facts['repeat']={}
    facts['secondary']={}
    facts['refresh']={}
    facts['refreshFirst']={}
    facts['preview']={}
    facts['paired']={}
    for key,(title,path,name,n,digest) in SOURCES.items():
        refs=tsv(path)
        require(len(refs)==n and sha(path)==digest,'Case file changed '+path.name)
        for case in refs:
            require(case['id'] not in seen,'Duplicate ID')
            seen.add(case['id'])
        if key=='holdout':
            keys={r['keys'] for r in refs}
            require(len(keys)==n and not (keys & previous_inputs),'Repeated holdout input')
        previous_inputs.update(r['keys'] for r in refs)
        rows=checked(name,refs,detailed=True)
        for tag,folder in [('repeat','repeat-26'),('secondary','replication-35'),
                           ('refresh','update-26'),('refreshFirst','update-26-first')]:
            source=VER/folder
            other=checked(FILES[key],refs,source,source,detailed=True)
            differences={k:[a['id'] for a,b in zip(rows,other) if a[k]!=b[k]]
                         for k in ('actual','live','candidates','steps')}
            facts[tag][key]={**score(other),'changed':differences}
            for a,b in zip(rows,other):
                a[tag]=b['actual']
                a.setdefault('trials',{})[tag]=trace(b)
        preview='preview-26' if key=='main' else 'preview-'+FILES[key]+'-26'
        prev=checked(preview,refs)
        baseline={'preview-26':prev}
        facts['preview'][key]={**score(prev),'groups':groups(prev),
                'comparable':score(r for r in prev if r['field'] in ('text','private'))}
        pairs={'both':[],'awaiOnly':[],'previewOnly':[],'neither':[],'different':[]}
        for row,original in zip(rows,prev):
            if row['route']!='engine':
                continue
            result={(True,True):'both',(True,False):'awaiOnly',
                    (False,True):'previewOnly',(False,False):'neither'}[matches(row),matches(original)]
            pairs[result].append(row['id'])
            if row['actual']!=original['actual']:
                pairs['different'].append(row['id'])
        require(len(pairs['both'])+len(pairs['previewOnly'])==facts['preview'][key]['comparable']['passed'],
                'Preview coverage differs for '+key)
        require(len(pairs['both'])+len(pairs['awaiOnly'])==score(rows)['enginePass'],
                'Awai coverage differs for '+key)
        facts['paired'][key]=pairs
        if key=='main':
            facts['baselines']['preview-26']=facts['preview'][key]
            for stage in ('initial-26','casing-26'):
                b=checked(stage,refs)
                baseline[stage]=b
                facts['baselines'][stage]={**score(b),'groups':groups(b),
                    'comparable':score(r for r in b if r['field'] in ('text','private'))}
        if key=='extra':
            b=checked('casing-controls-26',refs)
            baseline['casing-26']=b
            facts['baselines']['casing-controls-26']={**score(b),'groups':groups(b)}
        if key=='spaces':
            src=tsv(VER/'spaces.tsv')
            require([(x['intent'],x['input']) for x in src]==[(x['group'].split('・')[1],x['keys']) for x in refs], 'spacing mismatch')
            for version in ('upstream','awai'):
                result=english_replays(version+'-spaces.txt',refs)
                facts['judgeOnly'][version]={'english':sum(result[:40]),'japaneseWithoutLatin':sum(result[40:])}
        for i,r in enumerate(rows):
            other={k:v[i] for k,v in baseline.items()}
            for k,v in other.items():
                r[k]=v['actual']
                r['trials'][k]=trace(v)
            r['ok']=matches(r)
            r['liveOk']=matches(r,'live')
            r['rule']=metric(r)
            comparisons.append(dict(suite=title, id=r['id'],group=r['group'],field=r['field'],route=r['route'],
                keys=r['keys'],expected=r['expected'],rule=metric(r),preview=r.get('preview-26',''),
                initial=r.get('initial-26',''),casing=r.get('casing-26',''),live=r['live'],actual=r['actual'],
                repeat26=r['repeat'],api35=r['secondary'],passed=int(r['ok']), steps=len(r['steps']),
                candidates=json.dumps(r['candidates'],ensure_ascii=False),
                previewPassed=int(matches(r,'preview-26')) if r['route']=='engine' else '',
                different=int(r['id'] in pairs['different']) if r['route']=='engine' else '',correction='',
                v020Live26=r['trials']['refresh']['live'],v020Actual26=r['refresh'],
                v020Passed26=int(matches(r,'refresh')),
                v020FirstLive26=r['trials']['refreshFirst']['live'],v020FirstActual26=r['refreshFirst']))
        facts['sets'][key] = {'title':title,'sha256':digest,**score(rows),'groups':groups(rows)}
        data[key] = rows
    # Separate Android view measurements from full editor input and linguistic scores.
    facts['appearance']={}
    for api in (26,35):
        name='appearance-'+str(api)
        require('OK (1 test)' in (EVIDENCE/(name+'.txt')).read_text(),name+' run failed')
        panel=tsv(RESULTS/(name+'.tsv'))
        expected={(str(w),str(h),tone) for w,h in [(320,568),(384,800),(740,360),(820,1150)] for tone in ('1','2')}
        require(len(panel)==8 and {(r['widthDp'],r['heightDp'],r['tone']) for r in panel}==expected,name+' incomplete')
        for row in panel:
            small=row['heightDp']=='360'
            require(row['keyHeightDp']==('38' if small else '56') and row['digitRow']==('false' if small else 'true')
                    and row['tools']==row['password']==row['formatRefresh']=='PASS',name+' layout mismatch')
        facts['appearance'][str(api)]=len(panel)
    # Independent touch tests of the actual, signed release. No personal editor is inspected.
    extra = {}
    for api in [26,35]:
        key='editor-'+str(api)
        require('OK (1 test)' in (EVIDENCE/(key+'.txt')).read_text(),key+' run failed')
        raw=tsv(RESULTS/(key+'.tsv'))
        require(len(raw)==28 and len({r['case'] for r in raw})==len(raw),key+' incomplete')
        require(all(r['actual']==r['expected'] for r in raw),key+' wrong string')
        require(all((int(r['composingStart'])>=0)==(r['case'] in ('live','before-restore')) for r in raw),key+' state mismatch')
        facts['editor'][str(api)]={'passed':len(raw),'count':len(raw)}
        extra[key]=raw
    require([(r['case'],r['expected']) for r in extra['editor-26']]==
            [(r['case'],r['expected']) for r in extra['editor-35']],'Editor coverage differs')
    landscape=tsv(RESULTS/'editor-26-landscape.tsv')
    require('OK (1 test)' in (EVIDENCE/'editor-26-landscape.txt').read_text() and
            landscape==extra['editor-26'],'Landscape test differs from portrait')
    facts['landscape']={'api':26,'count':len(landscape),'passed':len(landscape)}
    require({'immediate','send','english-sentence','literal','toggle-back','japanese-particle','english-after-space'} <=
            {r['case'] for r in extra['editor-26']},'Missing editor regression')
    for key in ('dictionary','settings','interactions'):
        require('OK (1 test)' in (EVIDENCE/(key+'-26.txt')).read_text(),key+' run failed')
    extra['interactions']=lines(RESULTS/'interactions-26.jsonl')
    require('OK (1 test)' in (EVIDENCE/'repairs-26.txt').read_text(),'Correction tests incomplete')
    extra['repairs']=lines(RESULTS/'repairs-26.jsonl')
    require(len(extra['repairs'])>=11,'Missing follow-up probes')
    facts['probes']=len(extra['interactions'])
    facts['repairProbes']=len(extra['repairs'])
    facts['corrections']={}
    for group in ('main','holdout'):
        missed=[r for r in data[group] if not r['ok']]
        for r in missed:
            r['correction']=correction(r,extra['interactions']+extra['repairs'])
        facts['corrections'][group]={'count':len(missed),'passed':sum(bool(r['correction']) for r in missed)}
    paths={r['id']:r.get('correction','') for rows in data.values() for r in rows}
    for r in comparisons:
        r['correction']=paths[r['id']]
    extra['dictionary']=tsv(RESULTS/'dictionary-26.tsv')
    extra['settings']=tsv(RESULTS/'settings-26.tsv')
    require(len(extra['dictionary'])==7 and all(r['passed']=='true' for r in extra['dictionary']),'dictionary failed')
    require(len(extra['settings'])==3 and len(extra['interactions'])==22,'Missing settings or action records')
    core_refs=None
    for version in ('upstream','awai','preserve'):
        text=(EVIDENCE/(version+'-core.txt')).read_text()
        ok,n=map(int,re.search(r'(\d+)/(\d+)',text).groups())
        misses=re.findall(r' → (.*?) \(期待: (.*?)\)',text)
        require(len(misses)==n-ok,version+' evaluation length')
        require(n==387,'Core test count')
        if version!='upstream':
            detail=lines(RESULTS/(version+'-core.jsonl'))
            require(len(detail)==n and sum(x['Ok'] for x in detail)==ok,'Core detail count mismatch')
            names=[x['Key'] for x in detail]
            if core_refs is not None: require(names==core_refs,'Core cases differ')
            core_refs=names
        facts['judgeOnly'].setdefault(version,{}).update(tests=n,passed=ok,caseOnly=sum(a.casefold()==b.casefold() for a,b in misses))
    apk=json.loads((VER/'apk.json').read_text())
    require(apk['permissions']==['android.permission.VIBRATE'],'Unexpected APK permissions')
    require(apk['sha256'] in (EVIDENCE/'apk-checks.txt').read_text(),'APK evidence mismatch')
    facts['apk']=apk
    provenance=json.loads((VER/'provenance.json').read_text())
    require('Verified using v2 scheme (APK Signature Scheme v2): true' in
            (EVIDENCE/'reference-signature.txt').read_text(),'Missing preview signature')
    facts['referenceVersion']=provenance['referenceTag']
    facts['referenceDigest']=provenance['artifacts']['release']['sha256']
    facts['storage']={}
    for api in (26,35):
        profile=json.loads((EVIDENCE/f'storage-{api}.json').read_text())
        require(profile['api']==api and profile['package']=='jp.awai.ime.debug' and profile['sampleCoreSchemaOnly'],
                'Unexpected sample profile')
        require(len(profile['files'])==3 and all(not entry['nonzeroAfter12'] for entry in profile['files'].values()),
                'Sample table not empty')
        facts['storage'][str(api)]=profile
    before=tsv(RESULTS/'before-confirm-35.tsv')
    require(before[-1]['case']=='immediate' and before[-1]['actual']!=before[-1]['expected'], 'Original timing evidence')
    for api in (26,35):
        previous=tsv(VER/'development/before-toggle-a'/('editor-'+str(api)+'.tsv'))
        require(previous[-1]['case']=='literal' and previous[-1]['actual']!=previous[-1]['expected'], 'Original mode evidence')
    conflict=tsv(VER/'development/simultaneous-26/editor.tsv')
    require(conflict[-1]['case']=='live' and conflict[-1]['composingStart']=='-1', 'Concurrent trial evidence')
    facts['fixedRows']=len(comparisons)
    facts['uniqueInputs']=len(previous_inputs)
    facts['uniqueInputFields']=len({(r['field'],r['keys']) for r in comparisons})
    facts['recordedSteps']=sum(r['steps'] for r in comparisons)
    facts['waitingSteps']=sum(int(s['waiting']) for group in data.values() for r in group for s in r['atKey'])
    facts['unitTests']=len(tsv(EVIDENCE/'unit-tests.tsv'))
    require(facts['unitTests']>=73 and all(r['result']=='PASS' for r in tsv(EVIDENCE/'unit-tests.tsv')), 'Unit tests')
    require('No issues found' in (EVIDENCE/'lint.txt').read_text(),'Lint findings')
    rebuild=json.loads((EVIDENCE/'rebuild.json').read_text(encoding='utf-8'))
    require(rebuild['signedApkSha256']==apk['sha256'] and rebuild['matchedEntries']==len(rebuild['entriesSha256']),
            'Rebuilt release does not match')
    require(rebuild['unitTestsPassed']==facts['unitTests'] and rebuild['androidLint']=='No issues found.',
            'Rebuilt tests do not match')
    for name,meta in apk['nativeLibraries'].items():
        require(rebuild['entriesSha256'][name]==meta['sha256'],'Rebuilt library mismatch '+name)
    require(len(rebuild['coreOutputSha256'])==6,'Missing core checks')
    for name,digest in rebuild['coreOutputSha256'].items():
        source=RESULTS if name.endswith('.jsonl') else EVIDENCE
        require(sha(source/name)==digest,'Core test does not match '+name)
    facts['rebuildEntries']=rebuild['matchedEntries']
    standalone={'sets':data,'facts':facts,'extra':extra}
    write_tsv(VER/'comparison.tsv',comparisons)
    (VER/'metrics.json').write_text(json.dumps(facts,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    template=(ROOT/'tools/report/index.html').read_text(encoding='utf-8')
    require(template.count('/*__RECORDS__*/')==1,'Invalid template')
    rendered=template.replace('/*__RECORDS__*/',json.dumps(standalone,ensure_ascii=False,separators=(',',':')).replace('<',r'\u003c'))
    (VER/'report.html').write_text(rendered, encoding='utf-8')
    for key,group in facts['sets'].items():
        print('%s %s/%s (steps %s)' % (key,group['passed'],group['count'],group['recordedSteps']))
    print('Verified %d fixed cases. HTML and TSV written to %s' % (len(comparisons),VER))

if __name__=='__main__':
    build()
