import copy,tempfile,unittest,sys,hashlib
from pathlib import Path
import combined_fap as f
sys.path.insert(0,str(Path(__file__).resolve().parents[0])) # prior audit on PYTHONPATH via invocation
class Fixture:
 def __init__(self,root,rank=False):
  self.root=Path(root);self.p=dict(schema=f.SCHEMA,purpose=f.ENGINEERING,source_commit='a'*40,policy_sha256='b'*64,worker_entry='SYNTHETIC_TEST_ONLY',mode='TRAINED_RANK_MAX' if rank else 'FIXED_UNION',cap=.01,tail_error=.05,operating_rank=.007,
    external_plan_reference='fixture only',population_reference='fixture only',dependence_reference='fixture only',adjudication_reference='fixture only',prior_stage=None,
    counts=dict(TRAIN=5 if rank else 0,REFERENCE=150 if rank else 0,VALIDATION=3,POSITIVE=1),channels=[],targets=[])
  for ch,role in [('bls','ACTIVE'),('tls','ACTIVE'),('shadow','SHADOW')]:
   self.p['channels'].append(dict(id=ch,role=role,statistic='synthetic normalized evidence score',
        slots=[dict(id='campaign',fixed_scopes=['first'],terminal_reasons=['DONE'],skip_reasons=['REGISTERED_BRANCH_NOT_REACHED'])]))
  for split,n in self.p['counts'].items():
   for _ in range(n):
    t=len(self.p['targets'])+1
    self.p['targets'].append(dict(tic=t,split=split,block='block-'+str(t),label='SYNTHETIC_TEST_ONLY',review_reference='synthetic fixture only',review_record=self.file('review-'+str(t)),
         A=[dict(product_id=f'{t}-A',sha256=f.digest(f'{t}-A'.encode()))],B=[dict(product_id=f'{t}-B',sha256=f.digest(f'{t}-B'.encode()))]))
  self.plan_sha=f.digest(f.canonical(self.p));self.raw=self.file('SYNTHETIC_TEST_ONLY-worker-log')
  self.selection=self.file('SYNTHETIC_TEST_ONLY-pre-B-selection')
  self.dev=self.ledger('DEVELOPMENT',None)
  for t in self.p['targets']:
   if t['split'] in {'TRAIN','REFERENCE'}:
    for c in self.p['channels']:
     self.dev['entries'].append(self.entry(t,c['id'],score=1 if t['split']=='TRAIN' else 0))
  self.dev_sha=f.digest(f.canonical(self.dev))
  self.rule=f.derive(self.p,self.plan_sha,self.dev,self.dev_sha,self.root)
  self.rule_sha=f.digest(f.canonical(self.rule))
  self.val=self.ledger('VALIDATION',self.rule_sha)
  self.valid=[t for t in self.p['targets'] if t['split']=='VALIDATION']
 def file(self,name):
  p=self.root/(name+'.txt');p.write_text(name)
  return dict(file=p.name,sha256=f.digest(p.read_bytes()))
 def ledger(self,phase,rule):
  return dict(schema='SINTESYS_COMBINED_FAP_LEDGER_V1',plan_sha256=self.plan_sha,phase=phase,rule_sha256=rule,assembly_reference='fixture only',entries=[],decisions=[])
 def entry(self,t,ch,score=0,alarm=False):
  return dict(tic=t['tic'],channel=ch,slot='campaign',source_commit=self.p['source_commit'],policy_sha256=self.p['policy_sha256'],worker_entry=self.p['worker_entry'],A=t['A'],B=t['B'],status='COMPLETE',reason='DONE',scope_trace=[dict(scope='first',state='COMPLETE',expected=2,executed=2)],score=score,alarm=alarm,raw_receipt=self.raw,selection_receipt=self.selection)
 def complete(self,t,alarms=(False,False,False),scores=(0,0,0),decision=False):
  for c,a,s in zip(self.p['channels'],alarms,scores):
   self.val['entries'].append(self.entry(t,c['id'],s,a))
  self.val['decisions'].append(dict(tic=t['tic'],status='COMPLETE',alarm=decision,worker_decision_receipt=self.raw))
 def assess(self):
  return f.assess(self.p,self.plan_sha,self.dev,self.dev_sha,self.rule,self.rule_sha,self.val,f.digest(f.canonical(self.val)),self.root)
class Checks(unittest.TestCase):
 def setUp(self):self.tmp=tempfile.TemporaryDirectory()
 def tearDown(self):self.tmp.cleanup()
 def test_correlated_or_counted_once_and_missing_conservative(self):
  x=Fixture(self.tmp.name)
  x.complete(x.valid[0],alarms=(True,True,False),decision=True)
  x.complete(x.valid[1],decision=False)
  r=x.assess()
  self.assertEqual(r['counts']['VALIDATION'],dict(n=3,alarm=1,quiet=1,unresolved=1))
  self.assertFalse(r['conditional_numeric_screen_pass'])
  self.assertIsNone(r['operational_fap'])
 def test_rank_separate_training_and_ties(self):
  x=Fixture(self.tmp.name,rank=True)
  x.complete(x.valid[0],scores=(2,2,0),decision=True)
  x.complete(x.valid[1],scores=(0,0,10),decision=False) # shadow deliberately higher
  x.complete(x.valid[2],scores=(1,1,1),decision=False) # ties with training, conservative
  r=x.assess()
  self.assertEqual(r['counts']['VALIDATION'],dict(n=3,alarm=1,quiet=2,unresolved=0))
  self.assertEqual(x.rule['boundary'],'0')
  self.assertEqual(r['outcomes'][0]['rank_score'],'5/6')
  self.assertFalse(r['production_release_authorized'])
 def test_no_shadow_promotion(self):
  x=Fixture(self.tmp.name);x.complete(x.valid[0],alarms=(False,False,True),decision=True)
  with self.assertRaisesRegex(ValueError,'shadow'):x.assess()
 def test_reject_incomplete_claim_and_duplicate_invocation(self):
  x=Fixture(self.tmp.name);x.complete(x.valid[0])
  x.val['entries'][0]['scope_trace'][0]['executed']=1
  with self.assertRaisesRegex(ValueError,'unexecuted'):x.assess()
  x.val['entries'][0]['scope_trace'][0]['executed']=2
  x.val['entries'].append(copy.deepcopy(x.val['entries'][0]))
  with self.assertRaisesRegex(ValueError,'duplicate invocation'):x.assess()
 def test_wrong_worker_decision_unresolved(self):
  x=Fixture(self.tmp.name);x.complete(x.valid[0],alarms=(True,False,False),decision=False)
  r=x.assess();self.assertEqual(r['counts']['VALIDATION']['unresolved'],3)
 def test_split_overlap_or_reused_products_rejected(self):
  x=Fixture(self.tmp.name)
  x.p['targets'][1]['block']=x.p['targets'][0]['block'].upper()
  with self.assertRaisesRegex(ValueError,'dependence block'):f.validate_plan(x.p)
  x.p['targets'][1]['block']='restored'
  x.p['targets'][1]['A']=x.p['targets'][0]['A']
  with self.assertRaisesRegex(ValueError,'product'):f.validate_plan(x.p)
 def test_leakage_and_missing_reference_rejected(self):
  x=Fixture(self.tmp.name,rank=True)
  d=copy.deepcopy(x.dev);d['entries'].append(x.entry(x.valid[0],'bls'))
  with self.assertRaisesRegex(ValueError,'split leakage'):f.derive(x.p,x.plan_sha,d,x.dev_sha,x.root)
  d=copy.deepcopy(x.dev);d['entries'].pop()
  with self.assertRaisesRegex(ValueError,'incomplete training'):f.derive(x.p,x.plan_sha,d,x.dev_sha,x.root)
 def test_invalid_frozen_rule_and_digest(self):
  x=Fixture(self.tmp.name,rank=True)
  x.rule['boundary']='1'
  with self.assertRaisesRegex(ValueError,'rule changed'):x.assess()
 def test_artifact_tampering(self):
  x=Fixture(self.tmp.name);x.complete(x.valid[0])
  (x.root/x.raw['file']).write_text('tampered')
  with self.assertRaisesRegex(ValueError,'hash mismatch'):x.assess()
 def test_no_label_transfer(self):
  x=Fixture(self.tmp.name)
  x.p['purpose']=f.ADJUDICATED # not permitted to relabel engineering data
  with self.assertRaisesRegex(ValueError,'nonadjudicated'):f.validate_plan(x.p)
 def test_policy_skip_explicit_and_unresolved_remains(self):
  x=Fixture(self.tmp.name);x.complete(x.valid[0])
  r=x.val['entries'][0]
  r.update(status='POLICY_SKIP',reason='NETWORK_FAILURE',scope_trace=[],score=None,alarm=None,selection_receipt=None)
  with self.assertRaisesRegex(ValueError,'unregistered skip'):x.assess()
  r['reason']='REGISTERED_BRANCH_NOT_REACHED'
  self.assertEqual(x.assess()['counts']['VALIDATION']['quiet'],1)
 def test_conservative_rank_boundary_exhaustive_with_ties(self):
  import itertools
  # Enumerate all score vectors over three values, then each held-out position.
  # For strict > kth-largest reference, at most k of n+1 positions can reject.
  for values in itertools.product(range(3),repeat=5):
   for k in range(1,5):
    events=sum(value>sorted(values[:i]+values[i+1:])[-k] for i,value in enumerate(values))
    self.assertLessEqual(events,k)
 def test_0p1_adjudicated_requires_prior_external_reference(self):
  x=Fixture(self.tmp.name);x.p['purpose']=f.ADJUDICATED;x.p['cap']=.001;x.p['operating_rank']=.0007
  with self.assertRaisesRegex(ValueError,'approved 1%'):f.validate_plan(x.p)
 def test_0p1_prior_overlap_rejected(self):
  x=Fixture(self.tmp.name)
  targets={t['tic']:t for t in x.p['targets']}
  t=x.valid[0]
  prior=dict(schema='SINTESYS_COMBINED_FAP_ASSESSMENT_V1',cap=.01,source_commit=x.p['source_commit'],
       policy_sha256=x.p['policy_sha256'],worker_entry=x.p['worker_entry'],conditional_numeric_screen_pass=True,
       roster_tics=[t['tic']],roster_blocks=[],roster_product_hashes=[])
  path=x.root/'prior-synthetic.json';path.write_bytes(f.canonical(prior))
  x.p['prior_stage']=dict(artifact=dict(file=path.name,sha256=f.digest(path.read_bytes())),external_approval_reference='synthetic only')
  with self.assertRaisesRegex(ValueError,'reuses'):f.check_prior_stage(x.p,targets,x.root)
 def test_malformed_pinned_json(self):
  p=Path(self.tmp.name)/'bad.json';p.write_text('{"a":1,"a":2}')
  with self.assertRaisesRegex(ValueError,'duplicate JSON key'):f.load_pinned(p,f.digest(p.read_bytes()))
  p.write_text('{"a":NaN}')
  with self.assertRaisesRegex(ValueError,'nonfinite'):f.load_pinned(p,f.digest(p.read_bytes()))
if __name__=='__main__':unittest.main()
