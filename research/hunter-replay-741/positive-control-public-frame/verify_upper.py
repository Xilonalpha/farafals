"""Independent rational dual cover for geometry-only packing upper bound."""
from pathlib import Path
import math,sys,json
import numpy as np
from scipy.optimize import linprog
from scipy.sparse import csc_matrix
base=Path(sys.argv[1]);here=Path(__file__).parent
src=(here/'audit.py').read_text();exec(compile(src[:src.index('output={')],str(here/'audit.py'),'exec'))
expected=json.loads((here/'PACKING.json').read_text())['result']
out={}
for label,subset in [('all',[x for x in events if x[4]]),('120-<300',[x for x in events if x[4] and x[2]=='120-<300' and x[3]!='<0.6']),('300-<800',[x for x in events if x[4] and x[2]=='300-<800' and x[3]!='<0.6'])]:
 h={x[0] for x in subset};common=sorted(h&early.keys()&late.keys())
 triples=sorted((t,a,b) for t in common for a in early[t] for b in late[t]);nodes=sorted({('H',t) for t,a,b in triples}|{('A',a) for t,a,b in triples}|{('B',b) for t,a,b in triples});index={k:i for i,k in enumerate(nodes)}
 rr=[];cc=[];ids=[]
 for j,(t,a,b) in enumerate(triples):
  q=[index['H',t],index['A',a],index['B',b]];rr.extend(q);cc.extend([j,j,j]);ids.append(q)
 A=csc_matrix((np.ones(len(rr)),(rr,cc)),shape=(len(nodes),len(triples)))
 # Dual certificate: nonnegative weights on all resource constraints, each triple sum >=1.
 sol=linprog(-np.ones(len(triples)),A_ub=A,b_ub=np.ones(len(nodes)),bounds=(0,None),method='highs',options={'time_limit':10})
 if not sol.success:out[label]={'lp_status':int(sol.status),'dual_verified':False};continue
 D=1000000;w=np.ceil(np.maximum(0,-sol.ineqlin.marginals)*D).astype(np.int64)
 # Protect against tiny floating error using a deterministic integer adjustment on each violated triple.
 for a,b,c in ids:
  deficit=D-int(w[a]+w[b]+w[c])
  if deficit>0:w[a]+=deficit
 assert (w>=0).all() and all(int(w[a]+w[b]+w[c])>=D for a,b,c in ids)
 numerator=int(w.sum());upper=numerator//D;lower=expected[label]['verified_feasible'];assert lower<=upper
 out[label]={'lp_status':int(sol.status),'dual_verified':True,'rational_dual_numerator':numerator,'denominator':D,'integer_upper':upper,'verified_feasible':lower,'independent_optimum_certificate':upper==lower,'checked_triples':len(triples),'nonzero_dual_weights':int(np.count_nonzero(w))}
print(json.dumps({'scope':'PUBLIC_POSITIVE_CONTROL_RESOURCE_DUAL_CERTIFICATE_NOT_INDEPENDENCE','result':out,'protectedAccess':False,'FAP':None},sort_keys=True,indent=2))
