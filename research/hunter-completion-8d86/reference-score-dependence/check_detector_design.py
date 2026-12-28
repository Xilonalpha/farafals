"""Conservative exact detector-side design capacity; geometry only, not independence."""
from pathlib import Path
import json,collections,hashlib
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
import audit_reference_scores as a
p=Path(__file__).parent
raw=(p/"DETECTOR_DESIGN_PLAN.json").read_bytes()
assert json.loads(raw)["input_archive_sha256"]==a.plan["archive_sha256"]
assert json.loads(raw)["prior_scope_plan_sha256"]==a.H(a.raw)
# All paired reference hosts have exact joined geometry (A and B stored numeric,
# but geometry selection does not use either score or terminal outcome).
rows=a.rows
assert len(rows)==19956 and len({r["tic"] for r in rows})==9978
per={(r["tic"],r["side"]):r for r in rows}
assert len(per)==19956
def node(r):return (r["sector"],*r["det"])
L=sorted({node(r) for r in rows if r["side"]=="A"});R=sorted({node(r) for r in rows if r["side"]=="B"});assert not(set(L)&set(R))
li={g:i for i,g in enumerate(L)};ri={g:i for i,g in enumerate(R)}
edges={(li[node(per[(t,"A")])],ri[node(per[(t,"B")])]) for t in a.A}
G=[set() for _ in L]; rev=[set() for _ in R]
for l,r in edges:G[l].add(r);rev[r].add(l)
sorted_pairs=sorted(edges);x,y=zip(*sorted_pairs)
adj=csr_matrix((np.ones(len(x),dtype=np.int8),(x,y)),shape=(len(L),len(R)))
m=maximum_bipartite_matching(adj,perm_type="column")
assert len(m)==len(L)
matched={i:int(v) for i,v in enumerate(m) if v>=0}
assert len(set(matched.values()))==len(matched) and all((l,r) in edges for l,r in matched.items())
reverse={r:l for l,r in matched.items()}
# Independently verify a minimum vertex cover certificate: alternating reachability
# from unmatched left vertices, through unmatched L->R and matched R->L edges.
reachL=set(range(len(L)))-set(matched);reachR=set();q=collections.deque(sorted(reachL))
while q:
    l=q.popleft()
    for r in G[l]:
        if matched.get(l)==r or r in reachR:continue
        reachR.add(r)
        if r in reverse and reverse[r] not in reachL:reachL.add(reverse[r]);q.append(reverse[r])
coverL=set(range(len(L)))-reachL;coverR=reachR
assert all(l in coverL or r in coverR for l,r in edges)
assert len(coverL)+len(coverR)==len(matched)
# Actual common hull intersection, no exact cadence or statistical independence.
blocks=collections.defaultdict(list)
for r in rows:blocks[node(r)].append((r["start"],r["end"]))
common=sum(max(x[0] for x in v)<=min(x[1] for x in v) for v in blocks.values())
out={"scope":"CONSERVATIVE_DETECTOR_NO_REUSE_DESIGN_NOT_NULL_INDEPENDENCE","plan_sha256":a.H(raw),"reference_pairs":9978,"left_vertices":len(L),"right_vertices":len(R),"vertex_sets_disjoint":True,"unique_detector_pair_edges":len(edges),"all_product_blocks":len(blocks),"blocks_with_common_time_hull_intersection":common,"maximum_detector_disjoint_pairs":len(matched),"equal_size_minimum_vertex_cover":len(coverL)+len(coverR),"cover_verified_every_edge":True,"certified_independent_nulls":0,"fap":None,"protected_access":False}
(p/"DETECTOR_DESIGN_RESULT.json").write_text(json.dumps(out,indent=2,sort_keys=True)+"\n")
print(out)
