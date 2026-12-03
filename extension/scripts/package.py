"""Deterministic unsigned XPI from the explicit compiled source and static UI roster."""
import hashlib
import json
import zipfile
from pathlib import Path

root=Path(__file__).resolve().parents[1]
manifest=json.loads((root/'manifest.json').read_text()); version=manifest['version']
files=['manifest.json']+['build/'+p.stem+'.js' for p in sorted((root/'src').glob('*.ts'))]+['ui/'+p.name for p in sorted((root/'ui').iterdir()) if p.is_file()]
assert len(files)==len(set(files)) and all((root/p).is_file() and not (root/p).is_symlink() for p in files)
out=root/'dist';out.mkdir(exist_ok=True);dest=out/f'iceravenx-web-{version}.xpi';temp=dest.with_suffix('.tmp')
with zipfile.ZipFile(temp,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for name in sorted(files):
        i=zipfile.ZipInfo(name,(2020,1,1,0,0,0));i.external_attr=0o100644<<16;i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,(root/name).read_bytes())
with zipfile.ZipFile(temp) as z:
    assert z.testzip() is None and sorted(z.namelist())==sorted(files)
    for p in files:assert z.read(p)==(root/p).read_bytes()
temp.replace(dest);print(f'UNSIGNED XPI {dest.name} sha256={hashlib.sha256(dest.read_bytes()).hexdigest()}')
