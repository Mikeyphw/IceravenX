import json
import unittest

from tools import jvm_evidence, qa


class AppLinksContractTests(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.src=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.profile=json.loads((self.root/'config/compatibility/iceraven-2.52.0-arm64.json').read_text())
    def test_exact_accessor_roster(self):
        self.assertEqual(len(self.profile['app_links_accessors']),11)
        self.assertEqual(len(self.profile['app_links_fields']),9)
        for key in ('app_links_accessors','app_links_fields'):
            self.assertEqual(len({r['descriptor'] for r in self.profile[key]}),len(self.profile[key]))
            self.assertTrue(all(r['dex'] in self.profile['dex'] for r in self.profile[key]))
    def test_exact_active_methods(self):
        self.assertEqual(len(self.profile['active_methods']),11)
        self.assertTrue(any('ExternalSyntheticLambda44;->invoke' in r['descriptor'] for r in self.profile['active_methods']))
    def test_jvm_new_and_previous_roster(self):
        names=jvm_evidence.roster(self.root)
        self.assertGreaterEqual(len(names),118)
        for name in ('links_prompt_one_shot','links_private_default_block','links_alternative_not_override_pattern','links_registry_isolation'):
            self.assertIn(name,names)
    def test_narrow_provider_requests(self):
        s=(self.src/'settings/DiagnosticsProvider.kt').read_text()
        self.assertIn('setOf("revision","scope","domain","package","signer")',s)
        self.assertIn('setOf("revision","action","reason")',s)
        self.assertIn('if (!trustedCaller(ctx))',s)
        self.assertIn('sha256(file) != TargetProfile.SHA256',s)
    def test_no_broad_intent_hook(self):
        s=(self.src/'runtime/ModuleEntry.kt').read_text()
        self.assertIn('listOf(HookSpecs.appLinks,HookSpecs.manualLinks,HookSpecs.contextMenu,HookSpecs.pageMenu)',s)
        self.assertNotIn('hook(Activity',s)
        self.assertNotIn('hook(Context',s)
    def test_no_raw_intent_payload(self):
        s=(self.src/'foundation/AndroidLinkHandlers.kt').read_text()
        self.assertIn('context.startActivity(intent(url).setComponent(candidate.component))',s)
        for forbidden in ('putExtra','parseUri','setClipData','FLAG_GRANT_READ_URI_PERMISSION'):
            self.assertNotIn(forbidden,s)
    def test_promise_audit_complete(self):
        s=(self.root/'docs/M07A-APP-LINKS.md').read_text()
        for i in range(1,27):self.assertIn(f'| M07A.{i:02d} |',s)
