"""Public published posterior summary arithmetic. Never read or calculate protected observations."""
import ast,zipfile,hashlib,sys,contextlib,io,json,math,collections
from pathlib import Path
from decimal import Decimal as D,getcontext
import numpy as np
from scipy.special import logsumexp
getcontext().prec=180
P=Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
wheel=P/'triceratops-1.1.0-py3-none-any.whl'
assert H(wheel.read_bytes())=='94c090b149fdc9b82d4f93f3f3c497ae4a77ebf638128d7458f2bdd170015b39'
with zipfile.ZipFile(wheel)as z:
 b=z.read('triceratops/_numerics.py');source=z.read('triceratops/triceratops.py');marg=z.read('triceratops/marginal_likelihoods.py')
 # Execute only the exact, inspected pure numerical helpers from the pinned wheel.
 tree=ast.parse(b);nodes=[n for n in tree.body if isinstance(n,ast.FunctionDef)and n.name in ('_normalize_probabilities','_log_mean_exp')];assert len(nodes)==2
 assert b'self.FPP = 1-(prob_df.prob[0]+prob_df.prob[3]+prob_df.prob[9])'in source
 assert b'ndtr((pixels[:, 0]'in source and b'_log_mean_exp('in marg
 ns={'np':np,'_logsumexp':logsumexp};exec(compile(ast.Module(body=nodes,type_ignores=[]),'pinned_triceratops_pure_numerics','exec'),ns)
normalize=ns['_normalize_probabilities']; logmean=ns['_log_mean_exp']
# Original documented treatment of NaN at individual draw level, contrasted with our fail-closed receipt policy.
assert logmean(np.array([0.,float('nan')]),N_total=2)==logmean(np.array([0.,-np.inf]),N_total=2)==-math.log(2)
sys.path.insert(0,str(P.parent/'external-collier-2026'))
with contextlib.redirect_stdout(io.StringIO()):import audit as a
def group(j):
 return 'TARGET_PLANET' if j in a.PSET else 'RESOLVED_NEARBY'if j in a.N else 'OTHER_FALSE_POSITIVE'
cases={};orig=[];errors=[];comp_errors=[];counts=collections.Counter()
for k,r in sorted(a.s.items()):
 for tag in ('withCC','noCC'):
  if tag=='noCC'and r['HasCC']!='1':continue
  # The blanks are labeled scenarios absent in the original published model table; a 1e-99 printed cell remains finite.
  name=f'public-summary-{len(orig):03d}'
  assert all(not r[j+tag] or a.val(r[j+tag])>0 for j in a.ALL)
  vals=[a.val(r[j+tag])for j in a.ALL];words=[math.log(float(v))if v>0 else None for v in vals]
  rows=[(j,group(j),'FINITE'if v else 'CERTIFIED_ZERO',x)for j,v,x in zip(a.ALL,vals,words)]
  cases[name]=rows
  # Decimal reference: normalized reported masses, not real underlying posterior.
  total=sum(vals); fp=sum(v for j,v in zip(a.ALL,vals)if j not in a.PSET)/total;nf=sum(v for j,v in zip(a.ALL,vals)if j in a.N)/total
  vec=np.array([x if x is not None else -np.inf for x in words]);p,status=normalize(vec)
  assert status=='ok'
  old=1-sum(p[i]for i,j in enumerate(a.ALL)if j in a.PSET)
  direct=sum(p[i]for i,j in enumerate(a.ALL)if j not in a.PSET)
  ph=float(fp)
  counts['original_subtraction_nonpositive_while_positive']+=old<=0 and fp>0
  counts['original_subtraction_relative_error_gt_1_percent']+=abs(old-ph)>0.01*ph
  counts['original_direct_sum_relative_error_gt_1_percent']+=abs(direct-ph)>0.01*ph
  comp_errors.append(abs(old-ph)/ph);errors.append(abs(direct-ph)/ph)
  orig.append((name,fp,nf))
# Boundary cases are purely numerical and independent of real astronomical observations.
for gap in [0.,1.,30.,50.,100.,700.,750.,1000.,10000.]:
 cases[f'boundary-{int(gap):05d}']=[('p','TARGET_PLANET','FINITE',0.),('n','RESOLVED_NEARBY','FINITE',-gap),('o','OTHER_FALSE_POSITIVE','CERTIFIED_ZERO',None)]
# Same common scale, representable integer increments at high shift.
for shift in [0.,-1e9,1e9,-1e15,1e15]:
 cases[f'shift-{shift:+.0f}']=[('p','TARGET_PLANET','FINITE',shift),('n','RESOLVED_NEARBY','FINITE',shift-20),('o','OTHER_FALSE_POSITIVE','FINITE',shift-40)]
if '--prepare' in sys.argv:
 with (P/'LOCAL_INPUT.tsv').open('w')as f:
  for case,rows in sorted(cases.items()):
   for j,g,k,x in rows:f.write('\t'.join([case,j,g,k,str(x)if x is not None else '_'])+'\n')
 print('Prepared',len(cases),'cases; public summaries and synthetic boundary fixtures only.')
 raise SystemExit
# Compare every Kotlin log fraction to Decimal exponentials of represented inputs, independently normalized.
received={}
for l in (P/'KOTLIN.tsv').read_text().splitlines():
 v=l.split('\t')
 if v[0]=='BOUNDARY_CHECKS':assert int(v[1])==9;continue
 assert len(v)==3 and v[0]not in received
 received[v[0]]=tuple(map(float,v[1:]))
assert received.keys()==cases.keys()
err=[]
for k,rows in cases.items():
 finite=[(g,D.from_float(x)) for j,g,kind,x in rows if kind=='FINITE']
 m=max(x for _,x in finite);weights=[(g,(x-m).exp())for g,x in finite];total=sum(x for _,x in weights)
 fn=sum(x for g,x in weights if g!='TARGET_PLANET');nn=sum(x for g,x in weights if g=='RESOLVED_NEARBY')
 want=[float((v/total).ln())if v else -math.inf for v in (fn,nn)]
 for expected,got in zip(want,received[k]):
  if expected==-math.inf:assert got==expected
  else:
   v=abs(got-expected);err.append(v);assert v<2e-10
for name,fp,nf in orig:
 for p,lp in zip((fp,nf),received[name]):
  if p==0:assert lp==-math.inf
  else:assert abs(lp-float(p.ln()))<2e-10
# Separate artificial stress checks, where exact false mass is mathematically positive.
boundary=[]
for gap in [0.,1.,30.,50.,100.,700.,750.,1000.,10000.]:
 p,st=normalize(np.array([0.,-gap,-np.inf]));assert st=='ok'
 logf=received[f'boundary-{int(gap):05d}'][0]
 boundary.append({'log_mass_gap':gap,'original_subtraction_is_zero':bool(1-p[0]==0),'direct_sum_underflowed':bool(p[1]==0),'research_log_fraction_is_finite':math.isfinite(logf)})
out={'boundary_results':boundary,'scope':'PINNED_UPSTREAM_NUMERICS_AND_RESEARCH_LOG_MASS_FRACTIONS_ONLY','wheel_sha256':H(wheel.read_bytes()),'source_sha256':H(source),'numerical_helper_sha256':H(b),'marginal_source_sha256':H(marg),'upstream_2026_log_mean_and_analytic_gaussian_integral_present':True,'upstream_individual_draw_nan_and_zero_equivalence_observed':True,'existing_DEB_runner_already_rejects_NaN':True,'public_conditional_summary_arms':len(orig),'math_fixture_cases':len(cases)-len(orig),'kotlin_decimal_log_values':len(cases)*2,'max_finite_log_abs_error':max(err),'counts':{k:int(v)for k,v in counts.items()},'max_original_subtraction_relative_error':max(comp_errors),'max_original_direct_sum_relative_error':max(errors),'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':False,'calibrated':False,'upstream_lettered_scenarios_not_new_validation':True}
print(json.dumps(out,sort_keys=True,indent=2))
