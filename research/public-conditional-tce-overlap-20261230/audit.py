from pathlib import Path
import collections as C,csv,json,math,hashlib,sqlite3
from fractions import Fraction as F
P=Path(__file__).parent;R=P.parent;T=R/'public-tps-adjudication';A=R/'public-astrometry-position';H=lambda b:hashlib.sha256(b).hexdigest()
prior=json.loads((T/'RESULT.json').read_bytes());rec=json.loads((R/'RECOVERY_PLAN.json').read_bytes())
pl=json.loads((A/'CORRECTED_RECOVERY.json').read_bytes())['receipts'];cdpp={};tces={};planned={};hashes={}
def read(b):
 r=csv.DictReader(x for x in b.decode('utf-8-sig').splitlines() if x.strip() and not x.startswith('#'));r.fieldnames=[x.strip() for x in r.fieldnames];return r
def precision(v):
 try:
  f=F(v);assert f>0
  return sum(f>k for k in (100,300,1000))
 except (ValueError,TypeError,ZeroDivisionError,AssertionError):return 'missing'
def mag(v):
 try:return F(v)//2
 except (ValueError,TypeError,ZeroDivisionError):return 'missing'
for q in rec['receipts']:
 s=q['sector'];b=(R/f'CDPP-S{s}.csv').read_bytes();assert H(b)==q['sha256'];hashes['CDPP'+str(s)]=H(b);cdpp[s]={int(r['ticid']):(precision(r['rrmscdpp01p0']),mag(r['tmag'])) for r in read(b)}
 b=(T/f'TCE-S{s}.csv').read_bytes();assert H(b)==prior['official_files_verified'][f'TCE-S{s}']['sha256'];hashes['TCE'+str(s)]=H(b)
 tces[s]={int(r['ticid'])for r in read(b) if r['sectors']==f's{s:04d}'}
for q in pl:
 s=q['sector'];b=(A/f'planned-S{s}.csv').read_bytes();assert H(b)==q['sha256'] and q['matches_prior'];hashes['PLANNED'+str(s)]=H(b)
 d=C.defaultdict(set)
 for r in read(b):
  try:
   c,ccd=int(r['Camera']),int(r['CCD'])
   if 1<=c<=4 and 1<=ccd<=4:d[int(r['TICID'])].add((c,ccd))
  except (ValueError,TypeError):continue
 planned[s]={t:next(iter(v)) for t,v in d.items() if len(v)==1}
pairs=[(t,a,b) for a in range(31,35) for b in range(105,110) for t in sorted(cdpp[a].keys()&cdpp[b].keys())]
assert len(pairs)==14869 and len({t for t,a,b in pairs})==6406
assert H(''.join(f'{t}\n' for t in sorted({t for t,a,b in pairs})).encode())=='c494d04abdb06e851a0568243faf1c65a3434fef9786352c82f6139a19a3d549'
good={int(s) for s,r in prior['sectors'].items() if r.get('denominator_count_reconciled_NOT_exact_membership')}
fixed={}
for t,a,b in sorted(pairs):
 if a in good and b in good:fixed.setdefault(t,(t,a,b))
assert len(fixed)==3249
strata=[C.defaultdict(C.Counter)for i in range(5)]
db=sqlite3.connect(':memory:');db.execute('create table x(t integer primary key,A integer,B integer,s0 text,s1 text,s2 text,s3 text,s4 text)')
for t,a,b in fixed.values():
 x,y=int(t in tces[a]),int(t in tces[b]);z=cdpp[a][t];w=cdpp[b][t]
 keys=[(),(a,b),(a,b,z[0],w[0]),(a,b,z[0],w[0],z[1]),(a,b,z[0],w[0],z[1],planned[a].get(t,'unknown'),planned[b].get(t,'unknown'))]
 for d,k in zip(strata,keys):d[k][x,y]+=1
 db.execute('insert into x values(?,?,?,?,?,?,?,?)',(t,x,y,*map(repr,keys)))
def stats(groups):
 N=O=forced=ng=inform=ninform=singleton=0;ex=V=num=den=F(0);out=C.Counter()
 for c in groups:
  v,w,z,q=(c[1,1],c[1,0],c[0,1],c[0,0]);n=v+w+z+q;a=v+w;b=v+z
  N+=n;O+=v;ng+=1;singleton+=n==1;out.update(c);ex+=F(a*b,n);forced+=max(0,a+b-n)
  num+=F(v*q,n);den+=F(w*z,n)
  if n>1 and 0<a<n and 0<b<n:
   inform+=1;ninform+=n;V+=F(a*(n-a)*b*(n-b),n*n*(n-1))
 assert N==3249 and O==167 and out=={(1,1):167,(1,0):104,(0,1):50,(0,0):2928}
 return {'groups':ng,'singleton_groups':singleton,'informative_both_margins_groups':inform,'hosts_in_informative_groups':ninform,'observed_both':O,'expected_both_hypothetical_uniform_exact':str(ex),'expected_both_hypothetical_uniform':float(ex),'observed_expected_ratio':float(F(O)/ex) if ex else None,'forced_minimum_overlap':forced,'expected_minus_forced_overlap':float(ex-forced),'hypothetical_variance':float(V),'Mantel_Haenszel_descriptive_odds_ratio':float(num/den)if den else None}
result=[]
for i,d in enumerate(strata):
 sql=C.defaultdict(C.Counter)
 for g,a,b,n in db.execute(f'select s{i},A,B,count(*) from x group by s{i},A,B'):sql[g][a,b]=n
 assert {repr(k):v for k,v in d.items()}==dict(sql)
 result.append(stats(d.values()))
print(json.dumps({'source_hashes':hashes,'plan_sha256':H((P/'PLAN.json').read_bytes()),'distinct_TICs':len(fixed),'conditional_stratifications':dict(zip(['unstratified','sector_pair','sector_CDPP','sector_CDPP_Tmag','sector_CDPP_Tmag_detectors'],result)),'SQLite_exact_group_parity':True,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},sort_keys=True,indent=2))
