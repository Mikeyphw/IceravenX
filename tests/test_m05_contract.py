"""Static binding checks; device runtime qualification is separate."""
import re
import unittest
from tools import qa, jvm_evidence

class AppearanceContractTests(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.src=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.profile=qa.read_json(self.root/'config/compatibility/iceraven-2.52.0-arm64.json')
    def test_exact_appearance_roster(self):
        methods=self.profile['appearance_methods']
        active=self.profile['appearance_active_methods']
        fields=self.profile['appearance_fields']
        self.assertEqual(33,len(active))
        self.assertEqual(40,len(methods))
        self.assertEqual(60,len(fields))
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
