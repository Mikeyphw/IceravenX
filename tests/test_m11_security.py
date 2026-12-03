import json
import stat
import tempfile
import unittest
import warnings
import zipfile
from pathlib import Path
from unittest.mock import patch

from tools import acceptance, qa, release_candidate
from tools.archive_security import inventory
from tools.verify_signed_xpi import verify

ROOT=Path(__file__).resolve().parents[1]


class ReleaseSecurity(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup);self.d=Path(self.temp.name)

    def archive(self, name, rows):
        p=self.d/name
        with warnings.catch_warnings():
            warnings.simplefilter('ignore', UserWarning)
            with zipfile.ZipFile(p,'w',compression=zipfile.ZIP_DEFLATED) as z:
                for key,body in rows:z.writestr(key,body)
        return p

    def roster(self,p,**kwargs):
        with zipfile.ZipFile(p) as z:return set(inventory(z,expanded_limit=128,member_limit=64,count_limit=16,**kwargs))

    def test_safe_archive(self):
        self.assertEqual(self.roster(self.archive('a.zip',[('build/a.js',b'x'),('manifest.json',b'{}')])),{'build/a.js','manifest.json'})

    def test_unsafe_paths_and_collisions(self):
        for i,names in enumerate([['../evil'],['/absolute'],['a//b'],['a/./b'],['a\\b'],['a:b'],['x','X'],['x','x'],['x','x/y'],['a.'],['a '],['a\n']]):
            with self.subTest(names=names),self.assertRaises(ValueError):self.roster(self.archive(f'x{i}.zip',[(n,b'x') for n in names]))

    def test_symlink_and_directory_refused(self):
        link=zipfile.ZipInfo('link');link.create_system=3;link.external_attr=(stat.S_IFLNK|0o777)<<16
        for i,key in enumerate([link,'folder/']):
            with self.assertRaises(ValueError):self.roster(self.archive(f'link{i}.zip',[(key,b'')]))
        self.assertEqual(self.roster(self.archive('dir.zip',[('folder/',b''),('folder/item',b'ok')]),allow_directories=True),{'folder/item'})

    def test_archive_bounds(self):
        for i,rows in enumerate([[('x',b'x'*65)],[(str(x),b'a'*50) for x in range(3)],[(str(x),b'') for x in range(17)]]):
            with self.assertRaises(ValueError):self.roster(self.archive(f'bound{i}.zip',rows))

    def test_signed_metadata_exact_and_not_trust(self):
        base=[('manifest.json',b'{}'),('build/script.js',b'code')];sig=[('META-INF/'+n,b'not-a-trusted-signature') for n in ('manifest.mf','mozilla.sf','mozilla.rsa')]
        unsigned=self.archive('unsigned.xpi',base)
        signed=self.archive('signed.xpi',base+sig)
        result=verify(unsigned,signed);self.assertEqual(result['signature_trust'],'PENDING_BROWSER_VERIFICATION')
        for i,rows in enumerate([base+sig[:1],base+sig+[('META-INF/evil.js',b'x')],base+sig+[('META-INF/cose.sig',b'x')],[(base[0][0],b'{"evil":true}'),base[1]]+sig]):
            with self.assertRaises(ValueError):verify(unsigned,self.archive(f'bad{i}.xpi',rows))
        cose=[('META-INF/'+n,b'x') for n in ('cose.manifest','cose.sig')]
        self.assertEqual(verify(unsigned,self.archive('cose.xpi',base+sig+cose))['payload_identity'],'PASS')

    def test_unsigned_signature_preseed_refused(self):
        sig=[('META-INF/'+n,b'x') for n in ('manifest.mf','mozilla.sf','mozilla.rsa')]
        u=self.archive('a.xpi',[('manifest.json',b'{}'),sig[0]])
        s=self.archive('b.xpi',[('manifest.json',b'{}')]+sig)
        with self.assertRaises(ValueError):verify(u,s)

    def test_archive_path_alias_refused(self):
        p=self.archive('u.xpi',[('manifest.json',b'{}')]);link=self.d/'link.xpi';link.symlink_to(p)
        with self.assertRaises(ValueError):verify(link,p)

    def test_signature_parser_actual_child_exit_and_digest(self):
        # Executable fixtures exercise the real subprocess/format boundary;
        # these are not Android signature verification evidence.
        fake=self.d/'apksigner';apk=self.d/'candidate.apk';apk.write_bytes(b'fixture')
        def script(lines,rc):
            fake.write_text('#!/bin/sh\nprintf "%s\\n" '+ ' '.join("'"+x+"'" for x in lines)+f'\nexit {rc}\n');fake.chmod(0o700)
        line='Signer #1 certificate SHA-256 digest: '+'a'*64
        scheme='Verified using v2 scheme (APK Signature Scheme v2): true'
        script([line,scheme],0);self.assertEqual(release_candidate.signature(fake,apk)['signer_sha256'],'a'*64)
        for lines,rc in [([line,scheme],1),([line],0),([line,line.replace('#1','#2'),scheme],0)]:
            script(lines,rc)
            with self.assertRaises(ValueError):release_candidate.signature(fake,apk)

    def test_core_apk_scope_and_identity(self):
        # Structural fixture supplies a decoded binary-manifest roster; real
        # apksigner and merged Android manifest remain hosted gates.
        root=ROOT;rows=[('AndroidManifest.xml',b'fixture'),('classes.dex',b'dex'),('resources.arsc',b'table')]
        rows.extend(('META-INF/xposed/'+n,(root/release_candidate.XPOSED/n).read_bytes()) for n in release_candidate.CORE_FILES)
        apk=self.archive('core.apk',rows);c=release_candidate.CORE
        v=[('manifest',{'package':c,'versionName':'0.10.0','versionCode':10}),('uses-sdk',{'minSdkVersion':26,'targetSdkVersion':36}),('application',{'allowBackup':0,'usesCleartextTraffic':0,'debuggable':0xffffffff})]
        v.extend(('uses-permission',{'name':n}) for n in release_candidate.PERMISSIONS)
        v.extend([('activity',{'name':c+'.settings.MainActivity','exported':1}),('activity',{'name':c+'.settings.TermuxReviewActivity','exported':1}),('service',{'name':c+'.settings.TransferJob','exported':1,'permission':'android.permission.BIND_JOB_SERVICE'}),('provider',{'name':c+'.settings.DiagnosticsProvider','exported':1,'authorities':c+'.diagnostics'}),('provider',{'name':'io.github.libxposed.service.GuardedXposedProvider','exported':1,'authorities':c+'.XposedService'})])
        with patch.object(release_candidate,'manifest',return_value=v):self.assertEqual(release_candidate.core_structure(root,apk)['sha256'],release_candidate.digest(apk))
        for extra in [('activity',{'name':'unreviewed','exported':1}),('uses-permission',{'name':'android.permission.QUERY_ALL_PACKAGES'}),('provider',{'name':'io.github.libxposed.service.XposedProvider','exported':1,'authorities':c+'.XposedService'})]:
            with patch.object(release_candidate,'manifest',return_value=v+[extra]),self.assertRaises(ValueError):release_candidate.core_structure(root,apk)
        bad=self.archive('bad.apk',[(n,b'wrong' if n.endswith('scope.list') else b) for n,b in rows])
        with patch.object(release_candidate,'manifest',return_value=v),self.assertRaises(ValueError):release_candidate.core_structure(root,bad)

    def test_termux_fallback_consumes_and_checks_signer(self):
        s=(ROOT/'app/src/main/kotlin/io/github/mikeyphw/iceravenx/settings/TermuxReviewActivity.kt').read_text().split('text="Open original in Iceraven"',1)[1].split('text="Cancel"',1)[0]
        self.assertLess(s.index('own==null||own!=t'),s.index('startActivity('));self.assertIn('TargetProfile.SIGNER',s);self.assertIn('Uri.parse(own.url)',s)

    def test_framework_provider_replaces_unchecked_dependency(self):
        manifest=(ROOT/'app/src/main/AndroidManifest.xml').read_text()
        self.assertIn('android:name="io.github.libxposed.service.XposedProvider" tools:node="remove"',manifest)
        self.assertIn('android:name="io.github.libxposed.service.GuardedXposedProvider" android:authorities="${applicationId}.XposedService"',manifest)
        source=(ROOT/'app/src/main/java/io/github/libxposed/service/GuardedXposedProvider.java').read_text()
        self.assertLess(source.index('uid != 0 && uid != Process.SYSTEM_UID'),source.index('extras.getBinder'))
        self.assertIn('XposedServiceHelper.onBinderReceived(binder)',source)
        self.assertIn('private static final String SEND_BINDER = "SendBinder";',source)
        self.assertIn('!SEND_BINDER.equals(method)',source)
        self.assertNotIn('IXposedService.SEND_BINDER',source)
        self.assertNotIn('import io.github.libxposed.service.IXposedService;',source)

    def test_hosted_candidate_gate_and_no_release(self):
        s=(ROOT/'.github/workflows/iceravenx-ci.yml').read_text();self.assertIn('tools.release_candidate --apk',s);self.assertIn('iceravenx-core-candidate-receipt',s);self.assertIn('needs: [preflight, core, web]',s)
        self.assertEqual({x['milestone'] for x in acceptance.plan(ROOT)['cases']},set(qa.MILESTONES))

    def device_fixture(self):
        root=self.d/'repo';(root/'config/acceptance').mkdir(parents=True);(root/'config/compatibility').mkdir()
        (root/'config/acceptance/m11.json').write_bytes((ROOT/'config/acceptance/m11.json').read_bytes())
        a,b,c=(self.d/n for n in ('target.apk','module.apk','extension.xpi'))
        for p in (a,b,c):p.write_bytes(p.name.encode())
        (root/'config/compatibility/iceraven-2.52.0-arm64.json').write_text(json.dumps({'apk_sha256':acceptance.sha(a)}))
        d=self.d/'evidence';d.mkdir();(d/'observed.txt').write_text('test fixture, not device evidence')
        args={'source_sha': 'a'*40,'source_tree': 'b'*40,'target_apk': a,'core_apk': b,'xpi': c}
        ids={'source_sha': args['source_sha'],'source_tree': args['source_tree'],'target_apk_sha256': acceptance.sha(a),'core_apk_sha256': acceptance.sha(b),'xpi_sha256': acceptance.sha(c)}
        report={'schema_version': 1,'identity': ids,'device': {'sdk': 36,'abi': 'arm64-v8a','lsposed_version': '2.2'},'cases': [],'performance': {}}
        return root,d,args,report

    def test_device_incomplete_not_pass(self):
        r,d,a,doc=self.device_fixture();result=acceptance.evaluate(r,doc,d,**a);self.assertEqual(result['record_status'],'PENDING');self.assertFalse(result['device_qualified']);self.assertFalse(result['release_authorized'])

    def test_complete_report_still_requires_independent_review(self):
        r,d,a,doc=self.device_fixture();pin=acceptance.sha(d/'observed.txt');doc['cases']=[{'id': x['id'],'outcome': 'PASS','file': 'observed.txt','sha256': pin} for x in acceptance.plan(r)['cases']]
        doc['performance']={n:{'stock': [1,2,3,4,5],'combined': [2,3,4,5,6]} for n in acceptance.plan(r)['performance_metrics']}
        result=acceptance.evaluate(r,doc,d,**a);self.assertEqual(result['record_status'],'COMPLETE_REQUIRES_INDEPENDENT_REVIEW');self.assertFalse(result['release_qualified']);self.assertFalse(result['device_qualified'])
        doc['cases'][0]['outcome']='FAIL';self.assertEqual(acceptance.evaluate(r,doc,d,**a)['record_status'],'FAILED')

    def test_device_refuses_drift_and_unsafe_evidence(self):
        r,d,a,doc=self.device_fixture();pin=acceptance.sha(d/'observed.txt');doc['cases']=[{'id': 'exact_target','outcome': 'PASS','file': '../observed.txt','sha256': pin}]
        with self.assertRaises(ValueError):acceptance.evaluate(r,doc,d,**a)
        doc['cases'][0]['file']='observed.txt';doc['cases'][0]['sha256']='0'*64
        with self.assertRaises(ValueError):acceptance.evaluate(r,doc,d,**a)
        doc['cases']=[];doc['identity']['source_sha']='c'*40
        with self.assertRaises(ValueError):acceptance.evaluate(r,doc,d,**a)

    def test_device_report_performance_and_json_refusal(self):
        r,d,a,doc=self.device_fixture();doc['cases']=[{'id': 'performance','outcome': 'PASS','file': 'observed.txt','sha256': acceptance.sha(d/'observed.txt')}]
        with self.assertRaises(ValueError):acceptance.evaluate(r,doc,d,**a)
        p=self.d/'bad.json';p.write_text('{"identity":1,"identity":2}')
        with self.assertRaises(ValueError):acceptance.read(p)
        p.write_text('{"value":NaN}')
        with self.assertRaises(ValueError):acceptance.read(p)
