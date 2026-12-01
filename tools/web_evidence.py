"""CI24 Web evidence: exact case roster, source identity and XPI byte inventory."""
from __future__ import annotations
import argparse, hashlib, json, re, shutil, sys, zipfile
from pathlib import Path
from tools import qa

def roster(root):
    cases=re.findall(r'^test\("([a-z][a-z0-9_]+)",', (root/'extension/tests/run.mjs').read_text(),re.M)
    qa.require(len(cases)>=24 and len(cases)==len(set(cases)), 'Web test roster invalid')
    return sorted(cases)

def inspect(root,results,xpi):
    for p,limit in [(results,256*1024),(xpi,8*1024*1024)]:qa.require(p.is_file() and not p.is_symlink() and 0<p.stat().st_size<=limit,'Invalid Web evidence file')
    result=qa.read_json(results);expected=roster(root)
    qa.require(result=={'schema_version':1,'cases':[{'name':n,'status':'PASS'} for n in expected]},'Web test failures, missing or duplicate cases')
    ext=root/'extension'; source_manifest=qa.read_json(ext/'manifest.json')
    names={'manifest.json'}|{'build/'+p.stem+'.js' for p in (ext/'src').glob('*.ts')}|{'ui/'+p.name for p in (ext/'ui').iterdir() if p.is_file()}
    with zipfile.ZipFile(xpi) as z:
        qa.require(sum(x.file_size for x in z.infolist())<=16*1024*1024,'XPI expanded limit exceeded')
        qa.require(len(z.namelist())==len(set(z.namelist())) and set(z.namelist())==names and z.testzip() is None,'XPI member roster or CRC mismatch')
        qa.require(json.loads(z.read('manifest.json'))==source_manifest,'XPI manifest mismatch')
        for n in names:
            qa.require(not n.startswith('/') and '..' not in Path(n).parts,'unsafe XPI path')
            content=z.read(n);qa.require(bool(content),'empty XPI member')
            if not n.startswith('build/'):qa.require(content==(ext/n).read_bytes(),'XPI static content drift: '+n)
        members={n:hashlib.sha256(z.read(n)).hexdigest() for n in sorted(names)}
    return {'cases':expected,'test_count':len(expected),'result_sha256':hashlib.sha256(results.read_bytes()).hexdigest(),'xpi_sha256':hashlib.sha256(xpi.read_bytes()).hexdigest(),'xpi_members':members,'signed':False}

def collect(root,results,xpi,output,identity):
    data=inspect(root,results,xpi);output.mkdir(parents=True,exist_ok=False)
    shutil.copyfile(results,output/'results.json');shutil.copyfile(xpi,output/'extension.xpi')
    qa.write_json(output/'receipt.json',{'schema_version':1,'identity':identity,'status':'PASS',**data})

def verify(root,output,identity):
    qa.require(output.is_dir() and not output.is_symlink() and {p.name for p in output.iterdir()}=={'results.json','extension.xpi','receipt.json'},'Web evidence inventory mismatch')
    p=output/'receipt.json';qa.require(p.is_file() and not p.is_symlink() and p.stat().st_size<=256*1024,'Web receipt invalid')
    data=inspect(root,output/'results.json',output/'extension.xpi')
    qa.require(qa.read_json(p)=={'schema_version':1,'identity':identity,'status':'PASS',**data},'Web receipt identity/digest mismatch')
    return data

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--results',type=Path,required=True);p.add_argument('--xpi',type=Path,required=True);p.add_argument('--out',type=Path,required=True);a=p.parse_args()
    try: collect(qa.ROOT,a.results,a.xpi,a.out,qa.source_identity(qa.ROOT))
    except (OSError,ValueError,KeyError,TypeError,zipfile.BadZipFile) as e:print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
