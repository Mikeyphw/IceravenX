import unittest

from tools import jvm_evidence, qa


class MediaContracts(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.src=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.profile=qa.read_json(self.root/'config/compatibility/iceraven-2.52.0-arm64.json')
    def test_exact_native_hooks(self):
        spec=(self.src/'foundation/Compatibility.kt').read_text()
        self.assertEqual(3,len(self.profile['media_active_methods']))
        self.assertEqual(22,len(self.profile['media_methods']))
        self.assertEqual(39,len(self.profile['media_fields']))
        for row in self.profile['media_methods']:
            if row['descriptor'] in self.profile['media_active_methods']:
                self.assertGreater(row['code_offset'],0)
                self.assertIn(row['descriptor'].replace('$','\\$'),spec)
        self.assertIn('BaseBrowserFragment;->onHomePressed()Z',[r['descriptor'].split('/browser/')[-1] for r in self.profile['media_methods']])
    def test_native_class_loader_retained_for_member_resolution(self):
        surfaces=(self.src/'runtime/MediaSurfaces.kt').read_text()
        self.assertRegex(surfaces, r'internal class MediaSurfaces\(private val loader\s*:\s*ClassLoader\)')
        self.assertIn('Class.forName(n,false,loader)', surfaces)
    def test_native_admission_and_cleanup(self):
        runtime=(self.src/'runtime/MediaRuntime.kt').read_text()
        module=(self.src/'runtime/ModuleEntry.kt').read_text()
        surfaces=(self.src/'runtime/MediaSurfaces.kt').read_text()
        for marker in ('if(feature==Feature.MEDIA)','runtime.disable()','runtime::leave','runtime::resume','chain.proceed()'):
            self.assertIn(marker,module)
        for marker in ('MediaGate.request','MediaGate.pip','restoreOrientation','removeCallbacks(monitor)','removeButton()','closeDialog()','activity()!==a'):
            self.assertIn(marker,runtime)
        for marker in ('isPrivate','isPrivateScreenLocked','isTabsTrayVisible','promptRequests','hasFormData','timestamp','controller===other.controller','getDeclaredMethod("onHomePressed")'):
            self.assertIn(marker,surfaces)
        self.assertNotIn('enterPictureInPictureMode(',runtime)
    def test_player_dispatch_only_after_review(self):
        players=(self.src/'foundation/MediaPlayers.kt').read_text();ui=(self.src/'settings/MediaSettingsScreen.kt').read_text()
        for marker in ('AndroidLinkHandlers.identity','setDataAndType','setComponent','discover(ctx,h).none','MediaResult.UNKNOWN'):
            self.assertIn(marker,players)
        for forbidden in ('putExtra(','addFlags(','Cookie','Authorization','ClipData'):
            self.assertNotIn(forbidden,players)
        self.assertIn('approved&&text.isNotEmpty()',ui);self.assertIn('MediaHandoff.decode(text)',ui);self.assertIn('config.allows(Feature.MEDIA)',ui)
    def test_web_no_permissions_expansion(self):
        manifest=qa.read_json(self.root/'extension/manifest.json')
        self.assertEqual(['activeTab','storage'],manifest['permissions']);self.assertEqual('not_allowed',manifest['incognito'])
        self.assertNotIn('content_scripts',manifest);self.assertNotIn('nativeMessaging',manifest['optional_permissions'])
    def test_behavior_roster(self):
        self.assertEqual(14,len([x for x in jvm_evidence.roster(self.root) if x.startswith('m06_')]))
        self.assertIn('W03', (self.root/'docs/ROADMAP.md').read_text())
