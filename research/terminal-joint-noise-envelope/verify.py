import csv,json,pathlib,math,collections,decimal,hashlib
from fractions import Fraction as F
D=decimal.Decimal;decimal.getcontext().prec=60;p=pathlib.Path(__file__).parent
inp=list(csv.reader((p/'INPUT.tsv').open(),delimiter='\t'));out=list(csv.reader((p/'KOTLIN.tsv').open(),delimiter='\t'));assert len(inp)==len(out)==297
def dec(f):return D(f.numerator)/D(f.denominator)
g=collections.defaultdict(collections.Counter);exact=0;worst=0.
for x,y in zip(inp,out):
 assert x[:4]==y[:4]
 i,model,first,passed=map(int,x[:4]);a,sa,b,sb=map(F,x[4:]);assert sa>0 and sb>0
 u=1/sa;v=1/sb;za=a/sa;zb=b/sb;num=u*za+v*zb;best=max(F(0),za,zb)
 # Exact rational sign-preserving comparison (no square-root rounding).
 imp0=best>0 and num>0 and num*num>best*best*(u*u+v*v)
 imp1=best>0 and num>0 and num>best*(u+v)
 assert not imp1 # convex combination z1=(u za+v zb)/(u+v)
 crit=(num*num/(best*best)-u*u-v*v)/(2*u*v) if best>0 and num>0 else None
 if crit is not None:assert crit<=1 and (crit>0)==imp0
 assert [int(imp0),int(imp1)]==list(map(int,y[-2:]));exact+=2
 vals=[dec(za),dec(zb),dec((u*u*a+v*v*b)/(u*u+v*v)),dec(num)/dec(u*u+v*v).sqrt(),dec(num/(u+v))]
 if crit is not None:vals.append(dec(crit))
 else:assert y[9]=='NaN'
 for z,t in zip(vals,y[4:]):
  q=float(t);ref=float(z);e=abs(q-ref)/max(1.,abs(ref));worst=max(worst,e);assert e<2e-12
 groups=['all',f'model_{model}']
 if first:groups+=['deduplicated',f'deduplicated_model_{model}']
 if passed:groups+=['actual_repeat_morphology_pass']
 for group in groups:
  c=g[group];c['instances']+=1;c['positive_A_and_B']+=za>0 and zb>0;c['opposite_sign']+=za*zb<0;c['pooled_positive']+=num>0
  c['rho0_pooled_exceeds_best_component']+=imp0;c['rho1_pooled_exceeds_best_component']+=imp1
  c['rho0_pool_gain_requires_rho_below_0_25']+=bool(imp0 and crit<=F(1,4))
  c['rho0_pool_gain_requires_rho_below_0_5']+=bool(imp0 and crit<=F(1,2))
  c['rho0_pool_gain_requires_rho_below_0_75']+=bool(imp0 and crit<=F(3,4))
  c['rho0_pool_gain_requires_rho_below_0_9']+=bool(imp0 and crit<=F(9,10))
  c['rho0_pooled_below_A']+=num<=0 or (num*num<za*za*(u*u+v*v) and za>0)
print(json.dumps({'scope':'CONDITIONAL_COMMON_DEPTH_UNCERTAINTY_ENVELOPE_NOT_FAP','input_sha256':hashlib.sha256((p/'INPUT.tsv').read_bytes()).hexdigest(),'exact_rational_inequality_checks':exact,'max_scaled_Kotlin_error':worst,'counts':g,'actual_cross_sector_covariance_estimated':False,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
