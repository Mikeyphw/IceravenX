"""Owner-host merge gate, separate from Devtool native delivery.

Default is read-only. No admin override, auto-merge setting change, rerun or replay.
Both exact-head workflows and every job in the current attempt must pass.
"""
import argparse
import base64
import hashlib
import json
import re
import subprocess
import sys
from urllib.parse import urlencode

REPOSITORY = 'Mikeyphw/IceravenX'
WORKFLOWS = {436535242: ('IceravenX CI', 4, 'IceravenX required CI'),
             436535244: ('IceravenX CI24 (24 Shards)', 28, 'IceravenX CI24 required aggregate')}
JOB_NAMES = {
    436535242: {'Repository and component preflight', 'Core build and tests (when admitted)',
                'Web lint, tests and build (when admitted)', 'IceravenX required CI'},
    436535244: {'Exact source and foundation contract', 'Core JVM behavioral regression',
                'Web behavioral regression and XPI evidence', 'IceravenX CI24 required aggregate',
                *(f'Foundation regression / shard {i}/24' for i in range(1, 25))},
}
HEX40 = re.compile(r'[0-9a-f]{40}\Z')
HEX64 = re.compile(r'[0-9a-f]{64}\Z')


class Refused(RuntimeError):
    pass


def require(condition, message):
    if not condition:
        raise Refused(message)


def api(path):
    return json.loads(subprocess.check_output(['gh', 'api', '--method', 'GET', path], timeout=45))


def policy(api_get, ref, digest):
    row = api_get(f'repos/{REPOSITORY}/contents/config/delivery-required-ci.json?ref={ref}')
    require(row.get('encoding') == 'base64', 'Policy encoding differs')
    raw = base64.b64decode(row['content'].replace('\n', ''), validate=True)
    require(hashlib.sha256(raw).hexdigest() == digest, 'Policy digest changed')
    obj = json.loads(raw)
    expected = {'schema_version': 1, 'repository': REPOSITORY, 'base_branch': 'main',
                'event': 'pull_request', 'release_qualification': 'separate',
                'required_workflows': [{'name': n, 'workflow_id': i} for i, (n, _, _) in WORKFLOWS.items()]}
    require(obj == expected, 'Unexpected required workflow policy')
    return obj


def inspect(api_get, branch, base, tree, policy_sha):
    require(re.fullmatch(r'feature/ux[0-9]{2}-[a-z0-9-]+', branch) is not None, 'Unadmitted feature branch')
    require(HEX40.fullmatch(base) and HEX40.fullmatch(tree) and HEX64.fullmatch(policy_sha), 'Invalid exact source pins')
    prefix = f'repos/{REPOSITORY}'
    rows = api_get(prefix + '/pulls?' + urlencode({'state': 'all', 'head': f'Mikeyphw:{branch}', 'base': 'main', 'per_page': 100}))
    require(isinstance(rows, list) and len(rows) == 1, 'Missing or ambiguous matching PR')
    p = api_get(prefix + f'/pulls/{rows[0]["number"]}')
    head = p['head']['sha']
    require(HEX40.fullmatch(head) and p['head']['ref'] == branch and p['base']['ref'] == 'main' and
            p['head']['repo']['full_name'] == REPOSITORY and p['base']['repo']['full_name'] == REPOSITORY,
            'PR repository or branch mismatch')
    commit = api_get(prefix + '/git/commits/' + head)
    require(commit['sha'] == head and commit['tree']['sha'] == tree and [x['sha'] for x in commit['parents']] == [base], 'PR head is not the exact qualified postimage')
    policy(api_get, base, policy_sha)
    policy(api_get, head, policy_sha)
    if p.get('merged') is True:
        merged = api_get(prefix + '/git/commits/' + p['merge_commit_sha'])
        require(merged['tree']['sha'] == tree and [x['sha'] for x in merged['parents']] == [base, head], 'Existing merge has a different identity')
        return {'state': 'ALREADY_MERGED', 'pr': p['number'], 'head': head, 'merge': merged['sha'], 'tree': tree}
    require(p['state'] == 'open' and p['base']['sha'] == base and p.get('mergeable') is True, 'PR closed, conflicted or mergeability unknown')
    require(api_get(prefix + '/branches/main')['commit']['sha'] == base, 'Main changed; reconcile before merge')
    qualified = []
    for workflow, (name, count, _) in WORKFLOWS.items():
        runs = api_get(prefix + f'/actions/workflows/{workflow}/runs?' + urlencode({'head_sha': head, 'event': 'pull_request', 'per_page': 100}))
        require(runs.get('total_count', 101) <= 100, 'Ambiguous workflow run roster')
        matches = [r for r in runs['workflow_runs'] if r['head_sha'] == head and r['head_branch'] == branch and r['event'] == 'pull_request' and r['workflow_id'] == workflow]
        require(matches, f'{name}: no matching run')
        latest = max(matches, key=lambda r: (r['created_at'], r['id']))
        run = api_get(prefix + f'/actions/runs/{latest["id"]}')
        require(run['id'] == latest['id'] and run['head_sha'] == head and run['head_branch'] == branch and run['workflow_id'] == workflow and run['event'] == 'pull_request' and run['repository']['full_name'] == REPOSITORY and run['head_repository']['full_name'] == REPOSITORY, f'{name}: run identity differs')
        require(run['status'] == 'completed' and run['conclusion'] == 'success', f'{name}: latest attempt not successful')
        attempt = run['run_attempt']
        require(type(attempt) is int and attempt > 0, 'Missing run attempt')
        jobs = api_get(prefix + f'/actions/runs/{run["id"]}/attempts/{attempt}/jobs?per_page=100')
        require(jobs['total_count'] == count and len(jobs['jobs']) == count and
                len({j['id'] for j in jobs['jobs']}) == count and
                {j['name'] for j in jobs['jobs']} == JOB_NAMES[workflow] and
                all(j['status'] == 'completed' and j['conclusion'] == 'success' and
                    j['run_id'] == run['id'] and j['run_attempt'] == attempt and j['head_sha'] == head
                    for j in jobs['jobs']), f'{name}: incomplete, mismatched or failed attempt job roster')
        after = api_get(prefix + f'/actions/runs/{run["id"]}')
        require(all(after[k] == run[k] for k in ('head_sha', 'run_attempt', 'status', 'conclusion')), 'Run changed during inspection')
        qualified.append({'workflow': workflow, 'run': run['id'], 'attempt': attempt, 'jobs': count})
    return {'state': 'QUALIFIED', 'pr': p['number'], 'head': head, 'base': base, 'tree': tree,
            'draft': p['draft'], 'workflows': qualified}


def execute(api_get, command, branch, base, tree, policy_sha, approve=False):
    evidence = inspect(api_get, branch, base, tree, policy_sha)
    if evidence['state'] == 'ALREADY_MERGED' or not approve:
        return evidence
    if evidence['draft']:
        command(['gh', 'pr', 'ready', str(evidence['pr']), '--repo', REPOSITORY])
    again = inspect(api_get, branch, base, tree, policy_sha)
    if again['state'] == 'ALREADY_MERGED':
        return again
    require(again['pr'] == evidence['pr'] and again['head'] == evidence['head'] and again['workflows'] == evidence['workflows'] and again['draft'] is False, 'Qualification changed before merge')
    command(['gh', 'pr', 'merge', str(again['pr']), '--repo', REPOSITORY, '--merge', '--match-head-commit', again['head']])
    result = inspect(api_get, branch, base, tree, policy_sha)
    require(result['state'] == 'ALREADY_MERGED', 'Merge not yet observed; inspect before retrying')
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--branch', required=True)
    p.add_argument('--base', required=True)
    p.add_argument('--tree', required=True)
    p.add_argument('--policy-sha256', required=True)
    p.add_argument('--approve-merge', action='store_true')
    a = p.parse_args()
    try:
        subprocess.run(['gh', 'auth', 'status', '--hostname', 'github.com'], check=True, timeout=45)
        result = execute(api, lambda argv: subprocess.run(argv, check=True, timeout=120), a.branch, a.base, a.tree, a.policy_sha256, a.approve_merge)
        print(json.dumps(result, sort_keys=True))
        return 0
    except subprocess.CalledProcessError as exc:
        print('Merge operation refused or failed; inspect remote state before retrying.', file=sys.stderr)
        return exc.returncode if exc.returncode > 0 else 128-exc.returncode
    except (Refused, OSError, subprocess.TimeoutExpired, ValueError, KeyError, TypeError) as exc:
        print(f'Merge refused: {exc}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    raise SystemExit(main())
