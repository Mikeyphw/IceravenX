import json
import unittest

from tools import jvm_evidence, qa


class B03ContractTests(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.src=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.profile=json.loads((self.root/'config/compatibility/iceraven-2.52.0-arm64.json').read_text())
    def read(self,path): return (self.src/path).read_text()
    def test_exact_download_and_navigation_roster(self):
        self.assertEqual(len(self.profile['b03_accessors']),7)
        self.assertEqual(len(self.profile['b03_fields']),12)
        self.assertTrue(any('processDownload$feature_downloads' in r['descriptor'] and r['descriptor'].endswith(')V') for r in self.profile['active_methods']))
        self.assertEqual(len({r['descriptor'] for r in self.profile['active_methods']}),11)
    def test_single_shared_navigation_interceptor(self):
        s=self.read('runtime/ModuleEntry.kt')
        self.assertIn('navigationLeases++',s)
        self.assertIn('registry?.active(Feature.URL_ROUTING)==true',s)
        self.assertIn('if(!result.handled&&registry?.active(Feature.APP_LINKS)==true)',s)
        self.assertIn('if(result.handled)result.result else chain.proceed()',s)
    def test_exact_handoff_no_raw_intent(self):
        s=self.read('foundation/ExternalRoutes.kt')
        self.assertIn('i.setComponent(handler.component)',s)
        self.assertIn('it.app==handler.app&&it.component==handler.component',s)
        for key in ('parseUri','putExtra','setClipData','FLAG_GRANT_READ_URI_PERMISSION'):
            self.assertNotIn(key,s)
    def test_queue_uncertain_does_not_fallback(self):
        s=self.read('settings/TransferQueue.kt')
        self.assertIn('if(!edit.commit())return Admission.UNCERTAIN',s)
        s=self.read('runtime/B03Runtime.kt')
        self.assertIn('"REFUSED"->{if(surfaces.isPending(d))native(d)}',s)
        self.assertIn('QUEUE_ACCEPTANCE_UNCERTAIN',s)
        self.assertIn('ArrayBlockingQueue<Runnable>(8)',s)
    def test_provider_trust_and_constraints(self):
        s=self.read('settings/DiagnosticsProvider.kt')
        self.assertLess(s.index('if (!trustedCaller(ctx))'),s.index('method == "download-admit-v1"'))
        self.assertIn('controller.authorizedConfig(revision,Feature.DOWNLOADS)',s)
        self.assertIn('source=="navigation"&&d.reason!="NO_RULE"',s)
        self.assertIn('finally {Binder.restoreCallingIdentity(token)}',s)
    def test_termux_explicit_ticket(self):
        s=self.read('settings/TermuxReviewActivity.kt')
        self.assertIn('TermuxTickets.consume(this,token)',s)
        self.assertIn('info.permission!=permission',s)
        self.assertIn('"--disable","--globoff"',s)
        self.assertIn('"--proto","=https","--proto-redir","=https"',s)
        self.assertNotIn('Runtime.getRuntime()',s)
    def test_regression_roster(self):
        names=jvm_evidence.roster(self.root)
        self.assertGreaterEqual(len(names),161)
        for n in ('b03_route_m07a_emergency','b03_transfer_resume','b03_batch_contract','b03_download_private','b03_transfer_416_restart'):
            self.assertIn(n,names)
    def test_promise_audit(self):
        s=(self.root/'docs/B03-DOWNLOADS-ROUTING.md').read_text()
        for p,n in [('M01',17),('M07B',14)]:
            for i in range(1,n+1): self.assertIn(f'| {p}.{i:02d} |',s)
