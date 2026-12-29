"""Frozen reference-only period-band diagnostic; no new light curves or threshold."""
from pathlib import Path
from collections import Counter
from decimal import Decimal as D, InvalidOperation
import contextlib,io,hashlib,json,sys
p=Path(__file__).resolve().parent
raw=(p/'PLAN.json').read_bytes();assert hashlib.sha256(raw).hexdigest()=='b77a343902d3229e0eefd7de8c97b96e716c4d2f0880a4b00735c535597093ae'
a=p.parents[1]/'reference-outcome-custody'/'audit_reference_scores.py'
src=a.read_bytes();assert hashlib.sha256(src).hexdigest()=='65ac8136a2ff23575cee4cabbdbe5b90808db9e4b231f874f5ea781812ff1985'
source=src.decode().split('# Complete deterministic analysis; B zeros are stored state codes, not measured scores.')[0]
sys.argv=[str(a),'--reference-dir',sys.argv[1]]
g={'__file__':str(a),'__name__':'_reference_join'}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(source,str(a),'exec'),g)
A,B=g['A'],g['B'];assert set(A)==set(B) and len(A)==9978 and g['file_count']==3344 and g['seal_count']==836 and len(g['rows'])==19956
assert not g['mismatches']
def valid(s):
    try:v=D(s);return v if v.is_finite() and v>0 else None
    except (InvalidOperation,TypeError):return None
bands={'MOMENTUM_2_6':(D(2),D(6)), 'DOWNLINK_10_15':(D(10),D(15))}
def period_band(p):
    if p is None:return 'MISSING_OR_NONPOSITIVE'
    return next((k for k,(lo,hi) in bands.items() if lo<=p<hi),'OTHER')
def opportunity(r,band):
    lo,hi=bands[band];a,b=valid(r['gridMin']),valid(r['gridMax'])
    if a is None or b is None or b<a:return 'UNKNOWN'
    if a<=lo and b>=hi:return 'FULL'
    if b>=lo and a<hi:return 'PARTIAL'
    return 'NONE'
def counts(side,field,targets):
    rr=A if side=='A' else B
    return dict(Counter(period_band(valid(rr[t][field])) for t in targets))
all_t=list(A);qa=[t for t in A if A[t]['qualifiesA']=='true'];nqa=[t for t in A if A[t]['qualifiesA']!='true'];sa=[t for t in A if A[t]['significantA']=='true'];sb=[t for t in B if B[t]['BblindState']=='SIGNIFICANT_TRANSIT']
assert len(qa)==38 and len(sb)==2984
out={'scope':json.loads(raw)['scope'],'plan_sha256':hashlib.sha256(raw).hexdigest(),'prior_join_source_sha256':hashlib.sha256(src).hexdigest(),'n':len(A),'field_counts':{},'A_opportunity':{},'A_band_counts_with_full_band_available':{},'paired_diagnostic_band_table':{},'B_grid_bounds_available':False,'actual_downlink_alignment_verified':False,'certified_independent_nulls':0,'fap':None,'protected_access':False,'threshold_changes':False}
for label,targets in [('ALL',all_t),('A_QUALIFIES',qa),('A_NOT_QUALIFIES',nqa),('A_SIGNIFICANT',sa)]:
    out['field_counts'][label]={'n':len(targets),'A_diagP':counts('A','diagP',targets),'A_fitP':counts('A','fitP',targets)}
    out['A_opportunity'][label]={b:dict(Counter(opportunity(A[t],b) for t in targets)) for b in bands}
    out['A_band_counts_with_full_band_available'][label]={}
    for b in bands:
        ft=[t for t in targets if opportunity(A[t],b)=='FULL']
        out['A_band_counts_with_full_band_available'][label][b]={'n':len(ft),'diagP_in_band':sum(period_band(valid(A[t]['diagP']))==b for t in ft),'fitP_in_band':sum(period_band(valid(A[t]['fitP']))==b for t in ft)}
for label,targets in [('B_ALL',all_t),('B_SIGNIFICANT',sb),('B_ON_A_QUALIFIES',qa)]:
    out['field_counts'][label]={'n':len(targets),'B_blindDiagP':counts('B','BblindDiagP',targets),'B_blindP':counts('B','BblindP',targets)}
for label,ts in [('ALL',all_t),('A_QUALIFIES',qa)]:
    out['paired_diagnostic_band_table'][label]=dict(Counter(period_band(valid(A[t]['diagP']))+'|'+period_band(valid(B[t]['BblindDiagP'])) for t in ts))
# Direct independent count checks and grid-envelope consistency, without imputing a missing period.
for label,fields in out['field_counts'].items():
    assert all(sum(x.values())==fields['n'] for k,x in fields.items() if k!='n')
for label,bb in out['A_opportunity'].items():assert all(sum(x.values())==out['field_counts'][label]['n'] for x in bb.values())
for label,ts in [('ALL',all_t),('A_QUALIFIES',qa)]:assert sum(out['paired_diagnostic_band_table'][label].values())==len(ts)
out['A_grid_range']={k:{'min':str(min(q)),'max':str(max(q)),'finite_positive':len(q)} for k in ['gridMin','gridMax'] if (q:=[valid(r[k]) for r in A.values() if valid(r[k]) is not None])}
out['A_stored_period_outside_grid']={field:sum(1 for r in A.values() if (x:=valid(r[field])) is not None and (l:=valid(r['gridMin'])) is not None and (u:=valid(r['gridMax'])) is not None and not l<=x<=u) for field in ['diagP','fitP']}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
