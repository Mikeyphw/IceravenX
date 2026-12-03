"""Cross-surface token and reference integration checks; actual device layout is separate."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'


class SharedUiContract(unittest.TestCase):
    def test_cross_surface_token_parity(self):
        native = (SRC / 'foundation/UiDesign.kt').read_text()
        css = (ROOT / 'extension/ui/style.css').read_text()
        roles = {'SMALL': 'space-small', 'COMPACT': 'space-compact', 'CORNER': 'corner',
                 'CONTENT': 'space-content', 'PAGE': 'space-page', 'SECTION': 'space-section'}
        for key, role in roles.items():
            value = int(re.search(rf'const val {key} = (\d+)', native)[1])
            web = float(re.search(rf'--icx-{role}: ([\d.]+)rem;', css)[1])
            self.assertEqual(value, web * 16)
        self.assertIn('const val TOUCH = 48', native)
        self.assertIn('--icx-touch: max(48px, 3rem);', css)
        self.assertIn('color-scheme: light dark;', css)
        self.assertIn('@media (forced-colors: active)', css)
        self.assertIn('outline: 3px solid var(--icx-focus)', css)

    def test_routes_cover_existing_sections_without_replacing_forms(self):
        native = (SRC / 'foundation/UiDesign.kt').read_text()
        main = (SRC / 'settings/MainActivity.kt').read_text()
        defined = re.findall(r'^    ([A-Z_]+)\("[a-z-]+", "[^"\n]+"(?:, true)?\)', native, re.MULTILINE)
        used = re.findall(r'^\s*SettingsSection\.([A-Z_]+) ->', main, re.MULTILINE)
        self.assertEqual(defined, used)
        self.assertEqual(len(used), 9)
        self.assertIn('SettingsNavigation.sections(config != null)', main)
        self.assertIn('IcxRouteHost(sections, selected,', main)
        for name in ('AppLinksSettings(settings, config, selected == SettingsSection.APP_LINKS)', 'B03SettingsScreen(settings, config, selected == SettingsSection.TRANSFERS)',
                     'AppearanceSettingsScreen(settings, config)', 'MediaSettingsScreen(config, selected == SettingsSection.MEDIA) { settings.config }',
                     'AdvancedSettingsScreen(settings,config,advanced)'):
            self.assertEqual(main.count(name), 1)
        feature_ui = (SRC / 'settings/CompanionScreen.kt').read_text()
        self.assertIn('Feature.entries.forEach', feature_ui)
        for action in ('it.edit(resetRecovery = true)', 'settings.restore()', 'settings.reset()'):
            self.assertEqual(main.count(action), 1)
        self.assertIn('IcxConfirmDialog(action.title,', main)

    def test_reusable_components_do_not_own_configuration_or_hooks(self):
        ui = (SRC / 'settings/UiComponents.kt').read_text()
        view = (SRC / 'runtime/NativeUiComponents.kt').read_text()
        self.assertIn('MaterialExpressiveTheme(colorScheme = color', ui)
        self.assertIn('dynamicDarkColorScheme(context)', ui)
        self.assertIn('dynamicLightColorScheme(context)', ui)
        self.assertIn('.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)', ui)
        self.assertIn('Switch(checked = checked, onCheckedChange = null, enabled = enabled)', ui)
        self.assertIn('onOffset(section, coordinates.positionInParent().y.roundToInt())', ui)
        self.assertIn('Modifier.semantics { heading() }', ui)
        self.assertIn('minimumHeight = maxOf(minimumHeight, dp(context, UiMetrics.TOUCH))', view)
        self.assertIn('isEnabled = enabled', view)
        self.assertIn('setOnClickListener { action() }', view)
        for text in (ui, view):
            for forbidden in ('SettingsController', 'ConfigCodec', 'SharedPreferences', 'startActivity(', 'HookRegistry'):
                self.assertNotIn(forbidden, text)

    def test_browser_host_callbacks_are_preserved(self):
        workspace = (SRC / 'runtime/WorkspacePanel.kt').read_text()
        extensions = (SRC / 'runtime/ExtensionPanel.kt').read_text()
        media = (SRC / 'runtime/MediaRuntime.kt').read_text()
        self.assertIn('NativeUiComponents.button(activity,title,enabled){run(action)}', workspace)
        self.assertIn('NativeUiComponents.button(activity,text,enabled){action(run)}', extensions)
        self.assertIn('NativeUiComponents.button(a,text){guarded{callback()}}', media)
        for text in (workspace, extensions, media):
            self.assertIn('NativeUiComponents.panel(', text)
            self.assertIn('NativeUiComponents.label(', text)
            self.assertNotIn('androidx.compose.', text)

    def test_css_adoption_without_page_script_or_external_assets(self):
        css = (ROOT / 'extension/ui/style.css').read_text()
        for name in ('popup.html', 'options.html'):
            page = (ROOT / 'extension/ui' / name).read_text()
            self.assertIn('href="style.css"', page)
        self.assertNotRegex(css, r'(?i)@import|url\s*\(|expression\s*\(')
        self.assertIn('flex-wrap: wrap', css)
        self.assertIn('overflow-wrap: anywhere', css)

    def test_options_checkbox_targets_have_shared_minimum_height(self):
        options = (ROOT / 'extension/ui/options.html').read_text()
        labels = re.findall(r'<label\b([^>]*)>(.*?)</label>', options, re.DOTALL)
        checkboxes = [(attrs, body) for attrs, body in labels if 'type="checkbox"' in body]
        self.assertGreaterEqual(len(checkboxes), 10)
        for attrs, body in checkboxes:
            with self.subTest(body=body):
                self.assertIn('class="toggle"', attrs)
        self.assertIn('min-height: var(--icx-touch)', (ROOT / 'extension/ui/style.css').read_text())
