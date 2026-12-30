from pathlib import Path
import collections as C,csv,json,math,hashlib,sqlite3
from decimal import Decimal as D, ROUND_HALF_EVEN
P=Path(__file__).parent;R=P.parent;T=R/'public-tps-adjudication';H=lambda b:hashlib.sha256(b).hexdigest()
assert H((P/'PLAN.json').read_bytes())=='1950b3b29fdddaf6d944b9f89750ece059997f2b3d87c16f576d92b2b7933273'
base=json.loads((T/'RESULT.json').read_bytes());rec=json.loads((R/'RECOVERY_PLAN.json').read_bytes())
cdpp={};tces={};hashes={}
def read(b):return csv.DictReader(x for x in b.decode('utf-8-sig').splitlines() if x.strip() and not x.startswith('#'))
for q in rec['receipts']:
 s=q['sector'];b=(R/f'CDPP-S{s}.csv').read_bytes();assert H(b)==q['sha256'];hashes['CDPP'+str(s)]=H(b);cdpp[s]={int(r['ticid']) for r in read(b)}
 b=(T/f'TCE-S{s}.csv').read_bytes();assert H(b)==base['official_files_verified'][f'TCE-S{s}']['sha256'];hashes['TCE'+str(s)]=H(b);d=C.defaultdict(list)
 for r in read(b):
  if r['sectors']==f's{s:04d}':d[int(r['ticid'])].append(r)
 tces[s]=d
pairs=[(t,a,b) for a in range(31,35) for b in range(105,110) for t in sorted(cdpp[a]&cdpp[b])]
assert len(pairs)==14869 and len({t for t,a,b in pairs})==6406
assert H(''.join(f'{t}\n' for t in sorted({t for t,a,b in pairs})).encode())=='c494d04abdb06e851a0568243faf1c65a3434fef9786352c82f6139a19a3d549'
good={int(s) for s,r in base['sectors'].items() if r.get('denominator_count_reconciled_NOT_exact_membership')}
fixed={}
for t,a,b in sorted(pairs):
 if a in good and b in good:fixed.setdefault(t,(t,a,b))
def params(r,p):
 try:
  period,epoch,full,dur=[D(r[p+k]) for k in ('_period','_time0bt','_time0','_duration')]
  if not all(x.is_finite() for x in (period,epoch,full,dur)) or min(period,epoch,dur)<=0:return None
  # The epoch offset agreement is checked allowing printed-digit rounding.
  tol=(D(10)**full.as_tuple().exponent+D(10)**epoch.as_tuple().exponent)/2+D('0.00000001')
  if abs(full-epoch-D(2457000))>tol:return None
  return period,epoch,dur/24,r
 except Exception:return None
def check(a,b,p):
 A=params(a,p);B=params(b,p)
 if A is None or B is None:return 'invalid',None
 pa,ea,da,_=A;pb,eb,db,_=B
 ratio=pb/pa
 if abs(ratio-1)>D('.01'):
  return ('harmonic' if any(abs(ratio/h-1)<=D('.01') for h in (D(2),D('0.5'),D(3),D(1)/3)) else 'different_period'),None
 n=((eb-ea)/pa).to_integral_value(rounding=ROUND_HALF_EVEN);m=((ea-eb)/pb).to_integral_value(rounding=ROUND_HALF_EVEN)
 ra=abs(eb-ea-n*pa);rb=abs(ea-eb-m*pb);w=(da+db)/2
 assert abs(float(ra)-abs(math.remainder(float(eb-ea),float(pa))))<1e-8
 try:
  ep,ee,be=(D(a[p+'_period_err']),D(a[p+'_time0bt_err']),D(b[p+'_time0bt_err']))
  sigma=(ee**2+n*n*ep**2+be**2).sqrt() if ep>0 and ee>0 and be>0 else None
 except Exception:sigma=None
 return ('direct_both_phase' if ra<=w and rb<=w else 'direct_A_phase' if ra<=w else 'direct_B_phase' if rb<=w else 'direct_no_phase'),(float(ra*24),float(rb*24),float(w*24),float(sigma*24) if sigma else None)
priority=['direct_both_phase','direct_A_phase','direct_B_phase','direct_no_phase','harmonic','different_period','invalid']
def summarize(ps,p):
 paircnt=C.Counter();comb=C.Counter();hsets=C.defaultdict(set);vals=[];sect=C.defaultdict(C.Counter);states=C.Counter()
 for t,a,b in ps:
  ea=tces[a].get(t,[]);eb=tces[b].get(t,[])
  states[('both' if ea and eb else 'A_only' if ea else 'B_only' if eb else 'neither')]+=1
  if not (ea and eb):continue
  cats=[]
  for x in ea:
   for y in eb:
    c,v=check(x,y,p);cats.append(c);comb[c]+=1
    if v:vals.append(v)
  c=min(cats,key=priority.index);paircnt[c]+=1;hsets[c].add(t);sect[f'{a}-{b}'][c]+=1
 assert sum(paircnt.values())==states['both']
 def med(xs):return sorted(xs)[len(xs)//2] if xs else None
 return {'pairs':len(ps),'hosts':len({t for t,a,b in ps}),'TCE_states':dict(states),'best_category_per_both_listed_pair':dict(paircnt),'distinct_hosts_per_category_nonexclusive':{k:len(v) for k,v in hsets.items()},'all_combinations':dict(comb),'by_sector_pair':{k:dict(v) for k,v in sect.items()},'direct_combinations':len(vals),'median_A_epoch_residual_hours':med([v[0] for v in vals]),'median_B_epoch_residual_hours':med([v[1] for v in vals]),'direct_combinations_with_diagonal_error':sum(v[3] is not None for v in vals),'median_diagonal_error_hours':med([v[3] for v in vals if v[3] is not None])}
# independently check fixed pair selection against SQLite.
db=sqlite3.connect(':memory:');db.execute('create table p(t integer,a integer,b integer)')
db.executemany('insert into p values(?,?,?)',((t,a,b)for t,a,b in pairs if a in good and b in good))
sql=set(db.execute('select p.t,p.a,p.b from p where not exists(select 1 from p q where q.t=p.t and (q.a<p.a or(q.a=p.a and q.b<p.b)))'))
assert sql==set(fixed.values())
out={'source_hashes':hashes,'plan_sha256':H((P/'PLAN.json').read_bytes()),'all_pairs':{p:summarize(pairs,p)for p in ('tce','tcet')},'fixed_pair_per_host_count_reconciled':{p:summarize(list(fixed.values()),p)for p in ('tce','tcet')},'fixed_selection_sqlite_parity':True,'FAP':None,'FPP':None,'NFPP':None,'certified_nulls':0,'protected_access':False}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
