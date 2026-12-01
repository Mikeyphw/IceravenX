import copy
import tempfile
from pathlib import Path
import unittest
from tools import qa


def policy():
    return {'schema_version':1,'repository':qa.REPOSITORY,'base_branch':'main','event':'pull_request','release_qualification':'separate','required_workflows':[{'name':n,'workflow_id':i} for i,n in enumerate(qa.WORKFLOWS.values(),1)]}

class PolicyTests(unittest.TestCase):
    def test_valid(self): self.assertEqual(qa.valid_policy(policy()),policy())
    def reject_field(self,key,value):
        x=policy(); x[key]=value
        with self.assertRaises(qa.GateError): qa.valid_policy(x)
    def test_wrong_repo(self): self.reject_field('repository','elsewhere/project')
    def test_wrong_branch(self): self.reject_field('base_branch','dev')
    def test_wrong_event(self): self.reject_field('event','push')
    def test_release_claim(self): self.reject_field('release_qualification','accepted')
    def test_unknown_schema(self): self.reject_field('schema_version',2)
    def test_boolean_schema(self): self.reject_field('schema_version',True)
    def test_missing_row(self): self.reject_field('required_workflows',policy()['required_workflows'][:1])
    def test_duplicate_id(self):
        x=policy()['required_workflows']; x[1]['workflow_id']=x[0]['workflow_id']; self.reject_field('required_workflows',x)
    def test_zero_id(self):
        x=policy()['required_workflows']; x[0]['workflow_id']=0; self.reject_field('required_workflows',x)
    def test_string_id(self):
        x=policy()['required_workflows']; x[0]['workflow_id']='123'; self.reject_field('required_workflows',x)
    def test_boolean_id(self):
        x=policy()['required_workflows']; x[0]['workflow_id']=True; self.reject_field('required_workflows',x)
    def test_unknown_workflow(self):
        x=policy()['required_workflows']; x[0]['name']='Other'; self.reject_field('required_workflows',x)

class ComponentsTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup); self.root=Path(self.tmp.name)
        self.state={'schema_version':1,'core':'planned','web':'planned'}
    def test_planned(self): self.assertEqual(qa.check_components(self.root,self.state),self.state)
    def test_planned_core_source(self):
        (self.root/'app').mkdir()
        with self.assertRaises(qa.GateError): qa.check_components(self.root,self.state)
    def test_planned_gradle_wrapper(self):
        (self.root/'gradlew').touch()
        with self.assertRaises(qa.GateError): qa.check_components(self.root,self.state)
    def test_planned_extension_source(self):
        (self.root/'extension').mkdir()
        with self.assertRaises(qa.GateError): qa.check_components(self.root,self.state)
    def test_active_core_missing(self):
        self.state['core']='active'
        with self.assertRaises(qa.GateError): qa.check_components(self.root,self.state)
    def test_active_web_missing(self):
        self.state['web']='active'
        with self.assertRaises(qa.GateError): qa.check_components(self.root,self.state)
    def test_invalid_state(self):
        self.state['web']='done'
        with self.assertRaises(qa.GateError): qa.component_state(self.state)
    def test_unknown_component(self):
        self.state['extra']='planned'
        with self.assertRaises(qa.GateError): qa.component_state(self.state)

class ShardTests(unittest.TestCase):
    def setUp(self):
        self.ids=[f'case-{i:03}' for i in range(55)]
        self.identity={'source_sha':'fixture','run_id':1,'run_attempt':1}
        self.rows={i:{'schema_version':1,'identity':self.identity.copy(),'shard':i,'tests':qa.assigned(self.ids,i),'status':'PASS','ran':len(qa.assigned(self.ids,i)),'failures':0,'errors':0,'skips':0,'expected_failures':0,'unexpected_successes':0} for i in range(1,25)}
    def reject(self):
        with self.assertRaises(qa.GateError): qa.verify_receipts(self.ids,self.identity,self.rows)
    def test_complete(self): self.assertEqual(qa.verify_receipts(self.ids,self.identity,self.rows),len(self.ids))
    def test_deterministic(self): self.assertEqual(qa.assigned(self.ids,4),qa.assigned(reversed(self.ids),4))
    def test_empty_shards_refused(self):
        with self.assertRaises(qa.GateError): qa.assigned(self.ids[:20],1)
    def test_duplicate_ids_refused(self):
        with self.assertRaises(qa.GateError): qa.assigned(self.ids+[self.ids[0]],1)
    def test_invalid_shard_refused(self):
        with self.assertRaises(qa.GateError): qa.assigned(self.ids,25)
    def test_missing_shard(self): self.rows.pop(24); self.reject()
    def test_extra_shard(self): self.rows[25]=self.rows[24]; self.reject()
    def test_wrong_source(self): self.rows[2]['identity']['source_sha']='other'; self.reject()
    def test_wrong_attempt(self): self.rows[2]['identity']['run_attempt']=2; self.reject()
    def test_wrong_shard(self): self.rows[2]['shard']=3; self.reject()
    def test_failed_shard(self): self.rows[2]['status']='FAIL'; self.reject()
    def test_skipped_case(self): self.rows[2]['skips']=1; self.reject()
    def test_missing_case(self): self.rows[2]['tests'].pop(); self.reject()
    def test_wrong_count(self): self.rows[2]['ran']-=1; self.reject()
    def test_error_case(self): self.rows[2]['errors']=1; self.reject()
    def test_expected_failure(self): self.rows[2]['expected_failures']=1; self.reject()
    def test_duplicate_case(self): self.rows[2]['tests'].append(self.rows[1]['tests'][0]); self.reject()

class RepositoryTests(unittest.TestCase):
    def test_real_repository_contract(self): qa.check_repo(qa.ROOT)
