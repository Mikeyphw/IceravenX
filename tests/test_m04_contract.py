"""B07 source binding; Android device behavior remains an independent gate."""
import re
import unittest

from tools import jvm_evidence, qa


class ExtensionManagementContract(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.src=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.profile=qa.read_json(self.root/'config/compatibility/iceraven-2.52.0-arm64.json')
        self.runtime=(self.src/'runtime/ExtensionRuntime.kt').read_text()
        self.surfaces=(self.src/'runtime/ExtensionSurfaces.kt').read_text()

    def test_exact_apk_roster(self):
        active=self.profile['extension_active_methods']
        methods=self.profile['extension_methods']
        fields=self.profile['extension_fields']
        self.assertEqual(3,len(active))
        self.assertEqual(25,len(methods))
        self.assertEqual(53,len(fields))
        self.assertEqual(len(methods),len({x['descriptor'] for x in methods}))
        self.assertEqual(len(fields),len({x['descriptor'] for x in fields}))
        self.assertTrue(all(x['code_offset'] for x in methods if x['descriptor'] in active))
        specs=(self.src/'foundation/Compatibility.kt').read_text().split('val extensions = listOf(',1)[1].split('val appearance',1)[0]
        self.assertEqual(set(active),set(re.findall(r'"(L[^"\n]+;->[^"\n]+)"',specs)))
        for field in ('extension_methods','extension_fields','extension_active_methods'):
            self.assertIn(field,(self.root/'tools/inspect_apk.py').read_text())

    def test_native_security_and_observed_commit(self):
        for marker in ('isPrivateScreenLocked','privateMode.invoke','pendingAddonActions','webExtensionPromptRequest','extensionsProcessDisabled','userSource','userFlag','stockMatches','mirrored','nativeExtension'):
            self.assertIn(marker,self.surfaces)
        self.assertIn('review.before(desired,item.info,surfaces.userFlag)',self.runtime)
        self.assertIn('review.after(desired,actual,surfaces.userFlag)',self.runtime)
        self.assertIn('surfaces.syncStock(owner,actual)',self.runtime)
        self.assertIn('ExtensionCallbackLatch()',self.surfaces)
        self.assertNotIn('setPromptDelegate',self.surfaces)
        self.assertNotIn('setAllowedInPrivateBrowsing',self.surfaces)
        self.assertIn('addonClick.invoke(nativeDelegate,item)',self.surfaces)

    def test_callback_adapter_declaration_boundary(self):
        # Regression for B07's Kotlin parser failure: an expression-bodied local
        # function ending in a lambda cannot be followed by an inline dispatch.
        body=self.surfaces.split('    private fun observe(',1)[1].split('    fun inventory(',1)[0]
        self.assertIn('fun callback(block:(Any?)->Unit):Any {',body)
        self.assertIn('return Proxy.newProxyInstance',body)
        self.assertRegex(body,r'\n        }\n        accept\.invoke\(value,callback\(done\),callback\{failed\(\)\}\)')
        self.assertEqual(1,body.count('ExtensionCallbackLatch()'))
        self.assertIn('if(once.accept())handler.post{block(arg)}',body)

    def test_screen_ownership_and_timeout(self):
        for marker in ('generation==epoch','fragment.get()===owner','panel===view','same(a)','readUncertain','gate.current(token)','timeout?.let(main::removeCallbacks)','EXTENSIONS_OUTCOME_UNCERTAIN'):
            self.assertIn(marker,self.runtime)
        module=(self.src/'runtime/ModuleEntry.kt').read_text()
        self.assertIn('if(feature==Feature.EXTENSIONS)',module)
        self.assertIn('chain.thisObject?.let(runtime::leave)',module)
        self.assertIn('runtime.disable()',module)
        self.assertIn('Feature.EXTENSIONS', (self.src/'settings/MainActivity.kt').read_text())

    def test_profile_and_filtered_list(self):
        self.assertIn('AtomicFile(path)',self.runtime)
        self.assertIn('disk.failWrite(output)',self.runtime)
        self.assertIn('isSymbolicLink',self.runtime)
        self.assertIn('if(rows.size==2)updateAddon.invoke',self.surfaces)
        self.assertIn('originalAddons.set(fragment,refreshed)',self.surfaces)
        self.assertNotIn('surfaces.change',self.runtime.split('fun importProfiles()',1)[1].split('fun exportInventory()',1)[0])

    def test_web_stays_independent(self):
        manifest=qa.read_json(self.root/'extension/manifest.json')
        self.assertEqual(['activeTab','storage'],manifest['permissions'])
        self.assertEqual({'http://*/*','https://*/*','downloads','webNavigation'},set(manifest['optional_permissions']))
        self.assertEqual('not_allowed',manifest['incognito'])
        self.assertIn('ownPermissionInventory(await b.permissions.getAll())',(self.root/'extension/src/options.ts').read_text())
        self.assertIn('No automatic bridge or management permission',(self.root/'extension/ui/options.html').read_text())

    def test_behavior_roster_and_docs(self):
        self.assertEqual(21,len([x for x in jvm_evidence.roster(self.root) if x.startswith('m04_')]))
        self.assertIn('B07-EXTENSIONS.md',(self.root/'docs/ROADMAP.md').read_text())
        roadmap=(self.root/'docs/ROADMAP.md').read_text()
        self.assertIn('B07 merged and hosted-qualified',roadmap)
        self.assertIn('78bd02f1f16bf02f9e9f87e60392d0b0c8738494',roadmap)
        self.assertIn('46877168456 and CI24 46877168512',roadmap)
