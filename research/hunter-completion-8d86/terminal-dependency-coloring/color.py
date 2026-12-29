#!/usr/bin/env python3
"""Exact public aggregate of previously authorized reference geometry; no identities output."""
import collections,json,hashlib,math,sys
from pathlib import Path
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
d=Path(__file__).parent;p=json.loads((d/'PLAN.json').read_text());source=Path(sys.argv[1])
assert hashlib.sha256(source.read_bytes()).hexdigest()==p['geometry_sha256']
pairs=collections.defaultdict(dict);seen=set()
for line in source.open():
    x=json.loads(line)['acquisition'];t=int(x['tic']);side=x['side'];assert (t,side) not in seen;seen.add((t,side))
    if x['status']=='TRANSFERRED_VERIFIED':pairs[t][side]=tuple(int(x[f]) for f in ('sector','camera','ccd'))
assert len(seen)==20000
edges=collections.Counter((v['A'],v['B']) for v in pairs.values() if set(v)=={'A','B'})
# Never retain or output source identifiers beyond this grouping step.
del pairs,seen
nodesA=sorted({a for a,b in edges});nodesB=sorted({b for a,b in edges})
assert not set(nodesA)&set(nodesB)
n=sum(edges.values());assert n==9979
aidx={x:i for i,x in enumerate(nodesA)};bidx={x:i for i,x in enumerate(nodesB)}
na=len(nodesA);nb=len(nodesB);k=max(na,nb);real=np.zeros((k,k),dtype=np.int64)
for (a,b),m in edges.items():real[aidx[a],bidx[b]]=m
delta=int(max(real.sum(axis=0).max(),real.sum(axis=1).max()))
remaining=real.copy();full=real.copy();da=delta-full.sum(axis=1);db=delta-full.sum(axis=0)
assert da.sum()==db.sum()
# Fill regular bipartite graph using dummy parallel edges, lexicographically.
j=0
for i in range(k):
    while da[i]>0:
        while db[j]==0:j+=1
        z=min(da[i],db[j]);full[i,j]+=z;da[i]-=z;db[j]-=z
assert np.all(full.sum(axis=0)==delta) and np.all(full.sum(axis=1)==delta)
# Hall theorem gives a perfect matching of each degree-regular remaining graph.
sizes=[];used=np.zeros_like(real);all_color_hash=hashlib.sha256()
for c in range(delta):
    a=maximum_bipartite_matching(csr_matrix(full>0),perm_type='column')
    assert len(a)==k and int(np.min(a))>=0 and len(set(a))==k
    selected=[]
    for i,j in enumerate(a.tolist()):
        assert full[i,j]>0;full[i,j]-=1
        if remaining[i,j]>0:
            remaining[i,j]-=1;used[i,j]+=1;selected.append((i,j))
    assert len({i for i,j in selected})==len({j for i,j in selected})==len(selected)
    sizes.append(len(selected));all_color_hash.update(json.dumps(selected,separators=(',',':')).encode()+b'\n')
    assert np.all(full.sum(axis=0)==delta-c-1) and np.all(full.sum(axis=1)==delta-c-1)
assert np.all(full==0) and np.all(remaining==0) and np.array_equal(real,used) and sum(sizes)==n
alpha=.025;neff=n/delta
def bound(hits):
    q=hits/n
    if hits==0:return -math.expm1(math.log(alpha)/neff)
    def kl(x):return q*math.log(q/x)+(1-q)*math.log((1-q)/(1-x))
    lo,hi=q,1.
    for _ in range(100):
        m=(lo+hi)/2
        if neff*kl(m)<-math.log(alpha):lo=m
        else:hi=m
    return hi
result={'geometry_products':20000,'native_complete_pairs':n,'bipartite_A_nodes':na,'bipartite_B_nodes':nb,'parallel_edge_types':len(edges),'exact_minimum_edge_colors':delta,'verified_matchings':len(sizes),'minimum_color_size':min(sizes),'maximum_color_size':max(sizes),'color_size_distribution':dict(sorted(collections.Counter(sizes).items())),'verified_original_edge_occurrences':int(used.sum()),'degree_regularization_dummy_edges':int(k*delta-n),'private_certificate_digest':all_color_hash.hexdigest(),'effective_exponent_n_over_colors':neff,'conditional_only_hypothetical_upper_97p5':{str(x):bound(x) for x in (0,1,5,22)},'hypothetical_independent_zero_upper':-math.expm1(math.log(alpha)/n),'required_effective_exponent_for_1pct_zero':math.log(alpha)/math.log(.99),'maximum_integer_colors_to_meet_1pct_zero_with_n':math.floor(n/(math.log(alpha)/math.log(.99))),'certified_independent_nulls':0,'actual_FAP':None,'actual_FPP':None,'actual_NFPP':None,'protected_access':False,'scope':'ONLY_IF_TRUE_NULL_AND_WITHIN_COLOR_MUTUAL_INDEPENDENCE_VERIFIED. GEOMETRY_ALONE_NOT_CERTIFICATE. NO_OUTCOME_USED_NO_PROTOCOL_CHANGE.'}
print(json.dumps(result,sort_keys=True,indent=2))
