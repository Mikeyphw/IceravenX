"""Fail-closed CI24 JVM evidence; exact roster, source, run and XML digest."""
from __future__ import annotations

import argparse
import hashlib
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

from tools import qa

CASE_FILE='app/src/test/kotlin/io/github/mikeyphw/iceravenx/foundation/FoundationCases.kt'
TEST_CLASS='io.github.mikeyphw.iceravenx.foundation.FoundationTest'

def roster(root):
    names=re.findall(r'^\s*"([a-z][a-z0-9_]+)" to \{', (root/CASE_FILE).read_text(),re.MULTILINE)
    qa.require(len(names)>=24 and len(names)==len(set(names)), 'JVM roster invalid')
    return sorted(names)

def inspect_xml(root,files):
    expected=roster(root); found=[];digests={}
    for p in sorted(files):
        qa.require(p.is_file() and not p.is_symlink() and 0<p.stat().st_size<=2*1024*1024,'invalid JVM XML')
        raw=p.read_bytes();qa.require(b'<!DOCTYPE' not in raw.upper() and b'<!ENTITY' not in raw.upper(),'unsafe JVM XML')
        el=ET.fromstring(raw);qa.require(el.tag=='testsuite','wrong JVM result root')
        cases=el.findall('testcase');qa.require(int(el.attrib['tests'])==len(cases)>0,'JVM testcase count mismatch')
        qa.require(all(int(el.attrib[k])==0 for k in ('failures','errors','skipped')),'JVM failures or skips')
        for item in cases:
            qa.require(item.get('classname')==TEST_CLASS and not any(item.find(k) is not None for k in ('failure','error','skipped')),'wrong JVM testcase or failure')
            m=re.fullmatch(r'verify\[([a-z][a-z0-9_]+)\]',item.get('name',''))
            qa.require(m is not None,'unknown JVM test name');found.append(m[1])
        qa.require(p.name not in digests,'duplicate XML filename');digests[p.name]=hashlib.sha256(raw).hexdigest()
    qa.require(sorted(found)==expected,'incomplete/duplicate JVM roster')
    return {'cases':expected,'test_count':len(expected),'xml_sha256':digests}

def collect(root,xml,output,identity):
    files=list(xml.glob('TEST-*.xml'));data=inspect_xml(root,files)
    output.mkdir(parents=True,exist_ok=False)
    for p in files: (output/p.name).write_bytes(p.read_bytes())
    qa.write_json(output/'receipt.json',{'schema_version':1,'identity':identity,'status':'PASS',**data})

def verify(root,output,identity):
    qa.require(output.is_dir() and not output.is_symlink(), 'invalid JVM evidence directory')
    files=list(output.glob('TEST-*.xml')); receipt_path=output/'receipt.json'
    qa.require(receipt_path.is_file() and not receipt_path.is_symlink() and receipt_path.stat().st_size<=128*1024, 'invalid JVM receipt')
    qa.require(set(output.iterdir())==set(files)|{receipt_path}, 'unexpected JVM evidence files')
    receipt=qa.read_json(receipt_path);data=inspect_xml(root,files)
    qa.require(receipt=={'schema_version':1,'identity':identity,'status':'PASS',**data},'JVM receipt identity or digest mismatch')
    return data

def main():
    p=argparse.ArgumentParser();p.add_argument('--xml',type=Path,required=True);p.add_argument('--out',type=Path,required=True);args=p.parse_args()
    collect(qa.ROOT,args.xml,args.out,qa.source_identity(qa.ROOT))
if __name__=='__main__':
    try: main()
    except (OSError,ValueError,KeyError,TypeError,ET.ParseError) as e: print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
