import tempfile
import unittest
import zipfile
from pathlib import Path

from tools import qa, web_evidence
from tools.verify_signed_xpi import verify as verify_signed


class WebContractTests(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT; self.ext=self.root/'extension'; self.tmp=tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup); self.d=Path(self.tmp.name)
        self.manifest=qa.read_json(self.ext/'manifest.json');self.roster=web_evidence.roster(self.root)
    def test_manifest_minimum_permissions(self):
        self.assertEqual(self.manifest['manifest_version'],2);self.assertEqual(self.manifest['incognito'],'not_allowed');self.assertEqual(self.manifest['permissions'],['activeTab','storage']);self.assertNotIn('nativeMessaging',self.manifest['optional_permissions']);self.assertNotIn('content_scripts',self.manifest)
    def test_api_profile_exact(self):
        d=qa.read_json(self.root/'config/compatibility/web-api-iceraven-2.52.0.json');p=qa.read_json(self.root/'config/compatibility/iceraven-2.52.0-arm64.json');self.assertEqual(d['apk_sha256'],p['apk_sha256']);self.assertEqual(d['gecko_version'],'159.0');self.assertEqual(d['bridge'],'EMBEDDER_DELEGATE_UNVERIFIED');self.assertEqual(d['scope'],'static-only');self.assertEqual(self.manifest['browser_specific_settings']['gecko']['strict_min_version'],d['gecko_version'])
    def test_real_ci24_admission(self):
        qa.check_ci24_scope(self.root);s=(self.root/'.github/workflows/iceravenx-ci24.yml').read_text();self.assertIn('needs: [preflight, regression, jvm, web]',s);self.assertIn('tools.web_evidence',s);self.assertIn('WEB_RESULT',s)
    def test_locked_compiler(self):
        p=qa.read_json(self.ext/'package.json');lock=qa.read_json(self.ext/'package-lock.json');self.assertEqual(p['devDependencies']['typescript'],lock['packages']['node_modules/typescript']['version']);self.assertTrue(lock['packages']['node_modules/typescript']['integrity'].startswith('sha512-'))
    def test_native_handoff_not_ipc(self):
        s=(self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx/settings/B03SettingsScreen.kt').read_text();self.assertIn('readWebHandoff(ctx,WebHandoffKind.BATCH)',s);self.assertIn('readWebHandoff(ctx,WebHandoffKind.ROUTE)',s);self.assertIn('RoutingPresentation.batch(lines,directory,max,wifi,delay)',s);self.assertIn('BatchTransferRequest.create(urls,directory',(self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx/foundation/RoutingPresentation.kt').read_text());self.assertIn('NavigationPolicy.decide(profile,NavigationRequest(simUrl',s);self.assertIn('clip.getItemAt(0).text',s)
    def test_signing_not_automatic(self):
        s=(self.root/'.github/workflows/iceravenx-xpi-sign.yml').read_text();self.assertIn('workflow_dispatch:',s);self.assertNotIn('pull_request:',s);self.assertNotIn('  push:',s);self.assertIn('approve_unlisted_submission == true',s);self.assertIn('environment: amo-signing',s);self.assertIn('--channel=unlisted',s);self.assertIn('verify_signed_xpi',s)
    def fixture(self):
        results=self.d/'results.json';qa.write_json(results,{'schema_version':1,'cases':[{'name':n,'status':'PASS'} for n in self.roster]});xpi=self.d/'extension.xpi'
        with zipfile.ZipFile(xpi,'w') as z:
            z.write(self.ext/'manifest.json','manifest.json')
            for p in (self.ext/'src').glob('*.ts'):z.writestr('build/'+p.stem+'.js','fixture only')
            for p in (self.ext/'ui').iterdir():z.write(p,'ui/'+p.name)
        return results,xpi
    def test_receipt_roundtrip(self):
        r,x=self.fixture();identity={'source_sha':'fixture','run_id':1,'run_attempt':1};out=self.d/'evidence';web_evidence.collect(self.root,r,x,out,identity);self.assertEqual(web_evidence.verify(self.root,out,identity)['test_count'],len(self.roster))
        with self.assertRaises(qa.GateError):web_evidence.verify(self.root,out,{**identity,'run_attempt':2})
    def test_missing_test_refused(self):
        r,x=self.fixture();d=qa.read_json(r);d['cases'].pop();qa.write_json(r,d)
        with self.assertRaises(qa.GateError):web_evidence.inspect(self.root,r,x)
    def test_failure_refused(self):
        r,x=self.fixture();d=qa.read_json(r);d['cases'][0]['status']='FAIL';qa.write_json(r,d)
        with self.assertRaises(qa.GateError):web_evidence.inspect(self.root,r,x)
    def test_extra_member_refused(self):
        r,x=self.fixture()
        with zipfile.ZipFile(x,'a') as z:z.writestr('extra.js','x')
        with self.assertRaises(qa.GateError):web_evidence.inspect(self.root,r,x)
    def test_receipt_tamper_refused(self):
        r,x=self.fixture();out=self.d/'evidence';web_evidence.collect(self.root,r,x,out,{'id':1});p=out/'receipt.json';d=qa.read_json(p);d['xpi_sha256']='0'*64;qa.write_json(p,d)
        with self.assertRaises(qa.GateError):web_evidence.verify(self.root,out,{'id':1})
    def test_signed_payload_compare(self):
        _,x=self.fixture();s=self.d/'signed.xpi'
        with zipfile.ZipFile(x) as a,zipfile.ZipFile(s,'w') as b:
            for n in a.namelist():b.writestr(n,a.read(n))
            for name in ('manifest.mf','mozilla.sf','mozilla.rsa'): b.writestr('META-INF/'+name,'fixture-signature-not-trusted')
        self.assertEqual(verify_signed(x,s)['signature_trust'],'PENDING_BROWSER_VERIFICATION')
        with zipfile.ZipFile(s,'a') as z:z.writestr('added.js','unexpected')
        with self.assertRaises(ValueError):verify_signed(x,s)
