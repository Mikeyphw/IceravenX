import unittest

from tools import jvm_evidence, qa


class WorkspaceContractTests(unittest.TestCase):
    def setUp(self):
        self.root=qa.ROOT
        self.profile=qa.read_json(self.root/'config/compatibility/iceraven-2.52.0-arm64.json')
        self.source=self.root/'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
    def test_exact_workspace_accessors(self):
        access=self.profile['workspace_accessors']; fields=self.profile['workspace_fields']
        self.assertEqual(18,len(access)); self.assertEqual(42,len(fields))
        self.assertEqual(len(access),len({r['descriptor'] for r in access}))
        self.assertEqual(len(fields),len({r['descriptor'] for r in fields}))
        self.assertTrue(any('Store;->dispatch(' in r['descriptor'] for r in self.profile['active_methods']))
    def test_production_jvm_roster(self):
        names=jvm_evidence.roster(self.root)
        self.assertEqual(28,len([n for n in names if n.startswith('m02_')]))
        self.assertIn('b03_route_workspace',names)
    def test_privacy_and_store_boundary(self):
        surfaces=(self.source/'runtime/WorkspaceSurfaces.kt').read_text()
        runtime=(self.source/'runtime/WorkspaceRuntime.kt').read_text()
        module=(self.source/'runtime/ModuleEntry.kt').read_text()
        self.assertIn('isPrivateScreenLocked',surfaces); self.assertIn('selectedPage',surfaces)
        self.assertIn('appMode!=activityMode',surfaces);self.assertIn('noBackupFilesDir',runtime)
        self.assertIn('AtomicFile',runtime);self.assertIn('s===store',runtime)
        self.assertIn('synchronized(s)',module);self.assertIn('130044',surfaces)
        self.assertIn('downloadSession',surfaces);self.assertIn('terminalDownloads',surfaces)
    def test_no_new_exported_bridge(self):
        manifest=(self.root/'app/src/main/AndroidManifest.xml').read_text()
        self.assertNotIn('workspace',manifest.lower())
        self.assertIn('EMBEDDER_DELEGATE_UNVERIFIED',(self.root/'extension/src/bridge.ts').read_text())
    def test_roadmap_and_activation(self):
        self.assertIn('M02-WORKSPACES.md',(self.root/'docs/ROADMAP.md').read_text())
        self.assertIn('WORKSPACES',(self.source/'foundation/Config.kt').read_text())
        self.assertIn('WORKSPACES',(self.source/'foundation/Compatibility.kt').read_text())
