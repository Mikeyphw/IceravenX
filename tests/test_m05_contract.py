"""Static binding checks; device runtime qualification is separate."""
import re
import unittest

from tools import jvm_evidence, qa


class AppearanceContractTests(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.src=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.profile=qa.read_json(self.root/'config/compatibility/iceraven-2.52.0-arm64.json')
    def test_exact_appearance_roster(self):
        methods=self.profile['appearance_methods']
        active=self.profile['appearance_active_methods']
        fields=self.profile['appearance_fields']
        self.assertEqual(34,len(active))
        self.assertEqual(46,len(methods))
        self.assertEqual(80,len(fields))
        self.assertEqual(len(methods),len({m['descriptor'] for m in methods}))
        self.assertEqual(len(fields),len({m['descriptor'] for m in fields}))
        self.assertTrue(set(active)<{m['descriptor'] for m in methods})
        self.assertTrue(all(m['code_offset'] for m in methods if m['descriptor'] in active))
        source=(self.src/'foundation/Compatibility.kt').read_text()
        spec=source.split('val appearance = listOf(')[1].split('fun forFeature')[0]
        expected={m.replace('\\$','$') for m in re.findall(r'"(L[^\"]+;->[^\"]+)"',spec)}
        expected.add(next(m for m in active if 'MenuItemsRegistry;-><init>' in m))
        self.assertEqual(expected,set(active))
    def test_production_behavior_roster(self):
        self.assertEqual(15,len([n for n in jvm_evidence.roster(self.root) if n.startswith('m05_')]))
    def test_owned_immersive_lifecycle(self):
        runtime=(self.src/'runtime/ImmersiveAppearance.kt').read_text()
        module=(self.src/'runtime/ModuleEntry.kt').read_text()
        for marker in ['isTouchExplorationEnabled','access.privateMode','access.locked','access.tray','selected.privateTab','selected.busy','WindowInsets.Type.ime()','releaseBars()','afterDispatch','controller=null','c.show(WindowInsets.Type.systemBars())']:
            self.assertIn(marker,runtime)
        self.assertIn('immersive?.disable()',module)
        self.assertIn('immersive?.leave(chain.thisObject)',module)
    def test_immersive_api_boundary(self):
        runtime=(self.src/'runtime/ImmersiveAppearance.kt').read_text()
        module=(self.src/'runtime/ModuleEntry.kt').read_text()
        for method in ['acquire','releaseBars']:
            body=runtime.split('private fun '+method+'(',1)[1].split('\n    }',1)[0]
            self.assertRegex(body, r'(?s)\{\s*//[^\n]*\n\s*if\(Build.VERSION.SDK_INT<30\)return')
            self.assertLess(body.index('if(Build.VERSION.SDK_INT<30)return'),body.index('WindowInsets.Type.'))
        self.assertIn('val immersiveSupported=settings.immersive&&Build.VERSION.SDK_INT>=30',module)
        self.assertIn('val immersive=if(immersiveSupported)ImmersiveAppearance(',module)
        self.assertIn('val immersiveMethods=if(immersiveSupported)',module)

    def test_failed_lint_retains_reports_without_weakening_gate(self):
        workflow=(self.root/'.github/workflows/iceravenx-ci.yml').read_text()
        self.assertIn(':app:testDebugUnitTest :app:lintDebug :app:assembleDebug',workflow)
        self.assertIn("if: failure() && needs.preflight.outputs.core == 'active'",workflow)
        self.assertIn('name: iceravenx-android-lint-diagnostics',workflow)
        self.assertIn('**/lint-results-debug.txt',workflow)
        self.assertIn('app/build/reports/lint-results-debug.sarif',workflow)
        self.assertIn('abortOnError = true', (self.root/'app/build.gradle.kts').read_text())

    def test_menu_preserves_stock_sections(self):
        native=(self.src/'runtime/AppearanceSurfaces.kt').read_text()
        self.assertIn('browser_navigation',native)
        self.assertIn('browser_group_6',native)
        self.assertIn('configConstructor.newInstance',native)
        self.assertIn('appearanceOrder',native)
    def test_web_api_and_no_new_permissions(self):
        web=qa.read_json(self.root/'config/compatibility/web-api-iceraven-2.52.0.json')
        for name in ['tabs.get','tabs.onUpdated','storage.onChanged','permissions.onRemoved']:
            self.assertIn(name,web['api_status'])
        manifest=qa.read_json(self.root/'extension/manifest.json')
        self.assertEqual('not_allowed',manifest['incognito'])
        self.assertEqual(['activeTab','storage'],manifest['permissions'])
        self.assertEqual({'http://*/*','https://*/*','downloads','webNavigation'},set(manifest['optional_permissions']))
    def test_source_candidate_docs(self):
        self.assertIn('B06-APPEARANCE.md',(self.root/'docs/ROADMAP.md').read_text())
        self.assertIn('AppearanceSettingsScreen(settings, config)',(self.src/'settings/MainActivity.kt').read_text())

    def test_hf01_native_gradient_hook_and_roster(self):
        active=self.profile['appearance_active_methods']
        self.assertEqual(1,sum('ProvideAcornTokens(' in name for name in active))
        self.assertEqual(8,len([n for n in jvm_evidence.roster(self.root) if n.startswith('hf01_')]))
        adapter=(self.src/'foundation/AccentEngine.kt').read_text()
        module=(self.src/'runtime/ModuleEntry.kt').read_text()
        surfaces=(self.src/'runtime/AppearanceSurfaces.kt').read_text()
        for marker in ['privacyMask','paletteFields','stockFields','WeakReference','index !in 0..2']:
            self.assertIn(marker,adapter)
        self.assertIn('surfaces.gradientArgs(chain.args,settings,context.get(),active)',module)
        self.assertIn('dirty and 0x380.inv()',surfaces)
        self.assertIn('!gradientAdapter.isInitialized()',surfaces)
        self.assertIn('UX08-HF01-ACCENT.md',(self.root/'docs/ROADMAP.md').read_text())
