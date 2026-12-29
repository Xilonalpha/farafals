"""Frozen historical reference-only gate attribution, aggregate output only."""
from pathlib import Path
import sys,hashlib,json,collections,math,statistics
p=Path(__file__).resolve().parent
plan=(p/'PLAN.json').read_bytes(); assert hashlib.sha256(plan).hexdigest()=='4b52299c57bc7a0623c4e8d52b6fcd726089b021f98a9acaad318c50367f44c4'
a=Path(sys.argv[1]).resolve(); ref=Path(sys.argv[2]).resolve(); arc=Path(sys.argv[3]).resolve()
source=a.read_text(); end=source.index('diags["score_geometry_join_by_side"]=');end=source.index('\n',end)
argv=sys.argv;sys.argv=[str(a),'--reference-dir',str(ref),'--archive',str(arc)]
ns={'__file__':str(a),'__name__':'__main__'};exec(compile(source[:end],str(a),'exec'),ns);sys.argv=argv
A,B=ns['A'],ns['B'];assert set(A)==set(B) and len(A)==9978
assert ns['file_count']==3344 and ns['seal_count']==836 and len(ns['rows'])==19956 and not ns['mismatches']
rr=[(A[t],B[t]) for t in A if A[t]['qualifiesA']=='true'];assert len(rr)==38
assert all(b['Aqualifies']=='true' and b['Brepeat']=='false' for _,b in rr)
def counts(key):return dict(collections.Counter(b[key] for _,b in rr))
def n(v):
    try:
        x=float(v);return x if math.isfinite(x) else None
    except (ValueError,TypeError):return None
def vals(key,rows=rr):
    x=[n(b[key]) for _,b in rows];xx=[q for q in x if q is not None]
    return {'finite':len(xx),'missing':len(x)-len(xx),'negative':sum(q<0 for q in xx),'zero':sum(q==0 for q in xx),'positive':sum(q>0 for q in xx),'median':statistics.median(xx) if xx else None,'min':min(xx) if xx else None,'max':max(xx) if xx else None}
# Exact archived primitive fields are typed by the actual writer; no unknown coerced to false/0.
for _,b in rr:
    assert b['BcontrolCoverage'] in ('true','false')
    assert all(n(b[k]) is not None and n(b[k]).is_integer() and n(b[k])>=0 for k in ['Bcovered','Bsupported','Bcontrol'])
    assert int(b['Bsupported'])<=int(b['Bcovered'])
joint=collections.Counter(); gate=collections.Counter(); audit=collections.Counter()
for a,b in rr:
    c,s,k=map(int,(b['Bcovered'],b['Bsupported'],b['Bcontrol'])); cc=b['BcontrolCoverage']=='true'
    status=b['BfixedStatus']
    joint[(status,c,s,k,cc)]+=1
    bad=[]
    if c<3:bad.append('COVERAGE_LT3')
    if c!=s:bad.append('NOT_ALL_SUPPORTED')
    if not cc:bad.append('CONTROL_COVERAGE_ABSENT')
    if k>0:bad.append('CONTROL_HIT')
    if status!='REPEATED':bad.append('STATUS_NOT_REPEATED')
    gate['+'.join(bad) if bad else 'NONE']+=1
    audit['all_covered_support']+=s==c and c>0
    audit['enough_covered']+=c>=3
    audit['at_least_one_supported']+=s>0
    audit['controls_complete_no_hits']+=cc and k==0
    # Diagnostic upper envelope: only partial support could be reconsidered, with unchanged coverage and controls.
    # NOT a proposed alternative criterion, not a promotion or a statistical correction.
    audit['positive_partial_support_enough_coverage_and_no_control_hits']+=c>=3 and 0<s<c and cc and k==0 and status=='PARTIAL'
    audit['drop_only_equality_literal_status_unchanged']+=c>=3 and cc and k==0 and status=='REPEATED' and s!=c
    audit['reconstructed_existing_repeat']+=c>=3 and cc and k==0 and status=='REPEATED' and s==c
    audit['nonzero_control_or_uncovered']+=k>0 or not cc
    audit['no_support']+=s==0
assert audit['reconstructed_existing_repeat']==0
# Independent direct count of necessary condition for a partial-support-only blockade.
assert audit['positive_partial_support_enough_coverage_and_no_control_hits']==sum(1 for _,b in rr if b['BfixedStatus']=='PARTIAL' and int(b['Bcovered'])>=3 and 0<int(b['Bsupported'])<int(b['Bcovered']) and b['BcontrolCoverage']=='true' and int(b['Bcontrol'])==0)
# Do not report per-row ephemerides. Keep ranges only if measured numeric fields exist.
result={'scope':'HISTORICAL_SCOPED_REFERENCE_DESCRIPTIVE_NO_FAP','plan_sha256':hashlib.sha256(plan).hexdigest(),'prior_parser_sha256':hashlib.sha256(source.encode()).hexdigest(),'n':len(rr),'incomplete_reference_unknown':22,'status':counts('BfixedStatus'),'first_failure':counts('firstFailure'),'control_coverage':counts('BcontrolCoverage'),'blind_state':counts('BblindState'),'blind_qualifies':counts('BblindQualified'),'masked_state':counts('BmaskedStatus'),'masked_repeat':counts('BmaskedRepeatReview'),'split_diagnostic':counts('BsplitDiagnostic'),'gate_intersections':dict(sorted(gate.items())),'audit':dict(audit),'measured_summaries':{k:vals(k) for k in ['fixedBDepthPpm','fixedBWeightedContrast','BblindRatioToA']},'fixedBControls_nonempty':sum(bool(b['fixedBControls'].strip()) for _,b in rr),'complete_pair_count':len(A),'certified_independent_nulls':0,'actual_fap':None,'protected_access':False,'threshold_changes':False}
# Separate the historical first-failure order and actual fixed B outcome.
result['original_A_warning_vs_B_status']={k:dict(collections.Counter(b['BfixedStatus'] for _,b in rr if (b['firstFailure']=='A_ECLIPSE_WARNING')==flag)) for k,flag in [('A_WARNING',True),('NO_A_WARNING_FIRST_FAILURE',False)]}
for name,rows0 in [('A_WARNING',[(a,b) for a,b in rr if b['firstFailure']=='A_ECLIPSE_WARNING']),('NO_A_WARNING_FIRST_FAILURE',[(a,b) for a,b in rr if b['firstFailure']!='A_ECLIPSE_WARNING'])]:
    result.setdefault('subsets',{})[name]={'n':len(rows0),'fixedB_depth':vals('fixedBDepthPpm',rows0),'fixedB_weighted_contrast':vals('fixedBWeightedContrast',rows0),'blind_qualified':sum(b['BblindQualified']=='true' for _,b in rows0),'any_supported':sum(int(b['Bsupported'])>0 for _,b in rows0),'partial_with_other_necessary_conditions':sum(b['BfixedStatus']=='PARTIAL' and int(b['Bcovered'])>=3 and 0<int(b['Bsupported'])<int(b['Bcovered']) and b['BcontrolCoverage']=='true' and int(b['Bcontrol'])==0 for _,b in rows0)}
assert sum(v['n'] for v in result['subsets'].values())==38
partial=[(a,b) for a,b in rr if b['firstFailure']=='B_PARTIAL' and int(b['Bcovered'])>=3 and 0<int(b['Bsupported'])<int(b['Bcovered']) and b['BcontrolCoverage']=='true' and int(b['Bcontrol'])==0 and b['BfixedStatus']=='PARTIAL']
assert len(partial)==result['subsets']['NO_A_WARNING_FIRST_FAILURE']['partial_with_other_necessary_conditions']
result['clean_partial_only']={'n':len(partial),'fixedB_depth':vals('fixedBDepthPpm',partial),'fixedB_weighted_contrast':vals('fixedBWeightedContrast',partial),'Bblind_ratio_to_A':vals('BblindRatioToA',partial),'blind_qualified':sum(b['BblindQualified']=='true' for _,b in partial),'masked_repeat':sum(b['BmaskedRepeatReview']=='true' for _,b in partial),'split_diagnostic':sum(b['BsplitDiagnostic']=='true' for _,b in partial),'supported_total':sum(int(b['Bsupported']) for _,b in partial),'covered_total':sum(int(b['Bcovered']) for _,b in partial)}
print(json.dumps(result,indent=2,sort_keys=True,allow_nan=False))
