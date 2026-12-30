"""Reconcile Dallas et al. 2026 published aggregate counts (not Hunter calibration)."""
from lxml import html
import pathlib,hashlib,json,re,math
from fractions import Fraction
P=pathlib.Path(__file__).parent
b=(P/'PAPER.html').read_bytes()
assert hashlib.sha256(b).hexdigest()=='cc4e516c8c3fb3ed8f539ac7c49814a163290df352f5d7d3e466bdcadf83e11c'
s=html.fromstring(b)
def rows(tid):
 return [[("".join(c.xpath('.//*[local-name()="math"]/@alttext')) or c.text_content().strip()) for c in r.xpath('./td|./th')] for r in s.xpath(f'//table[@id="{tid}"]//tr')]
def n(x):return int(x.split()[0].replace(',',''))
t1=rows('S3.T1.2'); t2=rows('S3.T2.2');t3=rows('S3.T3.2')
targets=list(map(n,t1[2][1:])); totals=list(map(n,t1[-1][1:]))
assert totals==[sum(n(r[i]) for r in t1[4:-1]) for i in range(1,5)]
assert sum(targets)==185422 and totals[0]+totals[2]==324530
def ratios(x):return tuple(map(lambda z:int(z.replace(',','')),re.search(r'\(([\d,]+)/([\d,]+)\)',x).groups()))
perf=[dict(group=r[0],C=ratios(r[1]),E=ratios(r[2]),R=ratios(r[3]),per_lc=ratios(r[4])) for r in t3[1:]]
snr_removed=list(map(n,t2[2][2:])); total_removed=list(map(n,t2[-1][2:]))
metrics={r[0]:list(map(n,r[2:])) for r in t2[3:-1]}
federated=perf[0]['C'][1]+snr_removed[0]; not_federated=totals[3]-federated
initial=[federated,not_federated,totals[1]]
after_snr=[a-b for a,b in zip(initial,snr_removed)]
removed_post=[a-b for a,b in zip(total_removed,snr_removed)]
survived=[a-b for a,b in zip(initial,total_removed)]
assert survived==[1427,478,159]
assert sum(survived)==perf[0]['R'][1] and perf[0]['E']==(removed_post[2],after_snr[2])
# Sharp combinatorial bounds from marginal rejection counts and observed joint rejection.
# For each metric its exclusive contribution lies between max(0,U-sum(others)) and min(m,U-max(others)).
bounds={}
for j,label in enumerate(['federated','not_federated','no_KOI']):
 m={k:v[j] for k,v in metrics.items()}; U=removed_post[j]
 assert max(m.values())<=U<=sum(m.values())
 bounds[label]={k:[max(0,U-sum(v for i,v in m.items() if i!=k)),min(v,U-max(val for i,val in m.items() if i!=k))] for k,v in m.items()}
# Independently verify sharpness of each endpoint by integer atom feasibility.
import numpy as np
from scipy.optimize import milp,Bounds,LinearConstraint
names=list(metrics)
atoms=list(range(1,1<<len(names)))
M=np.array([[1]*len(atoms)]+[[int(bool(a&(1<<i))) for a in atoms] for i in range(len(names))])
checked=0
for j,label in enumerate(['federated','not_federated','no_KOI']):
 rhs=np.array([removed_post[j]]+[metrics[k][j] for k in names])
 for i,k in enumerate(names):
  for endpoint in bounds[label][k]:
   unique=np.array([int(a==1<<i) for a in atoms])
   aeq=np.vstack([M,unique]);beq=np.append(rhs,endpoint)
   sol=milp(np.zeros(len(atoms)),integrality=np.ones(len(atoms)),bounds=Bounds(0,np.inf),constraints=LinearConstraint(aeq,beq,beq),options={'time_limit':5})
   assert sol.success
   xi=np.rint(sol.x).astype(np.int64)
   assert min(xi)>=0 and np.all(aeq@xi==beq)
   checked+=1
# A host with at least one survivor requires at least one surviving TCE. No row identities available.
# This is a deterministic realized upper bound for the label-negative external cohort only.
upper=Fraction(survived[2],targets[0])
incons=[]
for p in perf:
 e_survivors=p['E'][1]-p['E'][0]
 if e_survivors!=p['per_lc'][0]:incons.append(dict(group=p['group'],implied_E_survivors=e_survivors,reported_per_lc_numerator=p['per_lc'][0]))
assert len(incons)==3
# Cross-check Table 3 all-region plus subgroups exactly where additive.
assert all(tuple(sum(perf[i][k][j] for i in [2,3]) for j in [0,1])==perf[1][k] for k in ['C','E','R'])
assert sum(perf[i]['per_lc'][0] for i in [2,3])==perf[1]['per_lc'][0]
res=dict(source='https://doi.org/10.1088/1538-3873/aeab34',source_html_sha256=hashlib.sha256(b).hexdigest(),
 no_KOI_targets=targets[0],KOI_targets=targets[1],light_curves=totals[0]+totals[2],initial_by_group=initial,after_snr=after_snr,
 survived=survived,removed_post_snr=removed_post,
 exclusive_rejection_bounds=bounds,integer_endpoint_feasibility_checks=checked,external_no_KOI_host_fraction_upper_bound=float(upper),
 external_no_KOI_event_per_curve=float(Fraction(survived[2],totals[0])),
 high_snr_short_period_denominator_discrepancies=incons,
 note='External in-sample TGLC/Corazon/ExoVetter metrics; no-KOI does not mean true-null; host-level distinct count unavailable. The deterministic bound is not probabilistic, not independent validation, not Hunter FAP. No protected data read. Individual metric rejection sets overlap.',fap=None,fpp=None,nfpp=None)
(P/'RESULT.json').write_text(json.dumps(res,indent=2,sort_keys=True)+'\n')
print(json.dumps(res,indent=2,sort_keys=True))
