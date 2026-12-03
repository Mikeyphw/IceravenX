"""UX04 native surface and safety binding; actual Android/ART acceptance is separate."""
import unittest

from tools import jvm_evidence, qa


class NativeManagerPresentationTests(unittest.TestCase):
    def setUp(self):
        self.root = qa.ROOT
        self.source = self.root / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.workspace = (self.source / 'runtime/WorkspacePanel.kt').read_text()
        self.extension = (self.source / 'runtime/ExtensionPanel.kt').read_text()

    def test_workspace_presentation_and_review(self):
        for marker in ('ManagerPresentation.workspaces(', 'collapsed.add(section.id)', 'section.color.argb',
                       'selectionBar.visibility', 'outside this view', 'NativeUiComponents.swipeToClick(actions)',
                       'actionChooser(setOf(t.key))', 'actionChooser(chosen.toSet())',
                       'confirm("Close ${keys.size} tabs?', 'confirm("Suspend ${keys.size} tabs?'):
            self.assertIn(marker, self.workspace)
        self.assertIn('require(tabs.count{it.key in keys}==keys.size)', self.workspace)
        self.assertIn('runtime.act(privateMode,keys,"close")', self.workspace)
        self.assertIn('option("Suspend eligible tabs",!privateMode)', self.workspace)
        self.assertIn('if(!privateMode){\n            button(root,"Save workspace snapshot"', self.workspace)
        runtime = (self.source / 'runtime/WorkspaceRuntime.kt').read_text()
        self.assertIn('require(config()!=null&&access()?.privateMode==privateMode)', runtime)
        self.assertIn('book.canClose(it)', runtime)

    def test_swipe_is_accessible_review_not_mutation(self):
        helper = (self.source / 'runtime/NativeUiComponents.kt').read_text().split('fun swipeToClick', 1)[1]
        for marker in ('MotionEvent.ACTION_POINTER_DOWN', 'MotionEvent.ACTION_CANCEL', 'horizontalSwipe',
                       'v.performClick()', 'v.onTouchEvent(cancel)'):
            self.assertIn(marker, helper)
        self.assertNotIn('runtime.', helper)
        self.assertIn('actions.contentDescription=', self.workspace)

    def test_extension_switches_and_profiles(self):
        for marker in ('ManagerPresentation.extensions(', 'ManagerPresentation.profileState(',
                       'NativeUiComponents.chip(', 'Switch(activity)', 'isEnabled=runtime.canChange(e,!e.enabled)',
                       'require(runtime.entries().singleOrNull{it.key==e.key}==e)',
                       'review(listOf(ExtensionChoice(e.key,!e.enabled)))', 'Filter profile extensions'):
            self.assertIn(marker, self.extension)
        click = self.extension.split('A switch is a request for review', 1)[1].split('card.addView(toggle)', 1)[0]
        self.assertLess(click.index('isChecked=e.enabled'), click.index('review(listOf'))
        self.assertIn('runtime.apply(review)', self.extension)
        self.assertIn('Missing or changed identity · edit before activating', self.extension)
        self.assertNotIn('setAllowedInPrivateBrowsing', self.extension)

    def test_stock_icons_and_metadata_are_read_only(self):
        surface = (self.source / 'runtime/ExtensionSurfaces.kt').read_text().split('fun stockIcon(', 1)[1].split('/**', 1)[0]
        for marker in ('activity(fragment)', 'stockMatches(fragment,info)', 'stockRows(fragment,info)',
                       'icon.get(row)', '!it.isRecycled', 'it.width in 1..512'):
            self.assertIn(marker, surface)
        self.assertNotIn('invoke(', surface)
        self.assertIn('val bitmap=runtime.iconFor(e)', self.extension)
        self.assertIn('Not reported', self.extension)
        self.assertIn('0 reported', self.extension)
        self.assertIn('Requested optional origins', self.extension)
        self.assertIn('Granted optional origins', self.extension)

    def test_exact_behavior_roster_and_docs(self):
        self.assertEqual(11, len([n for n in jvm_evidence.roster(self.root) if n.startswith('ux04_')]))
        self.assertIn('UX04-MANAGERS.md', (self.root / 'docs/ROADMAP.md').read_text())
