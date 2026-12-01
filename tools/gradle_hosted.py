"""Hosted-only pinned Gradle distribution runner. No local Gradle execution."""
from __future__ import annotations
import hashlib
import os
from pathlib import Path, PurePosixPath
import shutil
import stat
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

VERSION = '9.7.1'
SHA256 = 'acd53f1edaf02f1a8ff99879f8a34b302661a057d9b063ae9e35b552f804d20a'
URL = f'https://services.gradle.org/distributions/gradle-{VERSION}-bin.zip'
MAX_BYTES = 512 * 1024 * 1024

class Refused(ValueError): pass

def digest(path):
    with path.open('rb') as f: return hashlib.file_digest(f, 'sha256').hexdigest()

def check_zip(archive, dest, version=VERSION):
    root=f'gradle-{version}'
    with zipfile.ZipFile(archive) as z:
        seen=set();total=0
        for info in z.infolist():
            name=info.filename.rstrip('/');p=PurePosixPath(name)
            if not name or p.is_absolute() or p.as_posix()!=name or '\\' in name or any(x in ('','.','..') for x in name.split('/')) or p.parts[0]!=root or name in seen:
                raise Refused('unsafe distribution member')
            seen.add(name); mode=info.external_attr>>16; kind=stat.S_IFMT(mode)
            if kind not in (0,stat.S_IFREG,stat.S_IFDIR) or mode & 0o7000: raise Refused('unsafe distribution file type/mode')
            total+=info.file_size
            if total>MAX_BYTES*3: raise Refused('distribution expansion exceeds limit')
            target=dest.joinpath(*p.parts)
            if info.is_dir(): target.mkdir(parents=True,exist_ok=True);continue
            target.parent.mkdir(parents=True,exist_ok=True)
            with z.open(info) as src,target.open('xb') as dst: shutil.copyfileobj(src,dst)
            target.chmod(0o755 if mode & 0o111 else 0o644)
    binary=dest/root/'bin/gradle'
    if not binary.is_file() or not os.access(binary,os.X_OK): raise Refused('Gradle executable missing')
    return binary

def run(args):
    if os.environ.get('GITHUB_ACTIONS')!='true' or os.environ.get('CI')!='true': raise Refused('Android Gradle is hosted CI only')
    tmp=os.environ.get('TMPDIR') or os.environ.get('RUNNER_TEMP')
    if not tmp or not Path(tmp).is_dir(): raise Refused('hosted temporary directory missing')
    with tempfile.TemporaryDirectory(prefix='iceravenx-gradle-',dir=Path(tmp).resolve()) as raw:
        work=Path(raw);archive=work/'gradle.zip'
        with urllib.request.urlopen(URL,timeout=60) as src,archive.open('xb') as dst:
            size=0
            while block:=src.read(1024*1024):
                size+=len(block)
                if size>MAX_BYTES: raise Refused('distribution exceeds download limit')
                dst.write(block)
        if digest(archive)!=SHA256: raise Refused('Gradle distribution SHA-256 mismatch')
        gradle=check_zip(archive,work)
        env=dict(os.environ,TMPDIR=raw)
        return subprocess.run([str(gradle),'--no-daemon',*args],env=env,check=False).returncode

if __name__=='__main__':
    try: sys.exit(run(sys.argv[1:]))
    except (Refused,OSError,zipfile.BadZipFile,ValueError) as e:
        print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
