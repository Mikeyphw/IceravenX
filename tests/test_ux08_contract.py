"""UX08 packaged navigation and stable presentation admission boundaries."""
import json
import re
import unittest
from html.parser import HTMLParser
from pathlib import Path

EXT = Path(__file__).resolve().parents[1] / 'extension'


class Surface(HTMLParser):
    def __init__(self, path):
        super().__init__()
        self.ids = []
        self.routes = []
        self.panels = []
        self.scripts = []
        self.feed(path.read_text())

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if 'id' in attrs:
            self.ids.append(attrs['id'])
        if 'data-route' in attrs:
            self.routes.append(attrs['data-route'])
        if 'data-panel' in attrs:
            self.panels.append(attrs['id'])
        if tag == 'script':
            self.scripts.append(attrs)


class WebPresentationContract(unittest.TestCase):
    def test_packaged_routes_and_module_entrypoints(self):
        for name, count in [('popup', 4), ('options', 5)]:
            with self.subTest(surface=name):
                surface = Surface(EXT / 'ui' / (name + '.html'))
                self.assertEqual(len(surface.ids), len(set(surface.ids)))
                self.assertEqual(len(surface.routes), count)
                self.assertEqual(surface.routes, surface.panels)
                self.assertIn('workspace', surface.ids)
                for script in surface.scripts:
                    self.assertEqual(script['type'], 'module')
                    self.assertRegex(script['src'], r'^\.\./build/[a-z-]+\.js$')
                    source = EXT / 'src' / (Path(script['src']).stem + '.ts')
                    self.assertTrue(source.is_file(), source)

    def test_navigation_does_not_change_sender_url(self):
        source = (EXT / 'src/workspace.ts').read_text()
        self.assertIn('history.pushState({icxRoute:next},"")', source)
        self.assertIn('history.replaceState({icxRoute:initial},"")', source)
        self.assertNotIn('location.hash', source)
        self.assertNotIn('location.href=', source)

    def test_boundaries_remain_in_browser_api(self):
        manifest = json.loads((EXT / 'manifest.json').read_text())
        self.assertNotIn('nativeMessaging', manifest.get('permissions', []))
        self.assertNotIn('management', manifest.get('permissions', []))
        self.assertNotIn('nativeMessaging', manifest.get('optional_permissions', []))
        self.assertNotIn('management', manifest.get('optional_permissions', []))
        for name in ('workspace', 'link-presentation', 'ui-review'):
            source = (EXT / 'src' / (name + '.ts')).read_text()
            self.assertIsNone(re.search(r'\b(?:fetch|eval|executeScript|sendMessage)\s*\(', source))
