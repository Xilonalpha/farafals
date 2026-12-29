"""Pack only frozen, development-excluded, unprotected-unchecked positive frame."""
import hashlib,json,math,sys
from pathlib import Path
import numpy as np
from scipy.optimize import milp,linprog,Bounds,LinearConstraint
from scipy.sparse import csc_matrix
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent
raw=(here/'PRIVATE_POSITIVE_FRAME_AFTER_BLIND_FILTER.json').read_bytes();assert H(raw)=='c8170e4ec2c4ecb75124f8bccde44bffb0fcebfc75acdfe64e785dc7f3c7e040'
rows=json.loads(raw);assert len(rows)==811
triples=sorted((r['tic'],tuple(a['detector']),tuple(b['detector'])) for r in rows for a in r['A_options'] for b in r['B_options']);assert len(triples)==len(set(triples))
nodes=sorted({('H',t) for t,a,b in triples}|{('A',a) for t,a,b in triples}|{('B',b) for t,a,b in triples});index={k:i for i,k in enumerate(nodes)}
rr=[];cc=[];ids=[]
for j,(t,a,b) in enumerate(triples):
 q=[index['H',t],index['A',a],index['B',b]];rr.extend(q);cc.extend([j,j,j]);ids.append(q)
A=csc_matrix((np.ones(len(rr)),(rr,cc)),shape=(len(nodes),len(triples)))
m=milp(-np.ones(len(triples)),integrality=np.ones(len(triples)),bounds=Bounds(0,1),constraints=LinearConstraint(A,np.zeros(len(nodes)),np.ones(len(nodes))),options={'time_limit':30,'mip_rel_gap':0.0})
assert m.x is not None
x=np.rint(m.x).astype(int);assert np.max(abs(m.x-x))<1e-5 and (A@x<=1).all() and (x>=0).all() and (x<=1).all();val=int(x.sum())
sol=linprog(-np.ones(len(triples)),A_ub=A,b_ub=np.ones(len(nodes)),bounds=(0,None),method='highs',options={'time_limit':10})
assert sol.success;D=1000000;w=np.ceil(np.maximum(0,-sol.ineqlin.marginals)*D).astype(np.int64)
for a,b,c in ids:
 deficit=D-int(w[a]+w[b]+w[c])
 if deficit>0:w[a]+=deficit
assert (w>=0).all() and all(int(w[a]+w[b]+w[c])>=D for a,b,c in ids)
num=int(w.sum());upper=num//D;assert val<=upper
print(json.dumps({'scope':'BLIND_FILTER_SURVIVORS_GEOMETRIC_CAPACITY_NOT_INDEPENDENT_SAMPLE','frozen_frame_sha256':H(raw),'triples':len(triples),'verified_feasible':val,'rational_dual_numerator':num,'denominator':D,'integer_upper':upper,'exact_optimum':val==upper,'solver_status':int(m.status),'protectedAccess':False,'cohort_selected_for_execution':False,'FAP':None},sort_keys=True,indent=2))
