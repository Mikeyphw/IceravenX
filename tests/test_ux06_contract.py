"""UX06 bindings to the real policy, queue and guarded configuration paths."""
import unittest

from tools import qa


class RoutingPresentationContracts(unittest.TestCase):
    def setUp(self):
        self.src = qa.ROOT / 'app/src/main/kotlin/io/github/mikeyphw/iceravenx'
        self.links = (self.src / 'settings/AppLinksSettings.kt').read_text()
        self.transfers = (self.src / 'settings/B03SettingsScreen.kt').read_text()
        self.native = (self.src / 'runtime/B03Runtime.kt').read_text()
        self.queue = (self.src / 'settings/TransferQueue.kt').read_text()

    def test_links_review_bound_to_exact_config(self):
        for marker in ('LinkPage.entries', 'RoutingPresentation.linkRows', 'RoutingPresentation.filter',
                       'require(old==review.base)', 'AndroidLinkHandlers.identity', 'AppLinksPolicy.decide',
                       'LaunchedEffect(c.revision,visible)', 'restorePreviousLinks'):
            self.assertIn(marker, self.links)
        self.assertNotIn('startActivity(', self.links)
        self.assertNotIn('rememberSaveable', self.links)

    def test_routing_reviews_preserve_policy_engines(self):
        for marker in ('TransferPage.entries', 'RoutingPresentation.routeRows', 'RoutingPresentation.downloadRows',
                       'require(old==r.base)', 'NavigationPolicy.decide', 'DownloadPolicy.decide',
                       'NavigationRule(', 'DownloadRule(', 'restorePreviousB03', 'LaunchedEffect(c.revision,visible)'):
            self.assertIn(marker, self.transfers)
        self.assertNotIn('startActivity(', self.transfers)
        self.assertNotIn('rememberSaveable', self.transfers)

    def test_queue_batch_review_and_uncertain_admission(self):
        for marker in ('RoutingPresentation.batch', 'controller.authorizedConfig(review.base.revision,Feature.DOWNLOADS)==review.base',
                       'TransferQueue.enqueue(ctx,req.specs(System.currentTimeMillis()))', 'TransferQueue.Admission.UNCERTAIN',
                       'uncertain=req', 'uncertain==null', 'request.specs(0).map{it.id}', 'r.commitHash!=null&&sha256(file)==r.commitHash'):
            self.assertIn(marker, self.transfers)
        self.assertEqual(1, self.transfers.count('TransferQueue.enqueue('))

    def test_reviewed_queue_controls(self):
        self.assertIn('TransferQueue.controlReviewed(ctx,row,action)', self.transfers)
        self.assertIn('RoutingPresentation.sameTransfer', self.queue)
        self.assertIn('RoutingPresentation.actions', self.queue)
        self.assertIn('RoutingPresentation.actions(r)', self.transfers)
        self.assertIn('action.review', self.transfers)

    def test_native_selection_not_implicit(self):
        self.assertIn('setSingleChoiceItems(labels.toTypedArray(),selected)', self.native)
        self.assertIn('var selected=-1', self.native)
        self.assertGreaterEqual(self.native.count('RoutingPresentation.selectedIndex'), 4)
        self.assertNotIn('checkedItemPosition.coerceIn', self.native)
        self.assertIn('if(valid()&&which!=null)', self.native)
        self.assertIn('No browser credentials or headers are shared.', self.native)
