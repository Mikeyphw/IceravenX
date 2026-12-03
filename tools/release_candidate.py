"""Read-only candidate evidence. No signing, deployment, or release authorization."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

from tools import qa
from tools.archive_security import inventory, regular_archive
from tools.inspect_apk import manifest

CORE = 'io.github.mikeyphw.iceravenx'
XPOSED = 'app/src/main/resources/META-INF/xposed'
CORE_FILES = {'java_init.list', 'module.prop', 'scope.list'}
PERMISSIONS = {'android.permission.INTERNET', 'android.permission.ACCESS_NETWORK_STATE',
               'android.permission.RECEIVE_BOOT_COMPLETED', 'com.termux.permission.RUN_COMMAND',
               CORE+'.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'}


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def core_structure(root, apk):
    regular_archive(apk, 128*1024*1024)
    with zipfile.ZipFile(apk) as z:
        names = inventory(z, expanded_limit=256*1024*1024, member_limit=128*1024*1024,
                          count_limit=20000, allow_directories=True)
        require({'AndroidManifest.xml', 'classes.dex', 'resources.arsc'} <= names.keys(), 'APK core members missing')
        require({n.removeprefix('META-INF/xposed/') for n in names if n.startswith('META-INF/xposed/')} == CORE_FILES, 'APK scope roster changed')
        for n in CORE_FILES:
            require(z.read('META-INF/xposed/'+n) == (root/XPOSED/n).read_bytes(), 'APK Xposed metadata differs')
        rows = manifest(z.read('AndroidManifest.xml'))
        def one(tag):
            found = [v for k,v in rows if k==tag]
            require(len(found)==1, 'ambiguous APK '+tag)
            return found[0]
        meta, sdk, app = one('manifest'), one('uses-sdk'), one('application')
        build = (root/'app/build.gradle.kts').read_text()
        version = re.findall(r'^\s*versionName\s*=\s*"([^"\n]+)"\s*$', build, re.MULTILINE)
        code = re.findall(r'^\s*versionCode\s*=\s*(\d+)\s*$', build, re.MULTILINE)
        require(len(version)==len(code)==1 and meta.get('package')==CORE and meta.get('versionName')==version[0] and str(meta.get('versionCode'))==code[0], 'APK package/version mismatch')
        require(sdk.get('minSdkVersion')==26 and sdk.get('targetSdkVersion')==36, 'APK SDK mismatch')
        require(app.get('allowBackup')==0 and app.get('usesCleartextTraffic')==0, 'APK backup/cleartext boundary changed')
        declared = {v.get('name') for k,v in rows if k in ('uses-permission','uses-permission-sdk-23')}
        # Dependencies may add narrowly reviewed, non-exporting platform permissions.
        require(PERMISSIONS == declared, 'APK permission boundary changed')
        exported = {v.get('name') for k,v in rows if k in ('activity','activity-alias','service','receiver','provider') and v.get('exported') in (1, 0xffffffff)}
        expected = {CORE+'.settings.'+n for n in ('MainActivity','TermuxReviewActivity','TransferJob','DiagnosticsProvider')}
        expected.add('io.github.libxposed.service.GuardedXposedProvider')
        # AndroidX ProfileInstaller's receiver is protected by DUMP.
        for tag, v in rows:
            if tag=='receiver' and v.get('name')=='androidx.profileinstaller.ProfileInstallReceiver' and v.get('permission')=='android.permission.DUMP':
                exported.discard(v['name'])
        require(exported==expected, 'APK exported component roster changed')
        job = [v for k,v in rows if k=='service' and v.get('name')==CORE+'.settings.TransferJob']
        require(len(job)==1 and job[0].get('permission')=='android.permission.BIND_JOB_SERVICE', 'APK transfer service permission missing')
        provider = [v for k,v in rows if k=='provider' and v.get('name')==CORE+'.settings.DiagnosticsProvider']
        require(len(provider)==1 and provider[0].get('authorities')==CORE+'.diagnostics' and provider[0].get('grantUriPermissions',0)==0, 'APK diagnostic authority changed')
        binder = [v for k,v in rows if k=='provider' and v.get('name')=='io.github.libxposed.service.GuardedXposedProvider']
        require(len(binder)==1 and binder[0].get('authorities')==CORE+'.XposedService' and binder[0].get('grantUriPermissions',0)==0, 'framework binder provider authority changed')
        return {'package':CORE,'version_name':version[0],'version_code':int(code[0]),'min_sdk':26,'target_sdk':36,
                'debuggable':app.get('debuggable',0)!=0,'sha256':digest(apk),'scope':'exact-core-archive'}


def signature(apksigner, apk):
    require(apksigner.is_file() and not apksigner.is_symlink() and os.access(apksigner, os.X_OK),'SDK apksigner unavailable')
    result = subprocess.run([str(apksigner.resolve()),'verify','--verbose','--print-certs',str(apk.resolve())],
                            capture_output=True,text=True,timeout=90,check=False)
    require(result.returncode==0,'APK signature verification refused')
    lines = result.stdout.splitlines()
    signers = [m[1].lower() for line in lines if (m:=re.fullmatch(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})',line))]
    schemes = [m[1] for line in lines if (m:=re.fullmatch(r'Verified using v([23]) scheme \([^)]*\): true',line))]
    require(len(signers)==1 and bool(schemes),'APK must have one current signer and v2/v3 signature')
    return {'signer_sha256':signers[0], 'verified_schemes':sorted(set(schemes)), 'trust':'SIGNER_IDENTITY_OBSERVED'}


def collect(root, apk, apksigner):
    before=core_structure(root,apk)
    sig=signature(apksigner,apk)
    require(digest(apk)==before['sha256'],'APK changed during verification')
    require(before['debuggable'],'expected hosted debug candidate')
    return {'schema_version':1,'identity':qa.source_identity(root),'core':before,'signature':sig,
            'device_qualified':False,'release_qualified':False,'release_authorized':False}


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--apk',type=Path,required=True)
    p.add_argument('--apksigner',type=Path,required=True)
    p.add_argument('--out',type=Path,required=True)
    a=p.parse_args()
    result=collect(qa.ROOT,a.apk,a.apksigner)
    with a.out.open('x',encoding='utf-8') as f:
        json.dump(result,f,indent=2,sort_keys=True);f.write('\n')
    print('Debug candidate identity and signature verified; no device or release qualification.')


if __name__=='__main__':
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError, IndexError, subprocess.SubprocessError, zipfile.BadZipFile) as e:
        print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
