"""Exact owner merge gate: fake transport; never a remote mutation in tests."""
import base64
import copy
import hashlib
import unittest
from pathlib import Path

from tools import merge_qualified as m

BASE = 'a' * 40
HEAD = 'b' * 40
TREE = 'c' * 40
MERGE = 'd' * 40
BRANCH = 'feature/ux07-appearance'
RAW = (Path(__file__).resolve().parents[1] / 'config/delivery-required-ci.json').read_bytes()
PIN = hashlib.sha256(RAW).hexdigest()
REPO = {'full_name': m.REPOSITORY}


class Fake:
    def __init__(self):
        self.pr = {'number': 16, 'state': 'open', 'merged': False, 'draft': True, 'mergeable': True,
                   'head': {'sha': HEAD, 'ref': BRANCH, 'repo': REPO},
                   'base': {'sha': BASE, 'ref': 'main', 'repo': REPO}}
        self.calls = []
        self.main = BASE
        self.tree = TREE
        self.failure = None
        self.missing_shard = False
        self.changed_attempt = False
        self.reads = {}
        self.bad_policy = False
        self.bad_job = False

    def api(self, path):
        p = path.removeprefix('repos/' + m.REPOSITORY + '/')
        if p.startswith('pulls?'):
            return [{'number': 16}]
        if p == 'pulls/16':
            return copy.deepcopy(self.pr)
        if p.startswith('contents/'):
            return {'encoding': 'base64', 'content': base64.b64encode(RAW + (b' ' if self.bad_policy else b'')).decode()}
        if p == 'git/commits/' + HEAD:
            return {'sha': HEAD, 'tree': {'sha': self.tree}, 'parents': [{'sha': BASE}]}
        if p == 'git/commits/' + MERGE:
            return {'sha': MERGE, 'tree': {'sha': TREE}, 'parents': [{'sha': BASE}, {'sha': HEAD}]}
        if p == 'branches/main':
            return {'commit': {'sha': self.main}}
        if p.startswith('actions/workflows/'):
            workflow = int(p.split('/')[2]); row = self.run(workflow)
            return {'total_count': 1, 'workflow_runs': [row]}
        if p.startswith('actions/runs/'):
            workflow = int(p.split('/')[2]); row = self.run(workflow)
            if '/jobs?' not in p:
                self.reads[workflow] = self.reads.get(workflow, 0) + 1
                if self.changed_attempt and self.reads[workflow] == 2:
                    row['run_attempt'] = 2
                return row
            names = sorted(m.JOB_NAMES[workflow])
            if workflow == 436535244 and self.missing_shard:
                names[names.index('Foundation regression / shard 1/24')] = 'Unexpected'
            return {'total_count': len(names), 'jobs': [
                {'id': i, 'name': name, 'status': 'completed', 'conclusion': 'success',
                 'run_id': workflow, 'run_attempt': 2 if self.bad_job else 1, 'head_sha': HEAD}
                for i, name in enumerate(names)]}
        raise AssertionError(p)

    def run(self, workflow):
        return {'id': workflow, 'workflow_id': workflow, 'head_sha': HEAD, 'head_branch': BRANCH,
                'event': 'pull_request', 'created_at': '2026-12-03T00:00:00Z', 'run_attempt': 1,
                'status': 'completed', 'conclusion': 'failure' if self.failure == workflow else 'success',
                'repository': REPO, 'head_repository': REPO}

    def command(self, argv):
        self.calls.append(argv)
        if argv[2] == 'ready':
            self.pr['draft'] = False
        elif argv[2] == 'merge':
            self.pr.update(merged=True, state='closed', merge_commit_sha=MERGE)
        else:
            raise AssertionError(argv)

    def run_gate(self, approve=False):
        return m.execute(self.api, self.command, BRANCH, BASE, TREE, PIN, approve)


class MergeGateTests(unittest.TestCase):
    def test_default_read_only(self):
        f = Fake(); self.assertEqual('QUALIFIED', f.run_gate()['state']); self.assertEqual([], f.calls)

    def test_full_success_and_no_replay(self):
        f = Fake(); self.assertEqual('ALREADY_MERGED', f.run_gate(True)['state']); self.assertEqual(2, len(f.calls))
        self.assertEqual(['--merge', '--match-head-commit', HEAD], f.calls[1][-3:]); self.assertNotIn('--admin', f.calls[1])
        self.assertEqual('ALREADY_MERGED', f.run_gate(True)['state']); self.assertEqual(2, len(f.calls))

    def test_ready_pr_only_merges(self):
        f = Fake(); f.pr['draft'] = False; f.run_gate(True); self.assertEqual(1, len(f.calls))

    def test_refusals_are_nonmutating(self):
        for key, value in [('main', 'e' * 40), ('tree', 'e' * 40), ('failure', 436535242), ('failure', 436535244), ('missing_shard', True), ('changed_attempt', True), ('bad_policy', True), ('bad_job', True)]:
            with self.subTest(key=key, value=value):
                f = Fake(); setattr(f, key, value)
                with self.assertRaises(m.Refused): f.run_gate(True)
                self.assertEqual([], f.calls)

    def test_conflict(self):
        f = Fake(); f.pr['mergeable'] = False
        with self.assertRaises(m.Refused): f.run_gate(True)
        self.assertEqual([], f.calls)
