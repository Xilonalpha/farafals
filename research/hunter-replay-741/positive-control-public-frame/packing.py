"""Finite metadata-only 3-way packing; report solver bounds, never identities."""
from pathlib import Path
import sys,collections,math,json
import numpy as np
from scipy.optimize import milp,Bounds,LinearConstraint
from scipy.sparse import csc_matrix
base=Path(sys.argv[1]);here=Path(__file__).parent
# Reuse the previously verified input-loading statements verbatim, not the result.
src=(here/'audit.py').read_text();marker='output={';assert src.count(marker)==1
exec(compile(src[:src.index(marker)],str(here/'audit.py'),'exec'))
plan=(here/'OPTIMIZATION_PLAN.json').read_bytes()
result={}
for label,subset,limit in [('all',[x for x in events if x[4]],30),('120-<300',[x for x in events if x[4] and x[2]=='120-<300' and x[3]!='<0.6'],10),('300-<800',[x for x in events if x[4] and x[2]=='300-<800' and x[3]!='<0.6'],10)]:
 h={x[0] for x in subset};common=sorted(h&early.keys()&late.keys())
 # Every original indexed chronological detector pair is allowed.
 triples=sorted((t,a,b) for t in common for a in early[t] for b in late[t]);assert len(triples)==len(set(triples))
 nodes=sorted({('H',t) for t,a,b in triples}|{('A',a) for t,a,b in triples}|{('B',b) for t,a,b in triples});index={k:i for i,k in enumerate(nodes)}
 rr=[];cc=[]
 for j,(t,a,b) in enumerate(triples):
  rr.extend([index['H',t],index['A',a],index['B',b]]);cc.extend([j,j,j])
 A=csc_matrix((np.ones(len(rr)),(rr,cc)),shape=(len(nodes),len(triples)))
 con=LinearConstraint(A,np.zeros(len(nodes)),np.ones(len(nodes)))
 sol=milp(-np.ones(len(triples)),integrality=np.ones(len(triples)),bounds=Bounds(0,1),constraints=con,options={'time_limit':limit,'mip_rel_gap':0.0})
 if sol.x is None:
  result[label]={'solver_status':int(sol.status),'feasible':None,'upper_bound':None,'triples':len(triples)};continue
 x=np.rint(sol.x).astype(int);assert np.max(abs(sol.x-x))<1e-5 and (A@x<=1).all() and (x>=0).all() and (x<=1).all()
 val=int(x.sum());upper=min(len(common),calc(subset)['detector_upper'])
 dual=sol.mip_dual_bound
 if dual is not None and math.isfinite(dual):upper=min(upper,math.floor(-dual+1e-6))
 assert val<=upper
 if sol.status==0:assert val==upper
 result[label]={'solver_status':int(sol.status),'triples':len(triples),'verified_feasible':val,'integer_upper_bound':upper,'exact_optimum':val==upper,'gap':None if sol.mip_gap is None else float(sol.mip_gap)}
print(json.dumps({'scope':'PUBLIC_POSITIVE_CONTROL_3WAY_PACKING_NOT_INDEPENDENCE','plan_sha256':H(plan),'result':result,'protectedAccess':False,'photometry_downloads':0,'FAP':None},sort_keys=True,indent=2))
