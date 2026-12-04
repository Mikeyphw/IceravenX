"""UX07 scoped presentation: drafts, exact review, and observed Gecko state."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'


class AppearanceGeckoContract(unittest.TestCase):
    def test_appearance_draft_and_review(self):
        s = (SRC / 'settings/AppearanceSettingsScreen.kt').read_text()
        for marker in ('var draft by remember', 'review=config to draft', 'require(current==expected)',
                       'AppearancePresentation.changed(expected.appearance,proposed)', 'if(conflict)',
                       'draft=AppearanceSettings()', 'AppearancePreview(a,landscape)',
                       'if(!p.bottom)', 'if(p.bottom)', 'if(p.trayColumns==1)'):
            self.assertIn(marker, s)
        self.assertEqual(1, s.count('settings.update'))
        self.assertNotIn('rememberSaveable', s)
        self.assertIn('not a screenshot or a browser readback', s)

    def test_admitted_controls_preserved(self):
        s = (SRC / 'settings/AppearanceSettingsScreen.kt').read_text()
        for field in ('placement', 'density', 'tray', 'theme', 'shortcuts', 'recentTabs', 'bookmarks',
                      'dynamicToolbar', 'tabSwipe', 'refreshSwipe', 'traySwipe', 'simpleShortcut',
                      'expandedShortcut', 'stripShortcut', 'menuOrder', 'hiddenMenu', 'toolbarOrder',
                      'palette', 'accent', 'fontPercent', 'heightExtraDp', 'tabLongPress', 'immersive'):
            self.assertIn('copy(' + field + '=', s)
        self.assertIn('listOf(AppearanceToggle.STOCK,AppearanceToggle.OFF)', s)
        self.assertIn('it!=ToolbarShortcut.NEW_TAB', s)

    def test_gecko_scope_readback_and_review(self):
        s = (SRC / 'settings/AdvancedSettingsScreen.kt').read_text()
        for marker in ('GeckoPresentation.keys(scope,query)', 'GeckoPresentation.reading(c,report,key',
                       'Stock observed:', 'Requested:', 'Effective observed:', 'Unsupported on the admitted API',
                       'confirmation=action to c', 'require(current==expected)',
                       'require(current.allows(Feature.GECKO))', 'System.currentTimeMillis()+600000',
                       'current.edit(safeMode=true,gecko=requireNotNull(imported))',
                       'settings.restorePreviousGecko(expected)', 'GeckoCodec.export(g)',
                       'AdvancedReportCodec.encode(report)', 'Illustrative web text preview'):
            self.assertIn(marker, s)
        controller = (SRC / 'settings/CoreApplication.kt').read_text()
        self.assertIn('restorePreviousGecko(expected:Config):Boolean', controller)
        self.assertIn('require(it==expected);it.edit(safeMode=true,gecko=saved)', controller)
