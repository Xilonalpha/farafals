"""Private reference-only join with public aggregate output. No identity emitted."""
from pathlib import Path
import collections as C, contextlib, csv, hashlib, io, json, math, runpy, sys, zipfile
import numpy as np
here=Path(__file__).parent
p=json.loads((here/'PLAN.json').read_text());H=lambda x:hashlib.sha256(x).hexdigest()
parent=here.parent/'reference-cross-section-dependence/audit.py';assert H(parent.read_bytes())==p['previous_audit_sha256']
# Reuse exact provenance audit, suppress its existing aggregate stdout.
aargs=sys.argv[:];assert len(aargs)==5
try:
 sys.argv=[str(parent),*aargs[1:4]]
 with contextlib.redirect_stdout(io.StringIO()):prev=runpy.run_path(str(parent))
finally:sys.argv=aargs
rows=prev['rows']; cd=prev['cd'];geo=prev['geometry'];assert len(rows)==9978
A=np.array([v['A_uncensoredSDE'] for t,g,v in rows]);B=np.array([v['B_blindSDE'] for t,g,v in rows]);assert np.isfinite(A).all() and np.isfinite(B).all()
k=math.ceil(.01*len(rows));at=A>=np.sort(A)[-k];bt=B>=np.sort(B)[-k];assert at.sum()==bt.sum()==100
sel={t for (t,g,v),a,b in zip(rows,at,bt) if a and b};assert len(sel)==15

def manifest(z,n='SHA256SUMS.txt'):
 out={}
 for l in z.read(n).decode().splitlines():
  h,key=l.split(maxsplit=1);key=key.lstrip('*').removeprefix('./');assert key not in out;out[key]=h
 return out
def read(z,m,n):
 b=z.read(n);assert H(b)==m[n];return b
def table(b):return list(csv.DictReader(io.StringIO(b.decode()),delimiter='\t'))
fits={}
with zipfile.ZipFile(aargs[1]) as z:
 m=manifest(z)
 for n in sorted(n for n in m if n.startswith('processing/replay-') and n.endswith('/A-frozen.tsv')):
  a=table(read(z,m,n));hit={r['tic']:r for r in a if r['tic'] in sel}
  if not hit:continue
  b={r['tic']:r for r in table(read(z,m,n.replace('A-frozen.tsv','B-fixed.tsv'))) if r['tic'] in hit}
  assert b.keys()==hit.keys() and not (fits.keys()&hit.keys())
  fits.update({t:(v,b[t]) for t,v in hit.items()})
assert fits.keys()==sel
f=Path(aargs[4]);assert H(f.read_bytes())==p['tps_archive_sha256']
with zipfile.ZipFile(f) as z:
 m=manifest(z); all_tps=table(read(z,m,'REFERENCE-TIC-AND-EXTERNAL-TPS.tsv')); assert len(all_tps)==10000
 tps={r['tic']:r for r in all_tps if r['tic'] in sel};assert len(tps)==15
 prod={ (r['tic'],r['side']):r for r in table(read(z,m,'REFERENCE-PRODUCTS.tsv')) if r['tic'] in sel};assert len(prod)==30
for t in sel:
 for s in ('A','B'):
  r=prod[t,s];g=geo[t,s];assert r['filename']==g['filename'] and r['admitted_sha256']==g['sha256'] and r['sector']==str(g['sector'])
 assert tps[t]['hunter_scoped_status']=='BOTH_NATIVE_AND_SCOPED_PAIR_COMPLETE'

def pos(x):
 try:y=float(x);return y if math.isfinite(y) and y>0 else None
 except (ValueError,TypeError):return None
def stats(x):
 x=[float(v) for v in x if v is not None];return {'count':len(x),'min':min(x) if x else None,'median':float(np.median(x)) if x else None,'max':max(x) if x else None}
def compatible(r,q):return abs(math.log(r/q))<=math.log(1.01)
kind=C.Counter();ph=C.Counter();origin=C.Counter();periods=[];depths=[];mismatch=[]
for t,(a,b) in fits.items():
 pa=pos(a['fitP']);pb=pos(b['BblindP']);ea=pos(a['fitT0']);eb=pos(b['BblindEpoch']);da=pos(a['fitHours']);db=pos(b['BblindHours']);
 aa=pa or pos(a['diagP']);bb=pb or pos(b['BblindDiagP']);origin['both_fit' if pa and pb else 'one_or_both_diagnostic']+=1
 if aa is None or bb is None:kind['unavailable']+=1;continue
 r=bb/aa;periods.append(r)
 if compatible(r,1):
  kind['direct']+=1
  if all(v is not None for v in (pa,pb,ea,eb,da,db)):
   delta=abs((eb-ea)-round((eb-ea)/pa)*pa); units=delta*24/((da+db)/2);mismatch.append(units);ph['within_nominal_combined_half_duration' if units<=1 else 'outside_nominal_combined_half_duration']+=1
  else:ph['unavailable']+=1
 elif any(compatible(r,q) for q in (1/3,1/2,2,3)):kind['harmonic_only']+=1
 else:kind['neither']+=1
 if pos(a['fitDepthPpm']) and pos(b['BblindDepthPpm']):depths.append(pos(b['BblindDepthPpm'])/pos(a['fitDepthPpm']))
def nonempty(x):return x.strip() not in ('','NONE','[]','null')
def count(field,side):return dict(C.Counter(x[side][field] for x in fits.values()))
summary={ 'scope':p['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'complete_reference_pairs':len(rows),'extreme_A_count':int(at.sum()),'extreme_B_count':int(bt.sum()),'intersection':len(sel),'A_state':count('stateA',0),'A_qualifies':count('qualifiesA',0),'A_veto':count('vetoA',0),'B_blind_state':count('BblindState',1),'B_blind_qualifies':count('BblindQualified',1),'B_fixed_status':count('BfixedStatus',1),'B_repeat':count('Brepeat',1),'numeric_gate':count('numericGatePass',1),'first_failure':count('firstFailure',1),'period_comparison':dict(kind),'period_source':dict(origin),'period_ratio_B_over_A':stats(periods),'nominal_phase_coverage':dict(ph),'nominal_phase_distance_in_combined_half_durations':stats(mismatch),'fit_depth_ratio_B_over_A':stats(depths),'TPS_historical_both_selected_no_TCE':sum(nonempty(r['tps_historical_both_selected_no_TCE_releases']) for r in tps.values()),'TPS_effective_exact_pair_no_TCE':sum(nonempty(r['tps_effective_exact_pair_no_TCE_releases']) for r in tps.values()),'TPS_nominal_exact_pair_no_TCE':sum(nonempty(r['tps_nominal_exact_pair_no_TCE_releases']) for r in tps.values()),'TPS_observed_TCE':sum(nonempty(r['tps_observed_TCE_releases']) for r in tps.values()),'TPS_exact_current_product_SHA_match':dict(C.Counter(r['tps_exact_current_Product_SHA_match'] for r in tps.values())), 'CDPP_1h_ppm':{s:stats([pos(cd[t,s]['rrmscdpp01p0']) for t in sel]) for s in ('A','B')},'CDPP_1h_ppm_all_reference':{s:stats([pos(cd[t,s]['rrmscdpp01p0']) for t,g,v in rows]) for s in ('A','B')},'CDPP_1h_both_le_100':sum(all(pos(cd[t,s]['rrmscdpp01p0'])<=100 for s in ('A','B')) for t in sel),'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
assert sum(kind.values())==15 and sum(ph.values())==kind['direct'];assert all(r['null']=='NOT_CERTIFIED' for r in tps.values());print(json.dumps(summary,indent=2,sort_keys=True,allow_nan=False))
