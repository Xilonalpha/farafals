"""Authorized aggregate TPS context join only; no event equivalence or null certification."""
from pathlib import Path
import sys,hashlib,json,collections
p=Path(__file__).resolve().parent
plan=(p/'TPS_JOIN_PLAN.json').read_bytes();assert hashlib.sha256(plan).hexdigest()=='d92636abe8a0013a14b595aa666e0fbd43110a34f2451426ce0032bd13d70898'
a=Path(sys.argv[1]).resolve(); ref=Path(sys.argv[2]).resolve();arc=Path(sys.argv[3]).resolve();source=a.read_text();end=source.index('diags["score_geometry_join_by_side"]=');end=source.index('\n',end)
argv=sys.argv;sys.argv=[str(a),'--reference-dir',str(ref),'--archive',str(arc)]
ns={'__file__':str(a),'__name__':'__main__'};exec(compile(source[:end],str(a),'exec'),ns);sys.argv=argv
A,B,K=ns['A'],ns['B'],ns['known'];assert len(A)==len(B)==9978 and len(K)==10000 and set(A)==set(B) and ns['file_count']==3344 and ns['seal_count']==836 and not ns['mismatches']
fields=['tps_observed_TCE_releases','tps_historical_both_selected_no_TCE_releases','tps_nominal_exact_pair_no_TCE_releases','tps_effective_exact_pair_no_TCE_releases']
result={'scope':'HISTORICAL_REFERENCE_AGGREGATE_TPS_CONTEXT_NOT_CALIBRATION','plan_sha256':hashlib.sha256(plan).hexdigest(),'input_parser_sha256':hashlib.sha256(source.encode()).hexdigest(),'certified_independent_nulls':0,'actual_fap':None,'protected_access':False,'groups':{}}
S={'ALL_A_QUALIFIED':{t for t in A if A[t]['qualifiesA']=='true'}}
S['NO_EARLIER_A_WARNING']={t for t in S['ALL_A_QUALIFIED'] if B[t]['firstFailure']!='A_ECLIPSE_WARNING'}
S['CLEAN_B_PARTIAL_FIRST_FAILURE']={t for t in S['NO_EARLIER_A_WARNING'] if B[t]['firstFailure']=='B_PARTIAL' and B[t]['BfixedStatus']=='PARTIAL' and int(B[t]['Bcovered'])>=3 and 0<int(B[t]['Bsupported'])<int(B[t]['Bcovered']) and B[t]['BcontrolCoverage']=='true' and int(B[t]['Bcontrol'])==0}
assert list(map(len,S.values()))==[38,20,6]
for lab,S0 in S.items():
    xx=[K[t] for t in S0]
    result['groups'][lab]={'n':len(xx),'release_evidence_fields':{f:{'nonempty':sum(bool(r[f].strip()) for r in xx),'empty':sum(not r[f].strip() for r in xx)} for f in fields}, 'source_match_and_certification_states':{f:dict(collections.Counter(r[f] for r in xx)) for f in ['tps_exact_current_Product_SHA_match','tps_exact_processing_and_mask_match','tps_sensitivity','null']}}
print(json.dumps(result,sort_keys=True,indent=2))
