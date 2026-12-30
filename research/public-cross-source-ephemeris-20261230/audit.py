from pathlib import Path
import collections as C,csv,json,math,hashlib,sqlite3
from decimal import Decimal as D
from bisect import bisect_right
P=Path(__file__).parent;R=P.parent;T=R/'public-tps-adjudication';A=R/'public-astrometry-position';H=lambda b:hashlib.sha256(b).hexdigest()
assert H((P/'PLAN.json').read_bytes())=='f40d312bb1d0ad07671f17e880f776d4dae18eb54d7548c602883a6ec95fab4d'
base=json.loads((T/'RESULT.json').read_bytes());rec=json.loads((R/'RECOVERY_PLAN.json').read_bytes())
pl=json.loads((A/'CORRECTED_RECOVERY.json').read_bytes())['receipts'];cdpp={};tces={};planned={};hashes={}
def read(b):return csv.DictReader(x for x in b.decode('utf-8-sig').splitlines() if x.strip() and not x.startswith('#'))
for q in rec['receipts']:
 s=q['sector'];b=(R/f'CDPP-S{s}.csv').read_bytes();assert H(b)==q['sha256'];hashes['CDPP'+str(s)]=H(b);cdpp[s]={int(r['ticid']) for r in read(b)}
 b=(T/f'TCE-S{s}.csv').read_bytes();assert H(b)==base['official_files_verified'][f'TCE-S{s}']['sha256'];hashes['TCE'+str(s)]=H(b)
 tces[s]=[r for r in read(b) if r['sectors']==f's{s:04d}']
for q in pl:
 s=q['sector'];b=(A/f'planned-S{s}.csv').read_bytes();assert H(b)==q['sha256'] and q['matches_prior'];hashes['PLANNED'+str(s)]=H(b)
 d=C.defaultdict(set)
 for r in read(b):
  try:
   c,ccd,ra,dec=int(r['Camera']),int(r['CCD']),float(r['RA']),float(r['Dec'])
   if 1<=c<=4 and 1<=ccd<=4 and 0<=ra<360 and -90<=dec<=90:d[int(r['TICID'])].add((c,ccd,ra,dec))
  except (ValueError,TypeError):continue
 planned[s]={t:next(iter(v)) for t,v in d.items() if len(v)==1}
pairs=[(t,a,b) for a in range(31,35) for b in range(105,110) for t in sorted(cdpp[a]&cdpp[b])]
assert len(pairs)==14869 and len({t for t,a,b in pairs})==6406
assert H(''.join(f'{t}\n' for t in sorted({t for t,a,b in pairs})).encode())=='c494d04abdb06e851a0568243faf1c65a3434fef9786352c82f6139a19a3d549'
frame={s:set() for s in cdpp}
for t,a,b in pairs:frame[a].add(t);frame[b].add(t)
assert sum(map(len,frame.values()))==20154
def pars(r,p):
 try:
  pd,ed,fd,dd=(D(r[p+k]) for k in ('_period','_time0bt','_time0','_duration'))
  if not all(x.is_finite() for x in (pd,ed,fd,dd)) or min(pd,ed,dd)<=0:return None
  tol=(D(10)**fd.as_tuple().exponent+D(10)**ed.as_tuple().exponent)/2+D('0.00000001')
  if abs(fd-ed-D(2457000))>tol:return None
  return (pd,ed,dd/24,int(r['ticid']),r['tceid'])
 except Exception:return None
def detector(s,t,u):
 a=planned[s].get(t);b=planned[s].get(u)
 return 'unknown' if a is None or b is None else 'same_CCD' if a[:2]==b[:2] else 'same_camera_different_CCD' if a[0]==b[0] else 'different_camera'
def distance(s,t,u):
 a=planned[s].get(t);b=planned[s].get(u)
 if a is None or b is None:return None
 x,y,z,w=map(math.radians,(a[2],a[3],b[2],b[3]));h=math.sin((y-w)/2)**2+math.cos(y)*math.cos(w)*math.sin((x-z)/2)**2
 return math.degrees(2*math.asin(math.sqrt(max(0,min(1,h)))))*3600
def check(s,p):
 allv=[pars(r,p) for r in tces[s]];v=sorted(x for x in allv if x is not None)
 periods=[x[0] for x in v];den=C.Counter();period=C.Counter();phase=C.Counter();spatial=C.Counter();edge=set();framehits=set();comb_pairs=[]
 by=C.Counter(x[3] for x in v);frame_count=sum(n for t,n in by.items()if t in frame[s])
 # Independent exact denominator formula by host counts: total cross-host pairs minus all nonframe cross-host pairs.
 def cp(ns):return (sum(ns)**2-sum(n*n for n in ns))//2
 exp=cp(list(by.values()))-cp([n for t,n in by.items()if t not in frame[s]])
 # All denominators through detector partitions, counted algebraically.
 groups=C.defaultdict(C.Counter)
 for _,_,_,t,_ in v:
  a=planned[s].get(t);groups[None if a is None else a[:2]][t]+=1
 def counts(g):return cp(list(g.values()))-cp([n for t,n in g.items()if t not in frame[s]])
 known=C.Counter()
 for g,c in groups.items():
  if g is not None:known.update(c)
 den['unknown']=exp-counts(known)
 den['same_CCD']=sum(counts(c)for g,c in groups.items()if g is not None)
 cam=C.defaultdict(C.Counter)
 for g,c in groups.items():
  if g is not None:cam[g[0]].update(c)
 den['same_camera_different_CCD']=sum(counts(c)for c in cam.values())-den['same_CCD']
 den['different_camera']=counts(known)-sum(counts(c)for c in cam.values())
 assert sum(den.values())==exp
 for i,(pa,ea,da,t,id_) in enumerate(v):
  for pb,eb,db,u,jd in v[i+1:bisect_right(periods,pa*D('1.01'))]:
   if t==u or (t not in frame[s] and u not in frame[s]):continue
   g=detector(s,t,u);period[g]+=1;dt=eb-ea
   ra=abs(dt-(dt/pa).to_integral_value()*pa);rb=abs(dt-(dt/pb).to_integral_value()*pb);w=(da+db)/2
   assert abs(float(ra)-abs(math.remainder(float(dt),float(pa))))<1e-8
   if ra>w or rb>w:continue
   phase[g]+=1;edge.add(tuple(sorted((t,u))));comb_pairs.append((id_,jd))
   framehits.update(x for x in (t,u)if x in frame[s])
   d=distance(s,t,u);k='unknown' if d is None else 'le_120arcsec' if d<=120 else '120arcsec_to_1degree' if d<=3600 else 'gt_1degree'
   spatial[k]+=1
   if t in frame[s] and u in frame[s]:spatial['both_frame_event_pairs']+=1
 # Verify unique event pairs and independent SQL pair collapse.
 db=sqlite3.connect(':memory:');db.execute('create table e(a text,b text)');db.executemany('insert into e values(?,?)',comb_pairs)
 assert db.execute('select count(*) from (select distinct a,b from e)').fetchone()[0]==sum(phase.values())
 assert all(phase[k]<=period[k]<=den[k] for k in den)
 return {'valid_events':len(v),'missing_invalid_events':len(allv)-len(v),'public_frame_events':frame_count,'public_frame_hosts_with_valid_event':sum(t in frame[s] for t in by),'distinct_TIC_candidate_event_pairs':exp,'denominator_by_detector':dict(den),'period_only_or_both_by_detector':dict(period),'period_and_phase_by_detector':dict(phase),'period_and_phase_by_nominal_separation':dict(spatial),'distinct_TIC_pairs_with_match':len(edge),'distinct_public_frame_hosts_with_match':len(framehits)}
out={'plan_sha256':H((P/'PLAN.json').read_bytes()),'source_hashes':hashes,'sectors':{p:{str(s):check(s,p) for s in sorted(tces)}for p in ('tce','tcet')},'scientifically_certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
