import json,pathlib,hashlib
P=pathlib.Path('.')
a=json.loads((P/'ADMISSION.json').read_text());m=[list(map(float,x.split('\t')))for x in (P/'PARTIAL_INPUT.tsv').read_text().splitlines()if x]
assert len(m)==a['complete_partial_rows'] and all(len(r)==6 for r in m)
r=[sum(b[0]>=x[0]for b in m)for x in m];u=[min(sum(b[j]>=x[j]for b in m)for j in range(6))for x in m]
k=dict(l.split('=',1)for l in (P/'KOTLIN.tsv').read_text().splitlines());assert k=={'rows':str(len(m)),'standard_min_ranks':','.join(map(str,r)),'partial_six_lane_min_ranks':','.join(map(str,u))}
inversions=sum((r[i]-r[j])*(u[i]-u[j])<0 for i in range(len(r))for j in range(i))
same=sum(x==y for x,y in zip(r,u))
a.update({'independent_python_integer_rank_parity':True,'partial_rows_with_changed_min_rank':len(m)-same,'pairwise_order_inversions':inversions,'partial_min_rank_histogram':{str(i):u.count(i)for i in sorted(set(u))},'no_joint_tail_fraction_computed_for_output':True,'scope':'NONINDEPENDENT_OBSERVED_PARTIAL_LANE_RANKS_ONLY_NOT_FAP'})
print(json.dumps(a,sort_keys=True,indent=2))
