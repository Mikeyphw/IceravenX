"""Protect the exact native UI admission and cross-process settings boundaries."""
from pathlib import Path
import unittest
import json

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'


class NativeSettingsContract(unittest.TestCase):
    def test_optional_hook_admission_and_stock_calls(self):
        source = (SRC / 'runtime/ModuleEntry.kt').read_text()
        package = source[source.index('override fun onPackageReady'):]
        self.assertLess(package.index('TargetProfile.allowsProcess'), package.index('installNativeSettings(param.classLoader)'))
        self.assertLess(package.index('TargetProfile.allowsArtifact'), package.index('installNativeSettings(param.classLoader)'))
        hook = source[source.index('private fun installNativeSettings'):source.index('private fun closeNativeSettings')]
        self.assertNotIn('registry?.active', hook)
        self.assertIn('val result = chain.proceed()', hook)
        self.assertIn('listOf(surfaces.onPause, surfaces.onStop, surfaces.onDestroyView)', hook)
        self.assertIn('closeNativeSettings(); event("NATIVE_SETTINGS_UNSUPPORTED")', hook)
        self.assertIn('private fun shutdown() {\n        closeNativeSettings()', source)

    def test_native_row_exact_structure_and_nonpersistent_ownership(self):
        source = (SRC / 'runtime/NativeSettingsSurfaces.kt').read_text()
        self.assertIn('org.mozilla.fenix.settings.SettingsFragment', source)
        self.assertIn('pref_key_customize', source)
        self.assertIn('parent.get(general) !== root', source)
        self.assertIn('find.invoke(location.root, NativeSettingsProtocol.ENTRY) != null', source)
        self.assertLess(source.index('persistent.setBoolean(row, false)'), source.index('add.invoke(location.general, row)'))
        self.assertIn('parent.get(entry.preference) === entry.location.general', source)
        self.assertNotIn('androidx.compose.', source)
        self.assertNotIn('getSharedPreferences', source)

    def test_exact_binary_profile_and_r8_members(self):
        profile = json.loads((ROOT / 'config/compatibility/iceraven-2.52.0-arm64.json').read_text())
        methods = profile['native_settings_methods']; fields = profile['native_settings_fields']
        self.assertEqual(len(methods), 14)
        self.assertEqual(len(fields), 12)
        self.assertEqual(len(profile['native_settings_active_methods']), 4)
        self.assertTrue(all(x['code_offset'] > 0 for x in methods if x['descriptor'] in profile['native_settings_active_methods']))
        source = (SRC / 'runtime/NativeSettingsSurfaces.kt').read_text()
        for row in fields:
            self.assertIn('"' + row['descriptor'].split('->')[1].split(':')[0] + '"', source)
        self.assertEqual(profile['native_settings_anchor']['key_resource_id'], 0x7f1408cb)
        self.assertIn('0x7f1408cb', source)
        self.assertIn('removePreferenceInt', source)
        self.assertNotIn('"getPreferenceScreen"', source)
        self.assertNotIn('"getParent"', source)
        self.assertNotIn('"setPersistent"', source)
        self.assertNotIn('"isResumed"', source)

    def test_channel_authentication_before_decode_and_typed_write(self):
        source = (SRC / 'settings/DiagnosticsProvider.kt').read_text()
        call = source[source.index('@Synchronized override fun call'):]
        self.assertLess(call.index('trustedCaller(ctx)'), call.index('NativeSettingsWire.decodeEdit(extras)'))
        self.assertIn('Binder.clearCallingIdentity()', call)
        self.assertIn('finally { Binder.restoreCallingIdentity(token) }', call)
        self.assertIn('require(extras.keySet().isEmpty())', call)
        controller = (SRC / 'settings/CoreApplication.kt').read_text()
        self.assertIn('@Synchronized fun nativeSettingsRead()', controller)
        self.assertIn('@Synchronized fun nativeSettingsEdit(', controller)
        self.assertIn('NativeSettingsTransactions.apply(edit', controller)
        wire = (SRC / 'foundation/NativeSettingsWire.kt').read_text()
        self.assertIn('bundle.keySet() == editKeys', wire)
        self.assertIn('get("revision") as? Long', wire)
        self.assertIn('get(key) as? Boolean', wire)
        self.assertNotIn('ConfigCodec.encode', wire)

    def test_dialog_lifecycle_explicit_write_and_fallback(self):
        source = (SRC / 'runtime/NativeSettingsRuntime.kt').read_text()
        self.assertIn('if (closed || !panel.open) return@execute', source)
        self.assertIn('if (current(binding, panel))', source)
        self.assertIn('setOnDismissListener', source)
        self.assertIn('Apply reviewed settings', source)
        self.assertIn('NativeSettingsTransactions.validateResponse', source)
        self.assertIn('resolveContentProvider(NativeSettingsProtocol.AUTHORITY', source)
        self.assertIn('info?.packageName == NativeSettingsProtocol.COMPANION', source)
        self.assertIn('setClassName(NativeSettingsProtocol.COMPANION', source)
        self.assertIn('No automatic retry.', source)
        self.assertNotIn('androidx.compose.', source)
        self.assertNotIn('getSharedPreferences', source)


if __name__ == '__main__':
    unittest.main()
