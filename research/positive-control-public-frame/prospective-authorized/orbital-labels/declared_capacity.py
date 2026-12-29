"""Descriptive capacity of published-sector overlap, not a coverage or eligibility gate."""
import json,hashlib,csv,io,re
from pathlib import Path
import numpy as np
from scipy.optimize import milp,linprog,Bounds,LinearConstraint
from scipy.sparse import csc_matrix
p=Path(__file__).parent;base=p.parent.parent.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'EXISTING_ONLY_PLAN.json').read_bytes())
rr=(p.parent/'PRIVATE_POSITIVE_FRAME_AFTER_BLIND_FILTER.json').read_bytes();assert H(rr)==plan['survivor_sha256'];rows=json.loads(rr)
raw=(base/'ctoi-prospective-metadata/tois.csv').read_bytes();assert H(raw)==plan['toi_sha256'];ev={(int(x['TIC ID']),x['TOI']):x for x in csv.DictReader(io.StringIO(raw.decode('utf-8-sig')))}
T=set()
for r in rows:
 for label,dep,per in r['events']:
  s=ev[r['tic'],label]['Sectors'].strip()
  if not re.fullmatch(r'[0-9]+(?:\s*[,;]\s*[0-9]+)*',s):continue
  sec={int(x) for x in re.split(r'\s*[,;]\s*',s)}
  for a in r['A_options']:
   if a['detector'][0] not in sec:continue
   for b in r['B_options']:
    if b['detector'][0] in sec:T.add((r['tic'],tuple(a['detector']),tuple(b['detector'])))
triples=sorted(T);nodes=sorted({('H',t) for t,a,b in triples}|{('A',a) for t,a,b in triples}|{('B',b) for t,a,b in triples});index={k:i for i,k in enumerate(nodes)}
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
print(json.dumps({'scope':'SAME_EVENT_DECLARED_SECTOR_OVERLAP_DIAGNOSTIC_NOT_COVERAGE_GATE','hosts_with_at_least_one_same_event_pair':len({t for t,a,b in triples}),'triples':len(triples),'verified_feasible':val,'rational_dual_numerator':num,'denominator':D,'integer_upper':upper,'exact_optimum':val==upper,'cohort_modified':False,'protectedAccess':False,'FAP':None},sort_keys=True,indent=2))
