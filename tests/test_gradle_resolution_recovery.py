"""Behavioral tests for the hosted-only configuration retry, no Gradle invocation."""
import contextlib
import io
import json
import os
import stat
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import gradle_hosted as gradle

FAILURE = '\n'.join((
    'FAILURE: Build failed with an exception.',
    '* What went wrong:',
    gradle.COMPOSE_RESOLUTION,
    '- Plugin Repositories (' + gradle.COMPOSE_ARTIFACT + ')',
    'BUILD FAILED in 21s',
)) + '\n'


class ResolutionRecovery(unittest.TestCase):
    def exercise(self, responses):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            program = root / 'fake-gradle'
            count = root / 'count'
            program.write_text(f'#!{sys.executable}\n' + '''import json, os, pathlib, sys
p = pathlib.Path(os.environ['FIXTURE_COUNT'])
index = int(p.read_text()) if p.exists() else 0
p.write_text(str(index+1))
assert sys.argv[1:] == ['--no-daemon','--console=plain'] + (['--refresh-dependencies'] if index else []) + [':app:testDebugUnitTest',':app:lintDebug',':app:assembleDebug']
code, output = json.loads(os.environ['FIXTURE_RESPONSES'])[index]
print(output, end='')
sys.exit(code)
''')
            program.chmod(stat.S_IRUSR | stat.S_IWUSR | stat.S_IXUSR)
            out = io.StringIO()
            with patch.object(gradle.time, 'sleep') as sleep, contextlib.redirect_stdout(out):
                rc = gradle.run_gradle(program, [':app:testDebugUnitTest', ':app:lintDebug', ':app:assembleDebug'],
                                       dict(os.environ, FIXTURE_COUNT=str(count), FIXTURE_RESPONSES=json.dumps(responses)))
            return rc, int(count.read_text()), [x.args[0] for x in sleep.call_args_list], out.getvalue()

    def test_success_is_not_retried(self):
        self.assertEqual(self.exercise([(0, 'BUILD SUCCESSFUL\n')])[:3], (0, 1, []))

    def test_transient_resolution_retries_exact_invocation_and_retains_failure(self):
        code, count, waits, log = self.exercise([(1, FAILURE), (0, 'BUILD SUCCESSFUL\n')])
        self.assertEqual((code, count, waits), (0, 2, [15]))
        self.assertIn(FAILURE, log)
        self.assertIn('BUILD SUCCESSFUL', log)

    def test_permanent_failure_exhausts_budget(self):
        code, count, waits, log = self.exercise([(1, FAILURE)] * 3)
        self.assertEqual((code, count, waits), (1, 3, [15, 30]))
        self.assertEqual(log.count(FAILURE), 3)

    def test_tasks_started_refuses_replay(self):
        for task in ('compileDebugKotlin', 'testDebugUnitTest', 'lintDebug'):
            with self.subTest(task=task):
                self.assertEqual(self.exercise([(1, f'> Task :app:{task} FAILED\n' + FAILURE)])[:3], (1, 1, []))

    def test_unrelated_failure_not_retried(self):
        for log in (FAILURE.replace('2.4.21', '2.4.20'), FAILURE.replace(gradle.COMPOSE_ARTIFACT, 'unrelated error'),
                    FAILURE.replace(gradle.COMPOSE_RESOLUTION, 'Java compilation failed'),
                    FAILURE + '* What went wrong:\nAnother failure\n',
                    FAILURE.replace('BUILD FAILED', 'Unknown status'), FAILURE + 'BUILD SUCCESSFUL\n'):
            with self.subTest(log=log):
                self.assertEqual(self.exercise([(1, log)])[:3], (1, 1, []))

    def test_second_nonresolution_failure_preserved(self):
        self.assertEqual(self.exercise([(1, FAILURE), (7, 'unexpected failure\n')])[:3], (7, 2, [15]))

    def test_root_classpath_metadata_failure_refreshes(self):
        failure = '\n'.join((
            'FAILURE: Build failed with an exception.', '* What went wrong:',
            gradle.ROOT_CONFIGURATION, gradle.CLASSPATH_RESOLUTION,
            '   ' + gradle.CLASSPATH_MISSING[0], 'BUILD FAILED in 19s',
        )) + '\n'
        code, count, waits, log = self.exercise([(1, failure), (0, 'BUILD SUCCESSFUL\n')])
        self.assertEqual((code, count, waits), (0, 2, [15]))
        self.assertIn(failure, log)
        self.assertIn('refreshing dependency metadata', log)
        self.assertEqual(self.exercise([(1, failure)] * 3)[:3], (1, 3, [15, 30]))
        for bad in (
            failure.replace(gradle.CLASSPATH_RESOLUTION, '> Could not resolve configuration debugRuntimeClasspath.'),
            failure.replace(gradle.ROOT_CONFIGURATION, "A problem occurred configuring root project 'Other'."),
            failure.replace(gradle.CLASSPATH_MISSING[0], '> Could not find example:unknown:1.0.'),
            failure.replace('BUILD FAILED', '   > Dependency verification failed\nBUILD FAILED'),
            failure.replace('BUILD FAILED', '   > PKIX path building failed\nBUILD FAILED'),
            '> Task :app:lintDebug FAILED\n' + failure,
        ):
            with self.subTest(log=bad):
                self.assertEqual(self.exercise([(1, bad)])[:3], (1, 1, []))

    def test_marker_integrity_failure_not_retried(self):
        failure = FAILURE.replace('BUILD FAILED', '   > Checksum mismatch\nBUILD FAILED')
        self.assertEqual(self.exercise([(1, failure)])[:3], (1, 1, []))

    def test_ambiguous_exit_not_retried(self):
        self.assertEqual(self.exercise([(2, FAILURE)])[:3], (2, 1, []))
