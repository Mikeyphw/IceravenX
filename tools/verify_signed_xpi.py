"""Check payload identity of an AMO-returned XPI, not a cryptographic trust verdict."""
import argparse, hashlib, json, zipfile
from pathlib import Path

def verify(unsigned,signed):
    with zipfile.ZipFile(unsigned) as a,zipfile.ZipFile(signed) as b:
        def inventory(z):
            names=[i.filename for i in z.infolist() if not i.is_dir()]
            if len(names)!=len(set(names)) or any(n.startswith('/') or '\\' in n or '..' in Path(n).parts for n in names) or sum(i.file_size for i in z.infolist())>16*1024*1024:raise ValueError('Invalid archive inventory')
            if z.testzip() is not None:raise ValueError('Invalid CRC')
            return set(names)
        orig=inventory(a);now=inventory(b);metadata=now-orig
        if not orig<=now or not metadata or any(not n.startswith('META-INF/') for n in metadata):raise ValueError('Unexpected signed payload roster')
        if not any(n.lower().endswith(('.rsa','.sig')) for n in metadata):raise ValueError('No signature member')
        for n in orig:
            if a.read(n)!=b.read(n):raise ValueError('Signed payload differs: '+n)
    return {'unsigned_sha256':hashlib.sha256(unsigned.read_bytes()).hexdigest(),'signed_sha256':hashlib.sha256(signed.read_bytes()).hexdigest(),'payload_identity':'PASS','signature_trust':'PENDING_BROWSER_VERIFICATION'}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('unsigned',type=Path);p.add_argument('signed',type=Path);a=p.parse_args();print(json.dumps(verify(a.unsigned,a.signed),sort_keys=True))
