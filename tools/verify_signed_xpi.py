"""Compare AMO-returned payload bytes; this never establishes signing trust."""
import argparse
import hashlib
import json
import sys
import zipfile
from pathlib import Path

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from tools.archive_security import inventory, regular_archive

# Mozilla JAR signatures and the optional paired COSE signature members.
_JAR = {'META-INF/manifest.mf', 'META-INF/mozilla.sf', 'META-INF/mozilla.rsa'}
_COSE = {'META-INF/cose.manifest', 'META-INF/cose.sig'}


def verify(unsigned, signed):
    for path in (unsigned, signed):
        regular_archive(path, 8 * 1024 * 1024)
    with zipfile.ZipFile(unsigned) as a, zipfile.ZipFile(signed) as b:
        def members(z):
            return set(inventory(z, expanded_limit=16*1024*1024, member_limit=8*1024*1024, count_limit=512))
        orig, now = members(a), members(b)
        metadata = now - orig
        if (not orig <= now or 'manifest.json' not in orig
                or any(n.casefold().startswith('meta-inf/') for n in orig)
                or metadata not in (_JAR, _JAR | _COSE)
                or any(not b.getinfo(n).file_size for n in metadata)):
            raise ValueError('unexpected signed payload or incomplete signature roster')
        for n in orig:
            if a.read(n) != b.read(n):
                raise ValueError('signed payload differs: ' + n)
    return {'unsigned_sha256': hashlib.sha256(unsigned.read_bytes()).hexdigest(),
            'signed_sha256': hashlib.sha256(signed.read_bytes()).hexdigest(),
            'payload_identity': 'PASS', 'signature_trust': 'PENDING_BROWSER_VERIFICATION'}


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('unsigned', type=Path)
    p.add_argument('signed', type=Path)
    a = p.parse_args()
    print(json.dumps(verify(a.unsigned, a.signed), sort_keys=True))
