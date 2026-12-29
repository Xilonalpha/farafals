"""Re-use only the pinned reference-only parser prefix from the previous audit.
No re-search, no private identifier output, no protected files opened.
"""
from pathlib import Path
import sys,hashlib,json,collections
p=Path(__file__).resolve().parent
a=Path(sys.argv[1]).resolve(); ref=Path(sys.argv[2]).resolve(); arc=Path(sys.argv[3]).resolve()
source=a.read_text()
# Read only source-defined custody and exact product geometry join, no score
# association sweeps or previous statistical experiments.
end=source.index('diags["score_geometry_join_by_side"]=')
end=source.index('\n',end)
argv=sys.argv
sys.argv=[str(a),'--reference-dir',str(ref),'--archive',str(arc)]
ns={'__file__':str(a),'__name__':'__main__'}
exec(compile(source[:end],str(a),'exec'),ns)
sys.argv=argv
A,B=ns['A'],ns['B'];assert set(A)==set(B) and len(A)==9978
assert len(ns['rows'])==19956 and not ns['mismatches']
assert ns['file_count']==3344 and ns['seal_count']==836
joint=collections.Counter()
fail=collections.Counter()
for t in A:
    a0=A[t]['qualifiesA'];b0=B[t]['Brepeat']
    assert a0 in ('true','false') and b0 in ('true','false')
    joint[(a0,b0)]+=1
    if a0=='true' and b0=='true':
        fail[B[t]['firstFailure']]+=1
assert sum(joint.values())==9978
assert sum(v for (a0,b0),v in joint.items() if a0=='true')==38
assert sum(v for (a0,b0),v in joint.items() if b0=='true')==9
n=joint[('true','true')]
assert n==len({t for t in A if A[t]['qualifiesA']=='true'} & {t for t in B if B[t]['Brepeat']=='true'})
out={'scope':json.loads((p/'REFERENCE_PLAN.json').read_text())['scope'],'plan_sha256':hashlib.sha256((p/'REFERENCE_PLAN.json').read_bytes()).hexdigest(),
     'prior_parser_sha256':hashlib.sha256(a.read_bytes()).hexdigest(),
     'joint_scoped_first_gate_counts':{f'A_{x}_B_{y}':joint[(x,y)] for x in ('true','false') for y in ('true','false')},
     'both_true_first_failure':dict(fail),'paired_complete':9978,'reference_enrolled':10000,
     'incomplete_unknown':22,'verified_files':3344,'verified_A_seals':836,
     'exact_product_joins':19956,'both_true_count':n,
     'descriptive_complete_pair_fraction':n/9978,'descriptive_enrolled_fraction_interval':[n/10000,(n+22)/10000],
     'current_full_engine_equivalent':False,'certified_independent_nulls':0,'actual_fap':None,'protected_access':False}
print(json.dumps(out,indent=2))
