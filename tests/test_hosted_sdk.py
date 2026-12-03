"""Controlled local SDK fixtures; real SDK installation remains hosted-only."""
import os
import sys
import tempfile
import unittest
from pathlib import Path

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
        self.platform = self.sdk / 'platforms/android-37.1'
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major>',
                     '<type-details><api-level>37.1</api-level></type-details>')
        self.file(self.platform / 'source.properties', 'AndroidVersion.ApiLevel=37.1\nPkg.Revision=2\n')
        self.file(self.platform / 'android.jar', 'controlled fixture')
        self.build = self.sdk / 'build-tools/36.0.0'
        self.package(self.build, 'build-tools;36.0.0', '<major>36</major><minor>0</minor><micro>0</micro>')
        for tool in ('aapt2', 'apksigner', 'd8', 'zipalign'):
            self.file(self.build / tool, 'controlled fixture', 0o755)
        self.env = dict(os.environ, GITHUB_ACTIONS='true', CI='true', ANDROID_HOME=str(self.sdk),
                        ANDROID_SDK_ROOT=str(self.sdk), PATH=str(self.manager.parent))

    @staticmethod
    def file(path, content, mode=0o644):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        path.chmod(mode)

    def package(self, path, package, revision, details=''):
        self.file(path / 'package.xml',
                  '<ns:repository xmlns:ns="http://schemas.android.com/repository/android/common/02">'
                  f'<localPackage path="{package}" obsolete="false">{details}'
                  f'<revision>{revision}</revision></localPackage></ns:repository>')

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
        self.package(self.platform, 'platforms;android-36.0', '<major>2</major>')
        self.reject('package identity')

    def test_legacy_integer_directory_refused(self):
        self.platform.rename(self.sdk / 'platforms/android-37')
        self.reject('missing or unsafe SDK package')

    def test_other_minor_directory_refused(self):
        self.platform.rename(self.sdk / 'platforms/android-37.0')
        self.reject('missing or unsafe SDK package')

    def test_wrong_platform_package_identity(self):
        self.package(self.platform, 'platforms;android-37.0', '<major>2</major>')
        self.reject('package identity')

    def test_wrong_minor_api_metadata(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major>',
                     '<type-details><api-level>37</api-level><minor-api-level>0</minor-api-level></type-details>')
        self.reject('minor-api-level')

    def test_wrong_full_api_metadata(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major>',
                     '<type-details><api-level>37.0</api-level></type-details>')
        self.reject('api-level')

    def test_metadata_without_optional_fields(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major>')
        (self.platform / 'source.properties').unlink()
        hosted_sdk.verify(self.env)

    def test_split_api_metadata(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major>',
                     '<type-details><api-level>37</api-level><minor-api-level>1</minor-api-level></type-details>')
        hosted_sdk.verify(self.env)

    def test_future_minor_rejected(self):
        self.package(self.platform, 'platforms;android-37.2', '<major>2</major>')
        self.reject('package identity')

    def test_conflicting_full_and_split_api_metadata(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major>',
                     '<type-details><api-level>37.1</api-level><minor-api-level>0</minor-api-level></type-details>')
        self.reject('minor-api-level')

    def test_historical_source_properties_not_authoritative(self):
        self.file(self.platform / 'source.properties', 'AndroidVersion.ApiLevel=37\nPkg.Revision=2\n')
        hosted_sdk.verify(self.env)

    def test_preview_revision_refused(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major><preview>1</preview>')
        self.reject('unsupported SDK package revision')

    def test_wrong_revision_refused(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>0</major>')
        self.reject('invalid SDK package revision')

    def test_duplicate_revision_refused(self):
        self.package(self.platform, hosted_sdk.PLATFORM_PACKAGE, '<major>2</major><major>3</major>')
        self.reject('invalid SDK package revision')

    def test_missing_xml_refused(self):
        (self.platform / 'package.xml').unlink()
        self.reject('missing or unsafe SDK package metadata')

    def test_duplicate_package_refused(self):
        self.file(self.platform / 'package.xml', '<repository><localPackage/><localPackage/></repository>')
        self.reject('package identity')

    def test_malformed_xml_refused(self):
        self.file(self.platform / 'package.xml', '<repository>')
        self.reject('invalid SDK package XML')

    def test_xml_entity_refused(self):
        self.file(self.platform / 'package.xml', '<!DOCTYPE x [<!ENTITY y "x">]><x/>')
        self.reject('unsafe SDK XML')

    def test_symlinked_metadata_refused(self):
        xml = self.platform / 'package.xml'
        other = self.root / 'external.xml'
        xml.rename(other)
        xml.symlink_to(other)
        self.reject('missing or unsafe SDK package metadata')

    def test_missing_android_jar(self):
        (self.platform / 'android.jar').unlink()
        self.reject('android.jar missing')

    def test_wrong_build_tools(self):
        self.package(self.build, 'build-tools;36.0.0', '<major>37</major>')
        self.reject('unexpected SDK package revision')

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
        self.assertIn('compileSdk {', text)
        self.assertIn(f'version = release({hosted_sdk.API_LEVEL}) {{ minorApiLevel = {hosted_sdk.MINOR_API_LEVEL} }}', text)
        self.assertNotIn('compileSdk = ', text)
        self.assertIn(f'buildToolsVersion = "{hosted_sdk.BUILD_TOOLS}"', text)

    def test_compose_aar_minimum_and_android_runtime_bounds(self):
        text = (qa.ROOT / 'app/build.gradle.kts').read_text()
        self.assertEqual((hosted_sdk.API_LEVEL, hosted_sdk.MINOR_API_LEVEL), ('37', '1'))
        self.assertIn('minSdk = 26', text)
        self.assertIn('targetSdk = 36', text)
        for dependency in ('androidx.compose.foundation:foundation:1.13.0',
                           'androidx.compose.ui:ui:1.13.0',
                           'androidx.compose.material3:material3:1.5.0'):
            self.assertIn(dependency, text)
        for filename in qa.WORKFLOWS:
            workflow = (qa.ROOT / '.github/workflows' / filename).read_text()
            self.assertNotIn('platforms;android-37.0', workflow)
            self.assertIn(':app:testDebugUnitTest', workflow)
        self.assertNotIn('android.suppressUnsupportedCompileSdk',
                         (qa.ROOT / 'gradle.properties').read_text())

    def test_supported_toolchain_pins(self):
        from tools import gradle_hosted
        self.assertEqual(gradle_hosted.VERSION, '9.5.0')
        self.assertEqual(gradle_hosted.SHA256, '553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746')
        text = (qa.ROOT / 'build.gradle.kts').read_text()
        self.assertIn('id("com.android.application") version "9.3.1"', text)
        self.assertIn('id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"', text)

    def test_required_ci24_aggregate_unchanged(self):
        text = (qa.ROOT / '.github/workflows/iceravenx-ci24.yml').read_text()
        self.assertIn('needs: [preflight, regression, jvm, web]', text)
        self.assertIn('test "$WEB_STATE" = active && test "$WEB_RESULT" = success', text)
        self.assertIn('python -B tools/qa.py summarize --artifacts out/artifacts --out out/summary', text)
        self.assertIn('test "$MATRIX_RESULT" = success && test "$JVM_RESULT" = success && test "$PREFLIGHT_RESULT" = success', text)
