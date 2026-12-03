"""Static API admission from the supplied APK's exact GeckoView archive.
This is not a browser/device test or evidence of an installed native message delegate.
"""
import argparse
import hashlib
import io
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
P='chrome/toolkit/content/extensions/'
G='chrome/geckoview/content/'
MEMBERS=[P+'schemas/'+n+'.json' for n in ('manifest','extension_types','runtime','storage','permissions','web_navigation','downloads','browser_action')]+[G+'schemas/tabs.json',G+'ext-android.json',G+'ext-downloads.js',G+'ext-tabs.js',P+'ext-toolkit.json','modules/GeckoViewWebExtension.sys.mjs','modules/AppConstants.sys.mjs']
def require(condition,message):
    if not condition: raise ValueError(message)
def inspect(apk):
    profile=json.loads((ROOT/'config/compatibility/iceraven-2.52.0-arm64.json').read_text())
    with apk.open('rb') as f: digest=hashlib.file_digest(f,'sha256').hexdigest()
    require(digest==profile['apk_sha256'],'Unadmitted APK digest')
    with zipfile.ZipFile(apk) as outer:
        raw=outer.read('assets/omni.ja')
        with zipfile.ZipFile(io.BytesIO(raw)) as omni:
            data={name:omni.read(name) for name in MEMBERS}
        manifests={n:json.loads(outer.read(n)) for n in outer.namelist() if re.fullmatch(r'assets/extensions/[^/]+/manifest.json',n)}
    text={k:v.decode() for k,v in data.items()}
    def has(name,*terms):
        require(all(term in text[name] for term in terms),'API evidence absent: '+name)
    has('modules/AppConstants.sys.mjs','MOZ_APP_VERSION: "159.0"')
    has(G+'schemas/tabs.json','"name": "query"','"name": "get"','"name": "onUpdated"','"name": "executeScript"','"max_manifest_version": 2','"incognito"')
    has(P+'schemas/extension_types.json','"frameId"','"matchAboutBlank"','"code"','"runAt"')
    has(P+'schemas/web_navigation.json','"name": "getAllFrames"','"frameId"','"documentId"')
    has(P+'schemas/permissions.json','"name": "request"','"name": "contains"','"name": "remove"','"name": "getAll"','"name": "onRemoved"')
    has(P+'schemas/storage.json','"name": "onChanged"')
    has(P+'schemas/runtime.json','"name": "sendMessage"','"name": "onMessage"','"name": "sendNativeMessage"')
    has(P+'schemas/manifest.json','"not_allowed"','"data_collection_permissions"')
    has(G+'ext-downloads.js','GeckoView:WebExtension:Download','download(options)','throw new ExtensionError("Not implemented")')
    has('modules/GeckoViewWebExtension.sys.mjs','GeckoView:WebExtension:Message','this.nativeApp','extensionId: this.sender.id','nativeMessagingFromContent')
    builtin=sorted(v.get('browser_specific_settings',{}).get('gecko',{}).get('id','') for v in manifests.values())
    require('iceravenx-web@mikeyphw.github.io' not in builtin,'unexpected bundled ICX identity')
    return {'schema_version':1,'apk_sha256':digest,'gecko_version':'159.0','omni_sha256':hashlib.sha256(raw).hexdigest(),'members':{k:hashlib.sha256(v).hexdigest() for k,v in sorted(data.items())},'built_in_ids':builtin,'manifest_version':2,'bridge':'EMBEDDER_DELEGATE_UNVERIFIED','api_status':{'tabs.query':'SCHEMA','tabs.get':'SCHEMA','tabs.onUpdated':'SCHEMA','storage.onChanged':'SCHEMA','permissions.onRemoved':'SCHEMA_OPTIONAL','tabs.executeScript':'MV2_SCHEMA','webNavigation.getAllFrames':'SCHEMA_OPTIONAL','permissions':'SCHEMA_OPTIONAL','runtime.messaging':'SCHEMA','storage.local':'SCHEMA','downloads.download':'EMBEDDER_DELEGATE_REQUIRED','downloads.pause_resume_cancel_search':'UNIMPLEMENTED_IN_ANDROID_ADAPTER','nativeMessaging':'EMBEDDER_DELEGATE_REQUIRED'},'scope':'static-only'}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('apk',type=Path);p.add_argument('--emit',action='store_true');a=p.parse_args()
    try:
        observed=inspect(a.apk)
        if not a.emit: require(observed==json.loads((ROOT/'config/compatibility/web-api-iceraven-2.52.0.json').read_text()),'API profile drift')
        print(json.dumps(observed,indent=2,sort_keys=True))
    except (ValueError,KeyError,OSError,zipfile.BadZipFile) as e:print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
