"""Aggregate orbital label checks, not identity certification or validation."""
from pathlib import Path
import collections,csv,decimal,hashlib,io,json,re
p=Path(__file__).parent; p0=p.parent; base=p0.parent.parent
H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes()); D=decimal.Decimal
def pinned(f,h):
 b=f.read_bytes();assert H(b)==h;return b
def table(b):return list(csv.DictReader(io.StringIO(b.decode('utf-8-sig'))))
def num(s):
 try:q=D(s.strip());return q if q.is_finite() else None
 except (decimal.InvalidOperation,AttributeError):return None
def pos(s):
 q=num(s);return q if q is not None and q>0 else None
def exointerval(q):
 v=pos(q['Period (days)']);s=pos(q['Period (days) err'])
 return (v-s,v+s) if v is not None and s is not None and v>s else None
def nasainterval(q):
 v=pos(q['pl_orbper']);a=pos(q['pl_orbpererr1']);b=num(q['pl_orbpererr2'])
 return (v+b,v+a) if v is not None and a is not None and b is not None and b<0 and v+b>0 and q['pl_orbperlim'].strip()=='0' else None
def overlap(a,b):return max(a[0],b[0])<=min(a[1],b[1])
ratios=[D(2),D(3),D(1)/2,D(1)/3]
def tic(s):
 m=re.fullmatch(r'TIC\s+(\d+)',s.strip(),re.I)
 return int(m[1]) if m else None
surv=json.loads(pinned(p0/'PRIVATE_POSITIVE_FRAME_AFTER_BLIND_FILTER.json',plan['frozen_survivor_sha256']));assert len(surv)==811
toi=table(pinned(base/'ctoi-prospective-metadata/tois.csv',plan['exofop_sha256']))
by_event={(int(q['TIC ID']),q['TOI']):q for q in toi};assert len(by_event)==len(toi)
events=[(r['tic'],by_event[r['tic'],e[0]],e[1]) for r in surv for e in r['events']];assert len(events)==913
receipts=json.loads((p/'RECEIPTS.json').read_bytes());assert len(receipts)==2 and all(r['complete'] and r['status']==200 for r in receipts)
cc=table(pinned(p/'count.csv',receipts[0]['sha256']));assert len(cc)==1
rows=table(pinned(p/'rows.csv',receipts[1]['sha256']));assert len(rows)==int(cc[0]['n']) and len({q['pl_name'] for q in rows})==len(rows)
byhost=collections.defaultdict(list)
for q in rows:
 t=tic(q['tic_id'])
 if t is not None:byhost[t].append(q)

# Only aggregate distinct labels, and diagnostic geometry on existing public metadata.
matches=collections.defaultdict(list);eligible=set();S=collections.Counter();hostids=set()
for t,q,depth in events:
 a=exointerval(q);same=byhost[t];valid=[(v,nasainterval(v)) for v in same];complete=[(v,b) for v,b in valid if b is not None]
 direct=[v for v,b in complete if a is not None and overlap(a,b)]
 if len(direct)!=1:continue
 matches[(t,direct[0]['pl_name'])].append(q['TOI'])
 S['unique_period_rows']+=1
 if len(complete)!=len(same):S['other_orbits_missing_errors']+=1
 if q['TFOPWG Disposition'].strip() in ('CP','KP'):S['CP_KP']+=1
 eligible.add((t,q['TOI']));hostids.add(t)
assert len(eligible)==523

from scipy.optimize import milp,linprog,Bounds,LinearConstraint
from scipy.sparse import csc_matrix
import numpy as np
rows=surv

from scipy.stats import binom
from math import comb,fsum

def cap(stratum):
 T=set()
 for r in rows:
  for label,dep,per in r['events']:
   if (r['tic'],label) not in eligible or (stratum is not None and dep!=stratum):continue
   s=by_event[r['tic'],label]['Sectors'].strip()
   if not re.fullmatch(r'[0-9]+(?:\s*[,;]\s*[0-9]+)*',s):continue
   sec={int(x) for x in re.split(r'\s*[,;]\s*',s)}
   for a in r['A_options']:
    if a['detector'][0] not in sec:continue
    for b in r['B_options']:
     if b['detector'][0] in sec:T.add((r['tic'],tuple(a['detector']),tuple(b['detector'])))
 triples=sorted(T);nodes=sorted({('H',t) for t,a,b in triples}|{('A',a) for t,a,b in triples}|{('B',b) for t,a,b in triples});index={k:i for i,k in enumerate(nodes)}
 rr=[];cc=[];ids=[]
 for j,(t,a,b) in enumerate(triples):
  q=[index['H',t],index['A',a],index['B',b]];rr.extend(q);cc.extend([j,j,j]);ids.append(q)
 A=csc_matrix((np.ones(len(rr)),(rr,cc)),shape=(len(nodes),len(triples)))
 m=milp(-np.ones(len(triples)),integrality=np.ones(len(triples)),bounds=Bounds(0,1),constraints=LinearConstraint(A,np.zeros(len(nodes)),np.ones(len(nodes))),options={'time_limit':30,'mip_rel_gap':0.0})
 assert m.x is not None
 x=np.rint(m.x).astype(int);assert np.max(abs(m.x-x))<1e-5 and (A@x<=1).all() and (x>=0).all() and (x<=1).all();val=int(x.sum())
 sol=linprog(-np.ones(len(triples)),A_ub=A,b_ub=np.ones(len(nodes)),bounds=(0,None),method='highs',options={'time_limit':10})
 assert sol.success;D=1000000;w=np.ceil(np.maximum(0,-sol.ineqlin.marginals)*D).astype(np.int64)
 for a,b,c in ids:
  deficit=D-int(w[a]+w[b]+w[c])
  if deficit>0:w[a]+=deficit
 assert (w>=0).all() and all(int(w[a]+w[b]+w[c])>=D for a,b,c in ids)
 num=int(w.sum());upper=num//D;assert val<=upper
 return {'hosts':len({t for t,a,b in triples}),'triples':len(triples),'verified_feasible':val,'rational_dual_numerator':num,'denominator':D,'integer_upper':upper,'exact_optimum':val==upper}

def power(n,d,g):
 q=(1+g/d)/2
 k=np.arange(n+1);cut=binom.isf(.025,k,.5).astype(int)+1
 # scipy isf is smallest x with SF(x)<=alpha; reject W>=x+1.
 crit=np.array([next((w for w in range(int(k0)+1) if binom.sf(w-1,k0,.5)<=.025),int(k0)+1) for k0 in k]) if n<=20 else cut
 assert np.all(binom.sf(crit-1,k,.5)<=.025+1e-14)
 assert np.all((crit==0)|(binom.sf(crit-2,k,.5)>.025-1e-14))
 return float(np.sum(binom.pmf(k,n,d)*binom.sf(crit-1,k,q)))
# Independent direct binomial integer tails for each n.
def direct(n,d,g):
 q=(1+g/d)/2
 vals=[]
 for k in range(n+1):
  tail=0;crit=k+1
  for w in range(k,-1,-1):
   tail+=comb(k,w)
   if tail*40>2**k:break
   crit=w
  p=fsum(comb(k,w)*q**w*(1-q)**(k-w) for w in range(crit,k+1))
  vals.append(comb(n,k)*d**k*(1-d)**(n-k)*p)
 return fsum(vals)
N=[244,349,458,414,100,125,541]
comparisons=[]
for n in N:
 for g in [.05,.10]:
  a=power(n,.125,g);b=direct(n,.125,g);assert abs(a-b)<2e-12
  comparisons.append({'hypothetical_n':n,'gain':g,'discordance':.125,'power':a,'independent_abs_error':abs(a-b)})
print(json.dumps({'scope':'CONDITIONAL_DESIGN_ONLY_NOT_EMPIRICAL_POWER','plan_sha256':H((p/'POWER_PLAN.json').read_bytes()),'by_depth':{s:cap(s) for s in ['80-<120','120-<300','300-<800','>=800']},'conditional_power':comparisons,'certified_independent_hosts':0,'FAP':None,'protected_access':False},sort_keys=True,indent=2))
