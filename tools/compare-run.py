#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Compare a fresh, fixed-input Android run to the shipped measurements."""
import argparse
import json
from pathlib import Path
from report import SOURCES, FILES, checked, matches, metric, require, score, sha, tsv, write_tsv

def compare(folder,reference):
    reference=Path(reference).resolve() if reference else None
    summary={}
    comparisons=[]
    for key,(title,path,baseline,n,digest) in SOURCES.items():
        suite=FILES[key]
        if not (folder/(suite+'.jsonl')).exists(): continue
        refs=tsv(path)
        require(sha(path)==digest and len(refs)==n,'Unexpected fixed inputs for '+suite)
        rows=checked(suite,refs,folder,folder,detailed=True)
        previous=(checked(suite,refs,reference,reference,detailed=True) if reference
                  else checked(baseline,refs,detailed=True))
        counts=summary[key]=score(rows)
        counts['differentResults']=sum(row['actual']!=prev['actual'] for row,prev in zip(rows,previous))
        counts['differentLive']=sum(row['live']!=prev['live'] for row,prev in zip(rows,previous))
        print(f"{title}　判定を満たす例 {counts['passed']} / {n}　前回と異なる確定結果 {counts['differentResults']} 件")
        for row,prev in zip(rows,previous):
            comparisons.append(dict(suite=title,id=row['id'],keys=row['keys'],expected=row['expected'],
                rule=metric(row),previous=prev['actual'],actual=row['actual'],passed=int(matches(row)),
                previousLive=prev['live'],live=row['live'],changed=int(prev['actual']!=row['actual'])))
    require(bool(comparisons),'No complete fixed runs to compare')
    (folder/'run-metrics.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    write_tsv(folder/'run-comparison.tsv',comparisons)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folder',type=Path,help='Output directory from run-emulator-checks.sh')
    parser.add_argument('--reference',type=Path,help='Optional earlier run. The default is the published API 26 result.')
    args=parser.parse_args()
    compare(args.folder.resolve(),args.reference)
