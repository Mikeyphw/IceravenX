import hashlib
import json
import re
import struct
import sys
import zipfile
from pathlib import Path

u16=lambda b,o:struct.unpack_from('<H',b,o)[0]
u32=lambda b,o:struct.unpack_from('<I',b,o)[0]
def leb(b,o):
 r=0
 for i in range(5):
  n=b[o];o+=1;r|=(n&127)<<(7*i)
  if n<128:return r,o
 raise ValueError('uleb overflow')
def manifest(b,with_depth=False):
 o=8;strings=[];els=[];depth=0
 while o<len(b):
  typ,hs,size=struct.unpack_from('<HHI',b,o)
  if not (size>=hs>=8 and o+size<=len(b)): raise ValueError("invalid AXML chunk")
  if typ==1:
   n=u32(b,o+8);flags=u32(b,o+16);start=u32(b,o+20)
   for i in range(n):
    p=o+start+u32(b,o+hs+4*i)
    if flags&256:
     def length(p):
      c=b[p];return (((c&127)<<8)|b[p+1],p+2) if c&128 else (c,p+1)
     _,p=length(p);nbytes,p=length(p);strings.append(b[p:p+nbytes].decode('utf8',errors='replace'))
    else:
     nchar=u16(b,p);p+=2
     if nchar&32768:nchar=((nchar&32767)<<16)|u16(b,p);p+=2
     strings.append(b[p:p+nchar*2].decode('utf-16le'))
  elif typ==0x102:
   p=o+16;name=strings[u32(b,p+4)];aoff,asz,an=struct.unpack_from('<HHH',b,p+8);at={}
   for i in range(an):
    q=p+aoff+i*asz;_ns,key,raw=struct.unpack_from('<III',b,q);vtype=b[q+15];value=u32(b,q+16)
    at[strings[key]]=strings[raw] if raw!=0xffffffff else strings[value] if vtype==3 else value
   els.append((name,at,depth) if with_depth else (name,at));depth+=1
  elif typ==0x103:
   depth-=1
  o+=size
 return els
class Dex:
 def __init__(self,b):
  self.b=b
  if not b.startswith(b'dex\n') or len(b)<112 or u32(b,32)!=len(b): raise ValueError('invalid DEX header')
  ns,so,nt,to,np,po,nf,fo,nm,mo,nc,co=struct.unpack_from('<12I',b,56)
  self.strings=[]
  for i in range(ns):
   q=u32(b,so+i*4);_,q=leb(b,q);self.strings.append(b[q:b.index(b'\0',q)].decode('utf8',errors='replace'))
  self.types=[self.strings[u32(b,to+4*i)] for i in range(nt)];self.protos=[]
  for i in range(np):
   _,r,p=struct.unpack_from('<III',b,po+12*i);self.protos.append((''.join(self.types[u16(b,p+4+2*j)] for j in range(u32(b,p))) if p else '',self.types[r]))
  self.fields=[]
  for i in range(nf):
   c,t,n=struct.unpack_from('<HHI',b,fo+8*i);self.fields.append((self.types[c],self.strings[n],self.types[t]))
  self.methods=[]
  for i in range(nm):
   c,p,n=struct.unpack_from('<HHI',b,mo+8*i);args,ret=self.protos[p];self.methods.append((self.types[c],self.strings[n],args,ret))
  self.classes={}
  for i in range(nc):
   c,_flags,sup,_inter,src,_ann,data,_val=struct.unpack_from('<8I',b,co+i*32);name=self.types[c];methods=[];fields=[]
   if data:
    p=data;counts=[]
    for j in range(4):n,p=leb(b,p);counts.append(n)
    for n in counts[:2]:
     idx=0
     for j in range(n):
      delta,p=leb(b,p);idx+=delta;access,p=leb(b,p);f=self.fields[idx]
      if f[0]!=name: raise ValueError('DEX field owner mismatch')
      fields.append({'name':f[1],'type':f[2],'flags':access})
    for n in counts[2:]:
     idx=0
     for j in range(n):
      delta,p=leb(b,p);idx+=delta;access,p=leb(b,p);code,p=leb(b,p);m=self.methods[idx];
      if m[0]!=name: raise ValueError("DEX owner mismatch")
      methods.append({'name':m[1],'descriptor':'('+m[2]+')'+m[3],'flags':access,'code_offset':code})
   self.classes[name]={'super':self.types[sup] if sup!=0xffffffff else None,'source':self.strings[src] if src!=0xffffffff else None,'methods':methods,'fields':fields}

def verify(apk, profile):
    with apk.open('rb') as f:
        digest=hashlib.file_digest(f,'sha256').hexdigest()
    if digest!=profile['apk_sha256']: raise ValueError('APK digest is not the admitted supplied binary')
    with zipfile.ZipFile(apk) as z:
        if z.testzip() is not None: raise ValueError('APK member CRC mismatch')
        m=manifest(z.read('AndroidManifest.xml'))[0][1]
        if (m.get('package'),m.get('versionName'),m.get('versionCode'))!=(profile['package'],profile['version_name'],profile['version_code']): raise ValueError('manifest identity mismatch')
        revision=re.search(r'revision: "([0-9a-f]+)"',z.read('META-INF/version-control-info.textproto').decode())
        if not revision or revision[1]!=profile['source_revision']: raise ValueError('embedded source mismatch')
        if {n for n in z.namelist() if re.fullmatch(r'classes\d*\.dex',n)}!=set(profile['dex']): raise ValueError('DEX inventory mismatch')
        anchor=profile.get('native_settings_anchor')
        if anchor:
            table=z.read('resources.arsc');xml=z.read(anchor['xml'])
            if hashlib.sha256(table).hexdigest()!=anchor['resource_table_sha256'] or hashlib.sha256(xml).hexdigest()!=anchor['xml_sha256']:
                raise ValueError('native settings resource bytes differ')
            # Exact key ID and parent category from the admitted binary XML, not localized title text.
            parents=[];matches=0
            for tag,attrs,depth in manifest(xml,with_depth=True):
                parents=parents[:depth]
                if attrs.get('key')==anchor['key_resource_id']:
                    if (depth!=2 or len(parents)!=2 or parents[0][0]!='androidx.preference.PreferenceScreen'
                        or parents[1] != ('androidx.preference.PreferenceCategory',anchor['general_title_resource_id'])):
                        raise ValueError('native settings anchor is outside General')
                    matches+=1
                parents.append((tag,attrs.get('title')))
            if matches!=1: raise ValueError('native settings anchor missing or ambiguous')
        for name,expected in profile['dex'].items():
            b=z.read(name);d=Dex(b)
            if hashlib.sha256(b).hexdigest()!=expected['sha256'] or len(d.classes)!=expected['classes']: raise ValueError('DEX digest/class roster mismatch')
            for row in profile['active_methods']+profile['app_links_candidates']+profile.get('app_links_accessors',[])+profile.get('b03_accessors',[])+profile.get('workspace_accessors',[])+profile.get('appearance_methods',[])+profile.get('extension_methods',[])+profile.get('media_methods',[])+profile.get('gecko_methods',[])+profile.get('native_settings_methods',[])+profile.get('media_menu_methods',[]):
                if row['dex']!=name: continue
                owner,method=row['descriptor'].split('->',1)
                matches=[m for m in d.classes.get(owner,{}).get('methods',[]) if m['name']+m['descriptor']==method and m['flags']==row['flags'] and m['code_offset']==row['code_offset']]
                if len(matches)!=1 or ((row in profile['active_methods'] or row['descriptor'] in profile.get('appearance_active_methods',[])+profile.get('extension_active_methods',[])+profile.get('media_active_methods',[])+profile.get('native_settings_active_methods',[])+profile.get('media_menu_active_methods',[])) and row['code_offset']==0): raise ValueError('exact method missing: '+row['descriptor'])
            for row in profile.get('app_links_fields',[])+profile.get('b03_fields',[])+profile.get('workspace_fields',[])+profile.get('appearance_fields',[])+profile.get('extension_fields',[])+profile.get('media_fields',[])+profile.get('gecko_fields',[])+profile.get('native_settings_fields',[])+profile.get('media_menu_fields',[]):
                if row['dex']!=name: continue
                owner,field=row['descriptor'].split('->',1)
                matches=[f for f in d.classes.get(owner,{}).get('fields',[]) if f['name']+':'+f['type']==field and f['flags']==row['flags']]
                if len(matches)!=1: raise ValueError('exact field missing: '+row['descriptor'])
    return {'apk_sha256':digest,'package':m['package'],'classes':sum(x['classes'] for x in profile['dex'].values()),'active_methods':len(profile['active_methods']),'candidate_methods':len(profile['app_links_candidates']),'appearance_active_methods':len(profile.get('appearance_active_methods',[])),'appearance_accessors':len(profile.get('appearance_methods',[]))-len(profile.get('appearance_active_methods',[])),'appearance_fields':len(profile.get('appearance_fields',[])),'extension_active_methods':len(profile.get('extension_active_methods',[])),'extension_accessors':len(profile.get('extension_methods',[]))-len(profile.get('extension_active_methods',[])),'extension_fields':len(profile.get('extension_fields',[])),'media_active_methods':len(profile.get('media_active_methods',[])),'media_accessors':len(profile.get('media_methods',[]))-len(profile.get('media_active_methods',[])),'media_fields':len(profile.get('media_fields',[])),'gecko_methods':len(profile.get('gecko_methods',[])),'gecko_fields':len(profile.get('gecko_fields',[])),'native_settings_anchor':bool(profile.get('native_settings_anchor')),'native_settings_methods':len(profile.get('native_settings_methods',[])),'native_settings_fields':len(profile.get('native_settings_fields',[])),'native_settings_active_methods':len(profile.get('native_settings_active_methods',[])),'media_menu_methods':len(profile.get('media_menu_methods',[])),'media_menu_fields':len(profile.get('media_menu_fields',[])),'media_menu_active_methods':len(profile.get('media_menu_active_methods',[])),'scope':'static-only'}

if __name__=='__main__':
    import argparse
    parser=argparse.ArgumentParser(description='Verify an exact locally supplied Iceraven APK against the static profile')
    parser.add_argument('apk',type=Path)
    args=parser.parse_args()
    try:
        profile=json.loads((Path(__file__).resolve().parents[1]/'config/compatibility/iceraven-2.52.0-arm64.json').read_text())
        print(json.dumps(verify(args.apk,profile),sort_keys=True))
    except (ValueError,OSError,KeyError,IndexError,struct.error,zipfile.BadZipFile) as e:
        print('REFUSED: '+str(e),file=sys.stderr);sys.exit(1)
