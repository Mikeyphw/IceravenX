"""Exact UX05 integration bindings; device rendering remains independently qualified."""
import unittest

from tools import jvm_evidence, qa


class MediaPresentationContracts(unittest.TestCase):
    def setUp(self):
        self.root = qa.ROOT
        self.src = self.root / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.runtime = (self.src / 'runtime/MediaRuntime.kt').read_text()
        self.surfaces = (self.src / 'runtime/MediaSurfaces.kt').read_text()
        self.ui = (self.src / 'settings/MediaSettingsScreen.kt').read_text()

    def test_exact_menu_surface_and_preserved_stock_view(self):
        profile = qa.read_json(self.root / 'config/compatibility/iceraven-2.52.0-arm64.json')
        self.assertEqual(4, len(profile['media_menu_methods']))
        self.assertEqual(6, len(profile['media_menu_fields']))
        self.assertEqual(1, len(profile['media_menu_active_methods']))
        spec = (self.src / 'foundation/Compatibility.kt').read_text()
        self.assertIn(profile['media_menu_active_methods'][0], spec)
        module = (self.src / 'runtime/ModuleEntry.kt').read_text()
        self.assertIn('resolve(HookSpecs.mediaMenu', module)
        self.assertIn('val original=chain.proceed()\n                            try{runtime.menuView', module)
        for marker in ('mArguments', 'fromBundle', 'accessPoint', 'browserPoint', 'fragmentView.get(f)!==root'):
            self.assertIn(marker, self.surfaces)
        for marker in ('original.parent!=null', 'root.addView(original,', 'surfaces.dismiss(fragment)', 'main.post(menuOpen)',
                       'activity()!==a', 'pendingMenuValid', 'pending=null', 'main.removeCallbacks(menuOpen)'):
            self.assertIn(marker, self.runtime)

    def test_staged_timeline_and_single_review(self):
        for marker in ('MediaPresentation.timeline(reviewed)', 'SeekBar(a)', 'MediaPresentation.seek(reviewed,current(a),slider.progress)',
                       'MediaGate.request(reviewed,now,action,seek)', 'MediaPresentation.transport(reviewed)',
                       'MediaPresentation.columns', 'if(sent||dialog?.isShowing!=true)', 'lockActions()',
                       'reviewedIdentity!=obs?.identity', 'Result unknown · Refresh before retrying'):
            self.assertIn(marker, self.runtime)
        self.assertNotIn('EditText(a)', self.runtime)
        slider = self.runtime.split('override fun onProgressChanged', 1)[1].split('val seek=', 1)[0]
        self.assertNotIn('surfaces.request', slider)
        self.assertNotIn('request(MediaAction.SEEK', slider)
        self.assertIn('MediaGate.pip(reviewed,current(a),platform)', self.runtime)
        self.assertIn('MediaOrientationLease(reviewed.identity', self.runtime)

    def test_manual_link_action_requires_explicit_selection(self):
        runtime = (self.src / 'runtime/AppLinksRuntime.kt').read_text()
        for marker in ('var index=if(manual)-1 else 0', 'Link actions · ${target.host}',
                       'Review action', 'val chosen=choices.getOrNull(index) ?: return@setPositiveButton',
                       'picker.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=index in choices.indices',
                       'prompts.consume(token,SystemClock.elapsedRealtime())', 'valid(c,s,url,manual)',
                       'WindowManager.LayoutParams.FLAG_SECURE'):
            self.assertIn(marker, runtime)

    def test_player_chooser_is_manual_and_revision_bound(self):
        for marker in ('MediaHandoff.decode(text)', 'MediaPlayers.discover(context, request)', 'reviewRevision == config.revision',
                       'MediaPlayers.launch(context, h, player)', 'LaunchedEffect(config.revision, visible)',
                       'clearReview(); approved = false; text = ""', 'selectable(', 'Review selected player', 'player in handlers', 'discoveryEpoch == epoch', 'currentConfig() == config'):
            self.assertIn(marker, self.ui)
        self.assertNotIn('primaryClip', self.ui)
        self.assertNotIn('putExtra(', self.runtime)
        self.assertIn('Intent(MediaPresentationRoute.ACTION).setClassName', self.runtime)
        self.assertIn('MediaPresentationRoute.initial(intent?.action)', (self.src / 'settings/MainActivity.kt').read_text())
        self.assertEqual(10, len([x for x in jvm_evidence.roster(self.root) if x.startswith('ux05_')]))
