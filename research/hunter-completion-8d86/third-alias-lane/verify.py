"""Independent original fixed-epoch phase controls, preserving short-circuit prefix."""
import hashlib,json,struct,sys
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
repo=here.parent/'exactrepo/research/hunter-completion-8d86';sys.path.insert(0,str(repo))
import audit_pairs
assert H(Path(audit_pairs.__file__).read_bytes())=='4bc38fbee8652c57f52cf3e84f564b9ebd1a68901af4dcf1da5d3bc3328aa661'
from physical import sector
pd=(here/'PLAN.json').read_bytes();assert H(pd)=='c79c1ead3ced4f71f96c18e0b48b724d77fc7baaeaecc3b471bebe67ad1865ea';p=json.loads(pd)
kr=(here/'KOTLIN.json').read_bytes();k=json.loads(kr);assert len(k['rows'])==len(p['rows'])==4
series={}
for q in p['series']:
 b=(here.parent/'morphology-lanes'/q['filename']).read_bytes();n=struct.unpack('>i',b[:4])[0];assert H(b)==q['seriesSha256'] and n==q['rows'] and len(b)==4+24*n
 series[q['tic'],q['pass'],q['side']]=np.frombuffer(b,dtype='>f8',offset=4).reshape(n,3).astype(float).T
counts=dict(actual=0,counterfactual=0,phase_windows=0,all_matches=0);records=[]
for i,(q,r) in enumerate(zip(p['rows'],k['rows'],strict=True)):
 assert r['index']==i
 if not q['reached']:
  assert r['result'] is None and r['status']=='ORIGINAL_NOT_REACHED_NOT_REPLAYED';records.append(dict(index=i,tic=q['tic'],lane=q['lane'],originallyReached=False));continue
 P,T,D=q['geometry'];passno=q['pass_number'];depth=q['depth'];active=True;prefix=0
 for n,x in enumerate(r['tests']):
  side=('FITS_A','FITS_B')[n//2];t=(T+P/3,T+2*P/3)[n%2];assert (side,t)==(x['side'],x['epoch'])
  b=series[q['tic'],passno,side];box=dict(periodDays=P,epochBtjd=t,durationHours=D,depthPpm=depth*1e6)
  cov,sup=sector(b,box,0);controls=[sector(b,box,z) for z in (.25,.5,.75)]
  hit=max(c[1] for c in controls)
  if cov==0:status='NO_COVERAGE'
  elif hit>0:status='CONTROL_ALERT'
  elif any(c[0]==0 for c in controls):status='CONTROL_UNCOVERED'
  elif sup==0:status='NOT_RECOVERED'
  elif sup<cov:status='PARTIAL'
  elif sup==1:status='ONE_EVENT'
  else:status='REPEATED'
  repeat=(status=='REPEATED' and cov>= (3 if passno==1 else 4) and sup==cov and all(a>0 for a,b in controls) and hit==0)
  assert (cov,sup,hit,status,repeat)==(x['covered'],x['supported'],x['control'],x['status'],x['passesRepeat']),(i,n,x,(cov,sup,hit,status,repeat))
  assert controls==[(c['covered'],c['hits']) for c in x['controls']]
  assert active==x['actuallyReachedInOriginalPrefix']
  if active:prefix+=1;counts['actual']+=1
  else:counts['counterfactual']+=1
  active=active and repeat;counts['phase_windows']+=4;counts['all_matches']+=1
 assert prefix==r['actualOffsetCalls'] and active==r['result']==q['worker_result']
 records.append(dict(index=i,tic=q['tic'],lane=q['lane'],originallyReached=True,actualCalls=prefix,workerResult=active,firstFailure=r['tests'][prefix-1]))
out=dict(scope='ACTUAL_THIRD_ALIAS_PREFIX_AND_SEPARATE_DIAGNOSTIC_NOT_CALIBRATION',plan_sha256=H(pd),kotlin_sha256=H(kr),counts=counts,records=records,calibrationEligible=False,protectedAccess=False,fap=None)
(here/'RESULT.json').write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n');print(json.dumps(out,sort_keys=True))
