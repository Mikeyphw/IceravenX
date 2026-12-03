"""UX03 routing, ownership, and retained-draft integration checks."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'


class CompanionContract(unittest.TestCase):
    def setUp(self):
        self.main = (SRC / 'settings/MainActivity.kt').read_text()
        self.ui = (SRC / 'settings/UiComponents.kt').read_text()
        self.screen = (SRC / 'settings/CompanionScreen.kt').read_text()

    def test_distinct_route_pages_keep_in_memory_drafts(self):
        self.assertIn('rememberSaveable { mutableStateOf(initial.id) }', self.main)
        self.assertIn('MediaPresentationRoute.initial(intent?.action)', self.main)
        self.assertIn('CompanionPresentation.route(routeId, config != null)', self.main)
        self.assertIn('BackHandler(enabled = selected != SettingsSection.OVERVIEW)', self.main)
        self.assertIn('focus.clearFocus(force = true)', self.main)
        self.assertIn('key(section.id)', self.ui)
        self.assertIn('Modifier.clearAndSetSemantics { }', self.ui)
        self.assertIn('children.getOrNull(index)?.measure(constraints)', self.ui)
        self.assertIn('visible?.placeRelative(0, 0)', self.ui)
        self.assertNotIn('scroll.scrollTo', self.main)
        self.assertNotIn('rememberSaveable', self.screen)

    def test_search_is_static_and_configuration_bound(self):
        self.assertIn('CompanionPresentation.search(query, config != null)', self.screen)
        self.assertIn('results.groupBy { it.group }', self.screen)
        self.assertIn('query = it.take(128)', self.screen)
        self.assertIn('No matching settings', self.screen)
        self.assertIn('CompanionPresentation.route(section.id, config != null)', self.main)

    def test_feature_pause_preserves_settings_and_uses_current_config(self):
        self.assertIn('settings.update { it.edit(features = if (v) it.features + f else it.features - f) }', self.screen)
        self.assertIn('require(f in current.features)', self.screen)
        self.assertIn('current.edit(pausedFeatures = if (v)', self.screen)
        self.assertIn('CompanionPresentation.runtimeState(config, f, report)', self.screen)
        self.assertIn('No matching browser report', (SRC / 'foundation/CompanionPresentation.kt').read_text())
        self.assertIn('IcxConfirmDialog(action.title, action.description', self.main)

    def test_diagnostics_are_not_live_or_unreviewed_data(self):
        self.assertIn('it.revision == config?.revision && now - it.received in -5000L..30000L', self.main)
        self.assertIn('if (selected == SettingsSection.ADVANCED) while (true)', self.main)
        self.assertIn('Show detailed measurements', self.screen)
        self.assertIn('Not attributed to this module', self.screen)
        self.assertIn('Copy sanitized report', self.screen)
        advanced = (SRC / 'settings/AdvancedSettingsScreen.kt').read_text()
        self.assertIn('AdvancedReportCodec.encode(report)', advanced)
        self.assertNotIn('ClipboardManager', self.screen)


if __name__ == '__main__':
    unittest.main()
