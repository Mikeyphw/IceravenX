import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
K = ROOT / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'


class AdvancedContract(unittest.TestCase):
    def test_exact_public_api_roster(self):
        p = json.loads((ROOT / 'config/compatibility/iceraven-2.52.0-arm64.json').read_text())
        methods = p['gecko_methods']
        self.assertEqual(33, len(methods))
        self.assertEqual(9, len(p['gecko_fields']))
        self.assertEqual(len(methods), len({x['descriptor'] for x in methods}))
        for m in methods:
            self.assertTrue(m['flags'] & 1)
            self.assertGreater(m['code_offset'], 0)
        for stem in ('FontSizeFactor', 'ExtensionsProcessEnabled', 'RemoteDebuggingEnabled', 'ViewportMode', 'UserAgentMode', 'SuspendMediaWhenInactive', 'FullAccessibilityTree'):
            for action in ('get', 'set'):
                self.assertEqual(1, sum('->' + action + stem + '(' in m['descriptor'] for m in methods))
        self.assertNotIn('ScrollFactor', str(methods))

    def test_no_arbitrary_preferences_or_new_permissions(self):
        s = (K / 'runtime/GeckoSurfaces.kt').read_text()
        for forbidden in ('setPref(', 'setPreference(', 'GeckoRuntime.create(', 'GeckoSession()', 'evaluateJavascript', 'setUserAgentOverride'):
            self.assertNotIn(forbidden, s)
        self.assertIn('sessionPrivate.invoke(settings)!=false', s)
        self.assertIn('Modifier.isPublic', s)
        self.assertIn('getInstance', s)

    def test_revision_and_caller_bound_reports(self):
        provider = (K / 'settings/DiagnosticsProvider.kt').read_text()
        for required in ('trustedCaller(ctx)', 'advanced-report-v1', 'authorizedReportConfig(report.revision)', 'AdvancedReportCodec.decode(raw)', 'report.received>=now-30000', 'Binder.restoreCallingIdentity(token)'):
            self.assertIn(required, provider)
        meter = (K / 'foundation/Performance.kt').read_text()
        self.assertNotIn('val url:', meter)
        self.assertNotIn('val message:', meter)

    def test_native_pressure_protections(self):
        s = (K / 'runtime/WorkspaceRuntime.kt').read_text().split('fun pressureStatus(', 1)[1].split('fun restore(', 1)[0]
        for required in ('hasPrompt()', 'otherPrompt()', 'privateMode', 'locked', 'view.restored', 'normal.member', 'PressurePolicy.candidate', 'surfaces.suspend', '?.suspended==true'):
            self.assertIn(required, s)
        self.assertNotIn('surfaces.close(', s)

    def test_settings_recovery_and_debug_boundary(self):
        s = (K / 'settings/CoreApplication.kt').read_text()
        self.assertIn('saved.copy(revision=', s)
        self.assertIn('gecko=saved.gecko.copy(debugUntil=0)', s)
        self.assertIn('GeckoCodec.export(old.gecko)', s)
        t = (K / 'runtime/AdvancedRuntime.kt').read_text()
        self.assertIn('globalLease?.owns(GeckoKey.REMOTE_DEBUG)==true', t)
        self.assertIn('main.postDelayed(tick,2000)', t)
