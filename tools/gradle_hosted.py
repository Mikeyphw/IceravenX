"""Hosted-only pinned Gradle distribution runner. No local Gradle execution."""
from __future__ import annotations

import hashlib
import os
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import urllib.request
import zipfile
from pathlib import Path, PurePosixPath

VERSION = '9.5.0'
SHA256 = '553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746'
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

# This exact configuration-stage failure has occurred on required CI while the
# independent CI24 job successfully resolved the same pinned plugin and compiled
# the same source. Retry configuration, never a failed compilation/test/lint task.
COMPOSE_RESOLUTION = "Plugin [id: 'org.jetbrains.kotlin.plugin.compose', version: '2.4.21', apply: false] was not found in any of the following sources:"
COMPOSE_ARTIFACT = "could not resolve plugin artifact 'org.jetbrains.kotlin.plugin.compose:org.jetbrains.kotlin.plugin.compose.gradle.plugin:2.4.21'"
RETRY_DELAYS = (15, 30)

class GradleAttempt:
    """Bounded state derived from the real streamed Gradle output."""
    def __init__(self):
        self.tasks_started = False
        self.plugin_missing = False
        self.artifact_missing = False
        self.failure = False
        self.success = False
        self.other_problem = False
        self.problems = 0
        self.in_problem = False
        self.problem_seen = False

    def observe(self, line):
        line = line.strip()
        if line.startswith('> Task '):
            self.tasks_started = True
        if line == '* What went wrong:':
            self.problems += 1
            self.in_problem = True
        elif self.in_problem and line:
            if line == COMPOSE_RESOLUTION:
                self.plugin_missing = True
            else:
                self.other_problem = True
            self.problem_seen = True
            self.in_problem = False
        if COMPOSE_ARTIFACT in line:
            self.artifact_missing = True
        if line.startswith('BUILD FAILED'):
            self.failure = True
        if line.startswith('BUILD SUCCESSFUL'):
            self.success = True

    def retryable(self, code):
        return (code == 1 and self.failure and not self.success and self.problems == 1
                and self.problem_seen and self.plugin_missing and self.artifact_missing
                and not self.other_problem and not self.tasks_started)


def run_gradle(gradle, args, env):
    command = [str(gradle), '--no-daemon', '--console=plain', *args]
    for index in range(len(RETRY_DELAYS) + 1):
        attempt = GradleAttempt()
        # Always stream the original failure and preserve its real exit status.
        # The archive and toolchain remain the exact verified bytes for every try.
        with subprocess.Popen(command, env=env, stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, text=True, encoding='utf-8',
                              errors='replace') as process:
            assert process.stdout is not None
            for line in process.stdout:
                print(line, end='', flush=True)
                attempt.observe(line)
            code = process.wait()
        if index == len(RETRY_DELAYS) or not attempt.retryable(code):
            return code
        delay = RETRY_DELAYS[index]
        print(f'Gradle configuration-only Compose resolution failure (exit {code}); '
              f'retrying pinned build in {delay}s ({index + 2}/{len(RETRY_DELAYS) + 1}).', flush=True)
        time.sleep(delay)
    raise AssertionError('unreachable retry loop')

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
        return run_gradle(gradle,args,env)

if __name__=='__main__':
    try: sys.exit(run(sys.argv[1:]))
    except (Refused,OSError,zipfile.BadZipFile,ValueError) as e:
        print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
