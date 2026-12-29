"""Rebind exact stored fixed-geometry conditional errors. No fit or probability."""
from pathlib import Path
import collections as C,contextlib,hashlib,io,json,math,sys
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent;p=Path(sys.argv[1]);plan=json.loads((here/'PLAN.json').read_text())
src=(p/'integrate_observed_terminal_vector.py').read_bytes();assert H(src)==plan['integrator_sha256'];s=src.decode()
# Preserve the original function, source pins, exact identity joins and
# original scalar outputs. Only add previously archived error fields.
ops=[
("'template_rows':[v['templateRows'] for v in ph]}","'template_rows':[v['templateRows'] for v in ph],'phase_error':[v['conditionalError'] for v in ph],'contrast_error':[v['differenceConditionalError'] for v in ph[1:]]}"),
("'template_rows':x.get('exact_template_rows_by_phase')}","'template_rows':x.get('exact_template_rows_by_phase'),'phase_error':None,'contrast_error':None}"),
("'template_rows':[v['template_rows'] for v in m['template_coverage']]}","'template_rows':[v['template_rows'] for v in m['template_coverage']],'phase_error':m['conditional_error'],'contrast_error':m['difference_conditional_error']}")
]
for a,b in ops:
 assert s.count(a)==1;s=s.replace(a,b)
out=io.StringIO()
with contextlib.redirect_stdout(out):exec(compile(s,'pinned_original_integrator_with_error_projection','exec'),{'__name__':'__main__'})
d=json.loads(out.getvalue());priorraw=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(priorraw)==plan['prior_ledger_sha256'];prior=json.loads(priorraw)
# Exact deep equality of original 140-route ledger after dropping only the new fields.
strip=json.loads(out.getvalue())
for r in strip['rows']:
 for m in r['B_models']:m.pop('phase_error');m.pop('contrast_error')
assert strip==prior
groups=C.defaultdict(list);seen={};missing=0;aliases=0
for r in d['rows']:
 for m in r['B_models']:
  k=(r['tic'],r['pass'],r['B_fits_sha256'],tuple(r['clock_binary64']),m['model'])
  if k in seen:
   for f in ('phase_error','contrast_error'):
    a,b=seen[k][f],m[f];assert (a is None and b is None) or (a is not None and b is not None and np.allclose(a,b,rtol=1e-10,atol=1e-12))
   aliases+=1;continue
  seen[k]=m
  if m['status']!='CONDITIONAL_JOINT_FIT_RETURNED':assert m['phase_error'] is None and m['contrast_error'] is None;missing+=1;continue
  phase=m['phase_error'];contrast=m['contrast_error'];assert len(phase)==5 and len(contrast)==4 and all(math.isfinite(x) and x>0 for x in phase+contrast)
  s0=phase[0];pcs=[];pds=[]
  for sc,sd in zip(phase[1:],contrast,strict=True):
   cov=(s0*s0+sc*sc-sd*sd)/2
   # Direct formula for correlations; compare alternate normalized formula.
   pc=cov/(s0*sc);pd=(s0*s0-cov)/(s0*sd)
   assert abs(pc)<=1+1e-10 and abs(pd)<=1+1e-10
   assert math.isclose(pc,((s0/sc)+(sc/s0)-(sd/s0)*(sd/sc))/2,rel_tol=1e-9,abs_tol=1e-9)
   assert math.isclose(pd,((s0/sd)+(sd/s0)-(sc/s0)*(sc/sd))/2,rel_tol=1e-9,abs_tol=1e-9)
   pcs.append(pc);pds.append(pd)
  row={'tic':r['tic'],'model':m['model'],'s0':s0,'phase':phase,'contrast':contrast,'pc':pcs,'pd':pds,'signed_z':m['signed_z']}
  groups[(r['tic'],m['model'])].append(row);groups[('ALL_DESCRIPTIVE',m['model'])].append(row)
assert len(seen)==414 and aliases==6 and missing==12
def quant(v):
 v=sorted(v)
 return {'min':v[0],'median':float(np.median(v)),'max':v[-1]}
results=[]
for (tic,model),rr in sorted(groups.items(),key=lambda x:(str(x[0][0]),x[0][1])):
 q={'scope':str(tic),'model':model,'finite_unique_route_model_instances':len(rr),'primary_error_ppm':quant([r['s0']*1e6 for r in rr]),'control_over_primary_error_ratio':quant([x/r['s0'] for r in rr for x in r['phase'][1:]]),'contrast_over_primary_error_ratio':quant([x/r['s0'] for r in rr for x in r['contrast']]),'primary_control_coefficient_correlation':quant([x for r in rr for x in r['pc']]),'primary_vs_primary_minus_control_correlation':quant([x for r in rr for x in r['pd']]),'fixed_signal_expected_conditional_z':{str(depth):quant([depth*1e-6/r['s0'] for r in rr]) for depth in (50,80,120,300,800)}}
 results.append(q)
assert sum(x['finite_unique_route_model_instances'] for x in results if x['scope']=='ALL_DESCRIPTIVE')==402
print(json.dumps({'scope':plan['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'original_ledger_exact_reconciled':True,'raw_route_model_instances':420,'exact_unique_model_instances':414,'finite_unique':402,'unavailable_unique':12,'exact_aliases':6,'groups':results,'FAP':None,'FPP':None,'NFPP':None,'new_photometry':0,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
