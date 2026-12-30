"""Close actual geometry-witness gaps using exact branching; no photometry or protected data."""
import contextlib,io,json,hashlib,collections,functools
from pathlib import Path
from fractions import Fraction as F
import numpy as np
from scipy.optimize import milp,LinearConstraint,Bounds
from scipy.sparse import csr_matrix
P=Path(__file__).parent
with contextlib.redirect_stdout(io.StringIO()):import audit as a
baseline=json.loads((P/'RESULT.json').read_text())
assert len(a.pairs)==baseline['all_paired_geometry']['pairs']
def solve(rows,ordinary):
 triples=sorted({(t,x,y)for t,x,y,*_ in rows});assert len(triples)==len(rows)
 # A binary linear set packing witness may attain a previously proven exact detector upper bound.
 vertices=sorted({(i,v)for t in triples for i,v in enumerate(t)})
 idx={v:i for i,v in enumerate(vertices)};iv=[];jv=[]
 for j,t in enumerate(triples):
  for i,v in enumerate(t):iv.append(idx[i,v]);jv.append(j)
 mat=csr_matrix((np.ones(len(iv)),(iv,jv)),shape=(len(vertices),len(triples)))
 opt=milp(-np.ones(len(triples)),integrality=np.ones(len(triples)),bounds=Bounds(0,1),constraints=LinearConstraint(mat,0,1),options={'time_limit':10})
 witness=tuple(i for i,x in enumerate(opt.x)if x>0.5)if opt.x is not None else ()
 def verify(w):
  assert len(w)==len(set(w))
  for i in range(3):assert len({triples[j][i]for j in w})==len(w)
 verify(witness)
 hi=ordinary['detector_max'];lo=ordinary['distinct_TIC_witness'];assert len(witness)<=hi
 stats={'rows':len(rows),'detector_upper':hi,'previous_witness':lo,'verified_integer_witness':len(witness),'solver_claim_not_used_as_proof':True,'exact_branch_nodes':0}
 if len(witness)==hi:
  stats.update(exact_max=hi,certificate='VERIFIED_INTEGER_WITNESS_MEETS_PROVEN_UPPER')
  return stats
 # If upper not attained, exact finite branch and bound on three-partite hypergraph.
 # Pick active vertex of minimal positive degree; any feasible solution either skips it or includes exactly one incident triple.
 groups={}
 for v in vertices:
  groups[v]=sum(1<<j for j,t in enumerate(triples)if t[v[0]]==v[1])
 masks=list(groups.values());by_j=[tuple(groups[i,v]for i,v in enumerate(t))for t in triples]
 part=[[groups[v]for v in vertices if v[0]==i]for i in range(3)]
 nodes=0
 @functools.lru_cache(maxsize=None)
 def dfs(active):
  nonlocal nodes
  nodes+=1
  if not active:return ()
  cap=min(sum(bool(active&m)for m in pp)for pp in part)
  mask=min((m&active for m in masks if m&active),key=lambda q:(q.bit_count(),q))
  best=dfs(active&~mask)
  if len(best)==cap:return best
  x=mask
  while x:
   b=x&-x;x-=b;j=b.bit_length()-1
   incident=by_j[j][0]|by_j[j][1]|by_j[j][2]
   rest=active&~incident
   if 1+min(sum(bool(rest&m)for m in pp)for pp in part)<=len(best):continue
   z=(j,)+dfs(rest)
   if len(z)>len(best):best=z
   if len(best)==cap:break
  return best
 w=dfs((1<<len(triples))-1);verify(w);assert lo<=len(w)<=hi and len(w)>=len(witness)
 stats.update(exact_max=len(w),exact_branch_nodes=nodes,certificate='EXHAUSTIVE_EXACT_BRANCH_AND_BOUND')
 return stats
out={}
for key,v in baseline['design'].items():
 z=v['all_joined']
 if z['exact_max_with_distinct_TIC']:continue
 dur,dep=key.split('h_');dur=float(dur);dep=int(dep.removesuffix('ppm'))
 rows=[]
 for t,x,y,A,B in a.pairs:
  n=A[dur];m=B[dur]
  if n is not None and m is not None and max((F(71,10)*F(n))**2,(F(71,10)*F(m))**2)<=F(dep**2*14):rows.append((t,x,y,A,B))
 assert len(rows)==z['pairs'];out[key]=solve(rows,z)
print(json.dumps({'scope':'EXACT_GEOMETRIC_3_PARTITE_MATCHING_GAP_CLOSURE_NOT_CALIBRATION','prior_sha256':hashlib.sha256((P/'RESULT.json').read_bytes()).hexdigest(),'cases':out,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
