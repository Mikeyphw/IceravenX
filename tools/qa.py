"""Repository gates and deterministic CI24 test receipts (stdlib only)."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tomllib
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path: sys.path.insert(0,str(ROOT))
REPOSITORY = 'Mikeyphw/IceravenX'
WORKFLOWS = {'iceravenx-ci.yml': 'IceravenX CI', 'iceravenx-ci24.yml': 'IceravenX CI24 (24 Shards)'}
MILESTONES = ('M00','M07A','M01','M07B','W00','W01','M02','M05','W02','M04','M06','W03','M09','M10','M11')
SHARDS = 24

class GateError(ValueError):
    pass

def require(ok, msg):
    if not ok:
        raise GateError(msg)

def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))

def valid_policy(doc):
    require(isinstance(doc, dict) and set(doc)=={'schema_version','repository','base_branch','event','required_workflows','release_qualification'}, 'unexpected CI policy fields')
    require(type(doc['schema_version']) is int and doc['schema_version']==1, 'invalid schema')
    require(doc['repository']==REPOSITORY and doc['base_branch']=='main' and doc['event']=='pull_request' and doc['release_qualification']=='separate', 'wrong CI policy identity or scope')
    rows=doc['required_workflows']
    require(isinstance(rows,list) and len(rows)==len(WORKFLOWS), 'wrong required workflow count')
    require(all(isinstance(x,dict) and set(x)=={'name','workflow_id'} and type(x['workflow_id']) is int and x['workflow_id']>0 and isinstance(x['name'],str) for x in rows), 'invalid workflow entry')
    require({x['name'] for x in rows}==set(WORKFLOWS.values()), 'wrong workflow names')
    require(len({x['workflow_id'] for x in rows})==len(rows), 'duplicate workflow ID')
    return doc

def component_state(doc):
    require(isinstance(doc,dict) and set(doc)=={'schema_version','core','web'}, 'unexpected component fields')
    require(type(doc['schema_version']) is int and doc['schema_version']==1, 'invalid component schema')
    require(all(doc[x] in ('planned','active') for x in ('core','web')), 'invalid component state')
    return doc

def check_components(root, doc):
    state=component_state(doc)
    markers={'core':('app','gradlew','gradlew.bat','gradle','settings.gradle','settings.gradle.kts','build.gradle','build.gradle.kts'), 'web':('extension',)}
    for key, paths in markers.items():
        if state[key]=='planned':
            require(not any((root/p).exists() or (root/p).is_symlink() for p in paths), f'{key}: source exists but component is planned; admit real sources and tests atomically')
    if state['core']=='active':
        # The native scaffold cannot preserve a new executable's mode. Use an explicit,
        # checksum-pinned hosted runner rather than a mode-losing shell wrapper.
        for name in ('tools/gradle_hosted.py','tools/jvm_evidence.py','gradle.properties'):
            p=root/name; require(p.is_file() and not p.is_symlink() and p.stat().st_size>0, f'Core missing {name}')
        hosted=(root/'tools/gradle_hosted.py').read_text()
        require("VERSION = '9.5.0'" in hosted and "SHA256 = '553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746'" in hosted,'unpinned Gradle distribution')
        require(any((root/p).is_file() for p in ('settings.gradle','settings.gradle.kts')),'missing Gradle settings')
        require(any((root/p).is_file() for p in ('app/build.gradle','app/build.gradle.kts')),'missing app build file')
        require((root/'app/src/main/AndroidManifest.xml').is_file(),'missing Android manifest')
        require(any(p.is_file() and p.suffix in ('.kt','.java') for p in (root/'app/src/test').rglob('*')),'missing JVM tests')
    if state['web']=='active':
        for name in ('extension/package.json','extension/package-lock.json','extension/manifest.json'):
            require((root/name).is_file(), f'Web missing {name}')
        package=read_json(root/'extension/package.json')
        require(isinstance(package.get('scripts'),dict) and all(isinstance(package['scripts'].get(x),str) and package['scripts'][x].strip() for x in ('lint','test','build')), 'missing Web lint/test/build scripts')
        require(any(p.is_file() and p.suffix in ('.ts','.js','.mjs','.cjs') for p in (root/'extension/tests').rglob('*')),'missing Web tests')
    return state

def check_repo(root, require_policy=False):
    state=check_components(root,read_json(root/'config/components.json'))
    config=tomllib.loads((root/'.devtool.toml').read_text())
    require(config['workspace']['default_target']=='bootstrap','wrong bootstrap target')
    require(config['targets']['bootstrap']['runner']=='python','wrong bootstrap runner')
    require(any(x['id']=='bootstrap-contract' and x['command']==['python3','-B','tools/qa.py','fast'] for x in config['test']), 'missing actual native test command')
    text=(root/'docs/ROADMAP.md').read_text()
    ids=re.findall(r'^## ((?:M|W)\d\d[A-Z]?) — ',text,re.MULTILINE)
    require(tuple(ids)==MILESTONES,'roadmap roster changed without review')
    for filename, name in WORKFLOWS.items():
        data=(root/'.github/workflows'/filename).read_text()
        require(data.startswith(f'name: {name}\n'),'workflow name mismatch')
        require('pull_request:' in data and 'workflow_dispatch:' in data and '  push:' not in data and 'pull_request_target:' not in data,'unexpected CI event policy')
    policy=root/'config/delivery-required-ci.json'
    if require_policy or policy.exists(): valid_policy(read_json(policy))
    return state

def flatten(suite):
    for test in suite:
        if isinstance(test,unittest.TestSuite): yield from flatten(test)
        else: yield test

def inventory(root=ROOT):
    suite=unittest.defaultTestLoader.discover(str(root/'tests'),top_level_dir=str(root))
    cases=list(flatten(suite)); ids=[t.id() for t in cases]
    require(not any(i.startswith('unittest.loader._FailedTest') for i in ids),'test discovery failed')
    require(len(ids)>=SHARDS and len(ids)==len(set(ids)), 'missing tests or duplicate test IDs; no empty shards allowed')
    return {t.id():t for t in cases}

def assigned(ids, shard, count=SHARDS):
    require(type(shard) is int and 1<=shard<=count and count==SHARDS,'invalid shard')
    ordered=sorted(ids)
    require(len(ordered)>=count and len(set(ordered))==len(ordered),'test roster invalid or would produce empty shards')
    return ordered[shard-1::count]

def source_identity(root):
    def git(*args): return subprocess.check_output(['git','-C',str(root),*args],text=True).strip()
    sha=git('rev-parse','HEAD'); tree=git('rev-parse','HEAD^{tree}')
    require(os.environ.get('ICX_EXPECTED_SHA')==sha,'checkout is not the expected source')
    require(os.environ.get('GITHUB_REPOSITORY')==REPOSITORY,'repository mismatch')
    run=os.environ.get('GITHUB_RUN_ID',''); attempt=os.environ.get('GITHUB_RUN_ATTEMPT','')
    require(run.isdecimal() and int(run)>0 and attempt.isdecimal() and int(attempt)>0,'missing run/attempt identity')
    require(not git('status','--porcelain','--untracked-files=all'),'dirty source checkout')
    state=component_state(read_json(root/'config/components.json'))
    scope='core-m00-m07a-b03-m02-python-and-jvm-regression' if state['core']=='active' else 'bootstrap-python-regression'
    if state['web']=='active': scope+='-w00-w01-web-regression'
    return {'repository':REPOSITORY,'source_sha':sha,'source_tree':tree,'run_id':int(run),'run_attempt':int(attempt),'scope':scope}

def verify_receipts(ids, identity, receipts):
    require(set(receipts)==set(range(1,SHARDS+1)),'missing or unexpected shard receipts')
    observed=[]
    for shard in range(1,SHARDS+1):
        row=receipts[shard]
        require(isinstance(row,dict) and set(row)=={'schema_version','identity','shard','tests','status','ran','failures','errors','skips','expected_failures','unexpected_successes'},f'shard {shard}: invalid receipt schema')
        require(type(row['schema_version']) is int and row['schema_version']==1 and row['identity']==identity and type(row['shard']) is int and row['shard']==shard, f'shard {shard}: identity mismatch')
        tests=assigned(ids,shard)
        require(row['tests']==tests and row['status']=='PASS' and type(row['ran']) is int and row['ran']==len(tests),f'shard {shard}: incomplete or failed roster')
        require(all(type(row[x]) is int and row[x]==0 for x in ('failures','errors','skips','expected_failures','unexpected_successes')),f'shard {shard}: nonpassing cases')
        observed.extend(tests)
    require(sorted(observed)==sorted(ids),'test coverage mismatch')
    return len(observed)

def write_json(path,doc):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(doc,indent=2,sort_keys=True)+'\n',encoding='utf-8')

def check_ci24_scope(root):
    state=check_repo(root,require_policy=True)
    if state['web']=='active':
        from tools import web_evidence
        web_evidence.roster(root)
        require('iceravenx-ci24-web' in (root/'.github/workflows/iceravenx-ci24.yml').read_text(),'CI24 Web evidence job missing')
    if state['core']=='active':
        from tools import jvm_evidence
        jvm_evidence.roster(root)

def main():
    parser=argparse.ArgumentParser(); subs=parser.add_subparsers(dest='cmd',required=True)
    fast=subs.add_parser('fast'); fast.add_argument('--require-policy',action='store_true')
    sub=subs.add_parser('shard'); sub.add_argument('--shard',type=int,required=True); sub.add_argument('--out',type=Path,required=True)
    sub=subs.add_parser('summarize'); sub.add_argument('--artifacts',type=Path,required=True); sub.add_argument('--out',type=Path,required=True)
    args=parser.parse_args()
    if args.cmd=='fast':
        state=check_repo(ROOT,args.require_policy); print('Repository contract verified; component states:',state,flush=True); return 0
    check_ci24_scope(ROOT); identity=source_identity(ROOT); cases=inventory(); ids=list(cases)
    if args.cmd=='shard':
        chosen=assigned(ids,args.shard)
        result=unittest.TextTestRunner(verbosity=2).run(unittest.TestSuite([cases[i] for i in chosen]))
        counts={'failures':len(result.failures),'errors':len(result.errors),'skips':len(result.skipped),'expected_failures':len(result.expectedFailures),'unexpected_successes':len(result.unexpectedSuccesses)}
        passed=result.wasSuccessful() and result.testsRun==len(chosen) and not any(counts.values())
        write_json(args.out/'receipt.json',{'schema_version':1,'identity':identity,'shard':args.shard,'tests':chosen,'status':'PASS' if passed else 'FAIL','ran':result.testsRun,**counts})
        return 0 if passed else 1
    folders={p.name for p in args.artifacts.iterdir()}; expected={f'iceravenx-ci24-shard-{i}' for i in range(1,SHARDS+1)}
    active=component_state(read_json(ROOT/'config/components.json'))['core']=='active'
    if active: expected.add('iceravenx-ci24-jvm')
    web_active=component_state(read_json(ROOT/'config/components.json'))['web']=='active'
    if web_active: expected.add('iceravenx-ci24-web')
    require(folders==expected,'CI24 artifact roster mismatch')
    receipts={}; digests={}
    for i in range(1,SHARDS+1):
        p=args.artifacts/f'iceravenx-ci24-shard-{i}'/'receipt.json'
        require(p.is_file() and not p.is_symlink() and p.stat().st_size<=256*1024,'invalid receipt file')
        receipts[i]=read_json(p); digests[str(i)]=hashlib.sha256(p.read_bytes()).hexdigest()
    count=verify_receipts(ids,identity,receipts)
    summary={'schema_version':1,'identity':identity,'status':'PASS','shards':SHARDS,'test_count':count,'receipt_sha256':digests,'release_qualified':False}
    if active:
        from tools import jvm_evidence
        jvm_dir=args.artifacts/'iceravenx-ci24-jvm'; summary['jvm']=jvm_evidence.verify(ROOT,jvm_dir,identity)
        summary['jvm_receipt_sha256']=hashlib.sha256((jvm_dir/'receipt.json').read_bytes()).hexdigest()
    if web_active:
        from tools import web_evidence
        web_dir=args.artifacts/'iceravenx-ci24-web';summary['web']=web_evidence.verify(ROOT,web_dir,identity)
        summary['web_receipt_sha256']=hashlib.sha256((web_dir/'receipt.json').read_bytes()).hexdigest()
    write_json(args.out/'summary.json',summary)
    print(f'Verified {SHARDS} shards, {count} Python tests and {summary.get("jvm",{}).get("test_count",0)} JVM tests, {summary.get("web",{}).get("test_count",0)} Web tests; not device/release qualification.')
    return 0

if __name__=='__main__':
    try: sys.exit(main())
    except (GateError,OSError,ValueError,KeyError,TypeError,subprocess.SubprocessError) as exc:
        print(f'REFUSED: {exc}',file=sys.stderr); sys.exit(1)
