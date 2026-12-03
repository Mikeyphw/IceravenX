"""Validate a bounded operator-recorded device report; never authorize release."""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import re
import statistics
import subprocess
import sys
from pathlib import Path
from tools import qa

HASH = re.compile(r'[0-9a-f]{64}')
GIT = re.compile(r'[0-9a-f]{40}')


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def read(path, limit=256*1024):
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= limit,'invalid report file')
    def unique(pairs):
        result={}
        for k,v in pairs:
            require(k not in result,'duplicate JSON key')
            result[k]=v
        return result
    return json.loads(path.read_bytes(), object_pairs_hook=unique, parse_constant=lambda _: (_ for _ in ()).throw(ValueError('nonfinite JSON value')))


def sha(path):
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= 256*1024*1024,'invalid evidence artifact')
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()


def plan(root):
    doc=read(root/'config/acceptance/m11.json')
    require(set(doc)=={'schema_version','cases','performance_metrics','minimum_samples'} and doc['schema_version']==1,'bad acceptance plan')
    cases=doc['cases'];ids=[r['id'] for r in cases]
    require(len(ids)==len(set(ids)) and set(r['milestone'] for r in cases)==set(qa.MILESTONES),'incomplete acceptance roster')
    require(all(set(r)=={'id','milestone','description'} and re.fullmatch(r'[a-z][a-z0-9_]{1,60}',r['id']) and 0<len(r['description'])<=300 for r in cases),'invalid case roster')
    require(doc['performance_metrics']==['startup_ms','navigation_ms','peak_pss_kib'] and doc['minimum_samples']==5,'invalid performance plan')
    return doc


def evaluate(root, report, evidence_dir, *, source_sha, source_tree, target_apk, core_apk, xpi):
    spec=plan(root)
    require(GIT.fullmatch(source_sha) and GIT.fullmatch(source_tree),'invalid source identity')
    actual={'source_sha':source_sha,'source_tree':source_tree,'target_apk_sha256':sha(target_apk),'core_apk_sha256':sha(core_apk),'xpi_sha256':sha(xpi)}
    compatibility=read(root/'config/compatibility/iceraven-2.52.0-arm64.json')
    require(actual['target_apk_sha256']==compatibility['apk_sha256'],'target APK is not admitted')
    require(set(report)=={'schema_version','identity','device','cases','performance'} and report['schema_version']==1 and report['identity']==actual,'device report identity mismatch')
    device=report['device'];require(set(device)=={'sdk','abi','lsposed_version'} and type(device['sdk']) is int and 26<=device['sdk']<=100 and device['abi']=='arm64-v8a' and isinstance(device['lsposed_version'],str) and re.fullmatch(r'[A-Za-z0-9_.+ -]{1,64}',device['lsposed_version']),'invalid device context')
    expected={r['id'] for r in spec['cases']};rows=report['cases'];require(isinstance(rows,list) and len(rows)<=len(expected),'invalid device cases')
    found={};require(evidence_dir.is_dir() and not evidence_dir.is_symlink(),'invalid evidence directory')
    for row in rows:
        require(isinstance(row,dict) and set(row)=={'id','outcome','file','sha256'},'invalid case receipt')
        i=row['id'];require(i in expected and i not in found and row['outcome'] in ('PASS','FAIL'),'unknown, duplicate or invalid case')
        require(isinstance(row['file'],str) and re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}',row['file']) and row['file'] not in ('.','..') and HASH.fullmatch(row['sha256']),'unsafe evidence locator')
        p=evidence_dir/row['file'];require(sha(p)==row['sha256'],'case evidence digest differs');found[i]=row['outcome']
    measurements={};perf=report['performance'];require(isinstance(perf,dict) and set(perf)<=set(spec['performance_metrics']),'unknown performance metrics')
    for metric, values in perf.items():
        require(set(values)=={'stock','combined'},'unpaired workload')
        a,b=values['stock'],values['combined'];require(isinstance(a,list) and isinstance(b,list) and len(a)==len(b) and spec['minimum_samples']<=len(a)<=100 and all(type(x) in (int,float) and math.isfinite(x) and 0<x<=1e10 for x in a+b),'invalid paired measurements')
        stock,combined=statistics.median(a),statistics.median(b)
        measurements[metric]={'samples':len(a),'stock_median':stock,'combined_median':combined,'change_percent':round((combined/stock-1)*100,3)}
    require(found.get('performance')!='PASS' or set(measurements)==set(spec['performance_metrics']),'performance pass missing paired measurements')
    missing=sorted(expected-found.keys());failed=sorted(i for i,v in found.items() if v=='FAIL')
    return {'schema_version':1,'identity':actual,'recorded_cases':len(found),'required_cases':len(expected),'missing':missing,'failed':failed,'performance':measurements,
            'record_status':'FAILED' if failed else 'PENDING' if missing else 'COMPLETE_REQUIRES_INDEPENDENT_REVIEW',
            'device_qualified':False,'release_qualified':False,'release_authorized':False}


def main():
    p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='action',required=True);sub.add_parser('plan');v=sub.add_parser('review')
    for n in ('report','evidence-dir','target-apk','core-apk','xpi'):v.add_argument('--'+n,type=Path,required=True)
    a=p.parse_args()
    if a.action=='plan': print(json.dumps(plan(qa.ROOT),indent=2));return 0
    def git(*args):return subprocess.check_output(['git','-C',str(qa.ROOT),*args],text=True,timeout=30).strip()
    require(not git('status','--porcelain','--untracked-files=all'),'review requires clean checkout')
    result=evaluate(qa.ROOT,read(a.report),a.evidence_dir,source_sha=git('rev-parse','HEAD'),source_tree=git('rev-parse','HEAD^{tree}'),target_apk=a.target_apk,core_apk=a.core_apk,xpi=a.xpi)
    print(json.dumps(result,sort_keys=True,indent=2));return 1 if result['failed'] else 3 if result['missing'] else 0


if __name__=='__main__':
    try:sys.exit(main())
    except (OSError,ValueError,KeyError,TypeError,subprocess.SubprocessError) as e:
        print('REFUSED: '+str(e),file=sys.stderr);sys.exit(2)
