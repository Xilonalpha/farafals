"""Audit an external benchmark's null semantics without downloading any target roster."""
import ast,hashlib,json,math,subprocess
from pathlib import Path
from decimal import Decimal,getcontext
here=Path(__file__).resolve().parent
pins={'generate.py':'bce9d7955e38bb0acc7f9a6f16a2e6abce4b385c','analysis.py':'047838e0b725a2974706cf43387eae68e1637017','scoring.py':'88799bbce39ca70823f393c87c1770c02292a842','README-upstream.md':'088eea5d04a20393a410d7f33b4e4ebae272cec7'}
receipts={}
for f,h in pins.items():
 p=here/f;raw=p.read_bytes();assert subprocess.check_output(['git','hash-object',str(p)]).decode().strip()==h;receipts[f]={'blob':h,'sha256':hashlib.sha256(raw).hexdigest(),'bytes':len(raw)}
def fn(f,name):
 tree=ast.parse((here/f).read_text());return next(x for x in tree.body if isinstance(x,ast.FunctionDef) and x.name==name)
def contains(x,code):
 wanted=ast.dump(ast.parse(code).body[0],include_attributes=False)
 return any(ast.dump(y,include_attributes=False)==wanted for y in ast.walk(x))
g=fn('generate.py','make_one_trial');nl=next(x for x in g.body if isinstance(x,ast.If) and ast.unparse(x.test)=='null')
assert contains(nl,'y = y_base.copy()') and contains(g,'y_base = np.asarray(y_star, dtype=float)')
assert contains(g,'y = y + ou_red_noise(t, sigma=red_sigma, rho_days=C.RED_RHO_DAYS, rng=rng)')
assert contains(g,'y = y + rng.normal(0.0, white_sigma, size=len(t))')
n=ast.parse((here/'analysis.py').read_text())
assert contains(n,'nm = np.isfinite(null_snr)')
assert any(isinstance(x,ast.Return) and 'null_snr[nm]' in ast.unparse(x) for x in ast.walk(n))
curve=fn('analysis.py','curve');assert contains(curve,'n_null = len(null_snr)')
s=fn('scoring.py','detection_snr')
assert contains(s,'return float(abs(depth_found) / sigma)')
read=(here/'README-upstream.md').read_text()
assert '30 real TESS light curves' in read and '2400 trials' in read and 'given the true transit duration and impact parameter' in read and '0.0008-0.0030' in read
getcontext().prec=60
alpha=Decimal('0.025')
def upper(n):return Decimal(1)- (alpha.ln()/Decimal(n)).exp()
minimum=next(n for n in range(1,1000) if upper(n)<=Decimal('.01'))
assert minimum==368
# Two independent formula implementations, illustrative IID only.
for size in (30,2400,minimum):
 assert abs(float(upper(size))-(1-math.exp(math.log(.025)/size)))<1e-15
out={'scope':'EXTERNAL_SOURCE_SEMANTICS_NOT_NULL_CERTIFICATE_OR_CALIBRATION','repo':'branefungus/transit-recovery-benchmark-public','commit':'40aa0b75bf23f14bed13b66c8f3fcba7be1b9ace','source_receipts':receipts,'checks':{'null_copies_observed_base':True,'adds_zero_mean_ou_and_white_noise':True,'no_new_transit_injected_does_not_remove_existing_signal':True,'nonfinite_null_snr_dropped_before_denominator':True,'reported_snr_is_depth_over_residual_scatter_not_Hunter_terminal':True,'repeated_trials_share_30_base_stars':True,'duration_and_impact_parameter_provided':True,'depth_range_ppm':[800,3000]},'hypothetical_zero_events_independent_units_at_one_sided_97_5':{str(k):float(upper(k)) for k in (30,2400,367,368)},'minimum_ideal_zero_events_for_one_percent_upper':minimum,'certified_hunter_nulls_added':0,'protectedAccess':False,'target_roster_read':False,'fap':None,'note':'No external target identifiers or data opened; no upstream code executed. 2400 trials are not 2400 independent stellar bases. Denominator 30 is not claimed independent either. If k of m finite null scores pass out of n enrolled, unknown outcomes permit full-cohort proportion in [k/n,(k+n-m)/n]; dropping n-m changes the estimand. Conditional noise mean is the retained base flux, so a real base transit is not removed by zero-mean added noise.'}
(here/'RESULT.json').write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n');print(json.dumps(out,sort_keys=True))
