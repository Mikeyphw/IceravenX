"""Controlled local SDK fixtures; real SDK installation remains hosted-only."""
from pathlib import Path
import os
import tempfile
import sys
import unittest
from tools import hosted_sdk, qa


class SDKVerificationTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.sdk = self.root / 'sdk'
        self.manager = self.sdk / 'cmdline-tools/22.0/bin/sdkmanager'
        self.file(self.manager, f'#!{sys.executable}\nprint("22.0")\n', 0o755)
        self.file(self.manager.parent.parent / 'source.properties', 'Pkg.Revision=22.0\n')
        self.platform = self.sdk / 'platforms/android-37.0'
        self.file(self.platform / 'source.properties', 'AndroidVersion.ApiLevel=37\nAndroidVersion.MinorApiLevel=0\nPkg.Path=platforms;android-37.0\n')
        self.file(self.platform / 'android.jar', 'controlled fixture')
        self.build = self.sdk / 'build-tools/37.0.0'
        self.file(self.build / 'source.properties', 'Pkg.Revision=37.0.0\n')
        for tool in ('aapt2', 'apksigner', 'd8', 'zipalign'):
            self.file(self.build / tool, 'controlled fixture', 0o755)
        self.env = dict(os.environ, GITHUB_ACTIONS='true', CI='true', ANDROID_HOME=str(self.sdk),
                        ANDROID_SDK_ROOT=str(self.sdk), PATH=str(self.manager.parent))

    @staticmethod
    def file(path, content, mode=0o644):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        path.chmod(mode)

    def reject(self, pattern):
        with self.assertRaisesRegex(hosted_sdk.Refused, pattern):
            hosted_sdk.verify(self.env)

    def test_verified_installed_sdk(self):
        hosted_sdk.verify(self.env)

    def test_local_refusal(self):
        self.env['CI'] = 'false'
        self.reject('hosted CI only')

    def test_missing_sdk_root(self):
        del self.env['ANDROID_HOME']
        self.reject('did not export')

    def test_inconsistent_roots(self):
        self.env['ANDROID_SDK_ROOT'] = str(self.root)
        self.reject('roots disagree')

    def test_sdkmanager_not_on_path(self):
        self.env['PATH'] = str(self.root)
        self.reject('did not add sdkmanager')

    def test_unrelated_sdkmanager(self):
        fake = self.root / 'bin/sdkmanager'
        self.file(fake, f'#!{sys.executable}\nraise SystemExit(0)\n', 0o755)
        self.env['PATH'] = str(fake.parent)
        self.reject('does not belong')

    def test_wrong_cmdline_revision(self):
        self.file(self.manager.parent.parent / 'source.properties', 'Pkg.Revision=16.0\n')
        self.reject('command-line tools revision')

    def test_wrong_platform(self):
        self.file(self.platform / 'source.properties', 'AndroidVersion.ApiLevel=36\n')
        self.reject('platform API level')

    def test_legacy_integer_directory_refused(self):
        self.platform.rename(self.sdk / 'platforms/android-37')
        self.reject('missing SDK package metadata')

    def test_other_minor_directory_refused(self):
        self.platform.rename(self.sdk / 'platforms/android-37.1')
        self.reject('missing SDK package metadata')

    def test_wrong_platform_package_identity(self):
        self.file(self.platform / 'source.properties',
                  'AndroidVersion.ApiLevel=37\nPkg.Path=platforms;android-37.1\n')
        self.reject('package identity')

    def test_wrong_minor_api_metadata(self):
        self.file(self.platform / 'source.properties',
                  'AndroidVersion.ApiLevel=37\nAndroidVersion.MinorApiLevel=1\n')
        self.reject('minor API level')

    def test_metadata_without_optional_fields(self):
        self.file(self.platform / 'source.properties', 'AndroidVersion.ApiLevel=37\n')
        hosted_sdk.verify(self.env)

    def test_missing_android_jar(self):
        (self.platform / 'android.jar').unlink()
        self.reject('android.jar missing')

    def test_wrong_build_tools(self):
        self.file(self.build / 'source.properties', 'Pkg.Revision=36.0.0\n')
        self.reject('build-tools revision')

    def test_missing_build_tool(self):
        (self.build / 'aapt2').unlink()
        self.reject('missing or non-executable')

    def test_non_executable_build_tool(self):
        (self.build / 'zipalign').chmod(0o644)
        self.reject('missing or non-executable')

    def test_sdkmanager_failure_propagates(self):
        self.file(self.manager, f'#!{sys.executable}\nraise SystemExit(127)\n', 0o755)
        self.reject('sdkmanager --version exited 127')


class SDKWorkflowTests(unittest.TestCase):
    def test_both_workflows_provision_and_check_before_gradle(self):
        for filename in qa.WORKFLOWS:
            with self.subTest(workflow=filename):
                text = (qa.ROOT / '.github/workflows' / filename).read_text()
                self.assertEqual(text.count('uses: android-actions/setup-android@be39fa834029ff78f1a44aa3bb0819b8fc2bd8fd'), 1)
                self.assertIn("cmdline-tools-version: '15859902'", text)
                self.assertIn(f"packages: '{hosted_sdk.PLATFORM_PACKAGE} build-tools;{hosted_sdk.BUILD_TOOLS}'", text)
                self.assertNotIn("platforms;android-37 ", text)
                self.assertNotIn("sdkmanager 'platforms;", text)
                self.assertLess(text.index('name: Verify exact Android source'), text.index('uses: android-actions/setup-android@'))
                self.assertLess(text.index('uses: android-actions/setup-android@'), text.index('python -B tools/hosted_sdk.py'))
                self.assertLess(text.index('python -B tools/hosted_sdk.py'), text.index('python -B tools/gradle_hosted.py'))

    def test_sdk_requirements_match_gradle(self):
        text = (qa.ROOT / 'app/build.gradle.kts').read_text()
        self.assertIn(f'compileSdk = {hosted_sdk.API_LEVEL}', text)
        self.assertIn(f'buildToolsVersion = "{hosted_sdk.BUILD_TOOLS}"', text)

    def test_required_ci24_aggregate_unchanged(self):
        text = (qa.ROOT / '.github/workflows/iceravenx-ci24.yml').read_text()
        self.assertIn('needs: [preflight, regression, jvm]', text)
        self.assertIn('python -B tools/qa.py summarize --artifacts out/artifacts --out out/summary', text)
        self.assertIn('test "$MATRIX_RESULT" = success && test "$JVM_RESULT" = success && test "$PREFLIGHT_RESULT" = success', text)
