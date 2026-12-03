import os
import stat
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch
from xml.etree import ElementTree as ET

from tools import gradle_hosted, inspect_apk, jvm_evidence, qa


class FoundationProfileTests(unittest.TestCase):
    def setUp(self):
        self.profile=qa.read_json(qa.ROOT/'config/compatibility/iceraven-2.52.0-arm64.json')
    def test_exact_artifact_different_from_upstream(self):
        self.assertNotEqual(self.profile['apk_sha256'],self.profile['upstream_release_apk_sha256'])
        self.assertEqual(self.profile['qualification'],'SUPPLIED_APK_STATIC_INSPECTION_ONLY')
    def test_actual_dex_class_count(self): self.assertEqual(sum(x['classes'] for x in self.profile['dex'].values()),40755)
    def test_exact_active_hook_roster(self):
        kotlin=(qa.ROOT/'app/src/main/kotlin/io/github/mikeyphw/iceravenx/foundation/Compatibility.kt').read_text()
        for row in self.profile['active_methods']:
            self.assertIn('"'+row['descriptor'].replace('$','\\$')+'"',kotlin);self.assertGreater(row['code_offset'],0)
        for value in ('apk_sha256','signer_sha256','source_revision','package','version_name'): self.assertIn(self.profile[value],kotlin)
    def test_scope_only_target(self):
        p=qa.ROOT/'app/src/main/resources/META-INF/xposed/scope.list'; self.assertEqual(p.read_text().splitlines(),[self.profile['package']])
    def test_invalid_dex_header(self):
        with self.assertRaises(ValueError): inspect_apk.Dex(b'dex\n038\x00')
    def test_wrong_apk_refused_before_parse(self):
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/'fake.apk';p.write_bytes(b'not APK')
            with self.assertRaisesRegex(ValueError,'APK digest'):inspect_apk.verify(p,self.profile)
    def test_no_tasker_or_privacy_feature(self):
        c=(qa.ROOT/'app/src/main/kotlin/io/github/mikeyphw/iceravenx/foundation/Config.kt').read_text();self.assertNotIn('TASKER(',c);self.assertNotIn('PRIVACY(',c)

class HostedGradleTests(unittest.TestCase):
    def test_local_refusal(self):
        with patch.dict(os.environ,{'GITHUB_ACTIONS':'false','CI':'false'}), self.assertRaisesRegex(gradle_hosted.Refused,'hosted CI only'):
            gradle_hosted.run([':app:assembleDebug'])
    def archive(self,root,entries):
        p=root/'fake.zip'
        with zipfile.ZipFile(p,'w') as z:
            for name,mode,data in entries:
                i=zipfile.ZipInfo(name);i.create_system=3;i.external_attr=mode<<16;z.writestr(i,data)
        return p
    def test_safe_archive_preserves_exec(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);p=self.archive(root,[('gradle-test/bin/gradle',stat.S_IFREG|0o755,b'fixture')]);binary=gradle_hosted.check_zip(p,root/'dest','test');self.assertTrue(os.access(binary,os.X_OK));self.assertEqual(binary.read_bytes(),b'fixture')
    def test_archive_traversal_refused(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);p=self.archive(root,[('gradle-test/../escape',stat.S_IFREG|0o644,b'x')]);
            with self.assertRaises(gradle_hosted.Refused):gradle_hosted.check_zip(p,root/'dest','test')
            self.assertFalse((root/'escape').exists())
    def test_archive_symlink_refused(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);p=self.archive(root,[('gradle-test/bin/gradle',stat.S_IFLNK|0o777,b'/bin/sh')]);
            with self.assertRaises(gradle_hosted.Refused):gradle_hosted.check_zip(p,root/'dest','test')
    def test_archive_non_executable_refused(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);p=self.archive(root,[('gradle-test/bin/gradle',stat.S_IFREG|0o644,b'x')]);
            with self.assertRaises(gradle_hosted.Refused):gradle_hosted.check_zip(p,root/'dest','test')

class JVMReceiptTests(unittest.TestCase):
    # Synthetic XML is solely an adversarial verifier fixture; never a hosted acceptance receipt.
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup);self.root=Path(self.temp.name)
        self.names=jvm_evidence.roster(qa.ROOT);self.xml=self.root/'TEST-fixture.xml';self.identity={'repository':'fixture','source_sha':'fixture','run_id':1,'run_attempt':1}
    def generate(self,names=None, failure=False, classname=None):
        names=self.names if names is None else names
        suite=ET.Element('testsuite',tests=str(len(names)),failures='0',errors='0',skipped='0')
        for name in names:
            case=ET.SubElement(suite,'testcase',name='verify['+name+']',classname=classname or jvm_evidence.TEST_CLASS)
            if failure:ET.SubElement(case,'failure')
        self.xml.write_bytes(ET.tostring(suite))
    def test_complete_roster(self):
        self.generate();self.assertEqual(jvm_evidence.inspect_xml(qa.ROOT,[self.xml])['test_count'],len(self.names))
    def test_missing_case(self):
        self.generate(self.names[:-1]);self.assertRaises(qa.GateError,jvm_evidence.inspect_xml,qa.ROOT,[self.xml])
    def test_duplicate_case(self):
        self.generate(self.names+[self.names[0]]);self.assertRaises(qa.GateError,jvm_evidence.inspect_xml,qa.ROOT,[self.xml])
    def test_failed_case(self):
        self.generate(failure=True);self.assertRaises(qa.GateError,jvm_evidence.inspect_xml,qa.ROOT,[self.xml])
    def test_wrong_class(self):
        self.generate(classname='fake');self.assertRaises(qa.GateError,jvm_evidence.inspect_xml,qa.ROOT,[self.xml])
    def test_entity_refused(self):
        self.xml.write_text('<!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><testsuite/>');self.assertRaises(qa.GateError,jvm_evidence.inspect_xml,qa.ROOT,[self.xml])
    def test_receipt_source_binding_and_tamper(self):
        self.generate();out=self.root/'evidence';jvm_evidence.collect(qa.ROOT,self.root,out,self.identity)
        self.assertEqual(jvm_evidence.verify(qa.ROOT,out,self.identity)['test_count'],len(self.names))
        self.assertRaises(qa.GateError,jvm_evidence.verify,qa.ROOT,out,dict(self.identity,run_id=2))
        p=out/self.xml.name;p.write_bytes(p.read_bytes()+b'\n');self.assertRaises(qa.GateError,jvm_evidence.verify,qa.ROOT,out,self.identity)

    def test_unexpected_evidence_file(self):
        self.generate();out=self.root/'evidence';jvm_evidence.collect(qa.ROOT,self.root,out,self.identity)
        (out/'unexpected.txt').write_text('unreviewed')
        self.assertRaises(qa.GateError,jvm_evidence.verify,qa.ROOT,out,self.identity)
    def test_receipt_symlink_refused(self):
        self.generate();out=self.root/'evidence';jvm_evidence.collect(qa.ROOT,self.root,out,self.identity)
        p=out/'receipt.json';other=self.root/'original.json';p.rename(other);p.symlink_to(other)
        self.assertRaises(qa.GateError,jvm_evidence.verify,qa.ROOT,out,self.identity)
