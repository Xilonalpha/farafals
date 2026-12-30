"""One whole public-frame nominal resolver response; no protected roster read or transmitted."""
import collections,hashlib,json,re,sqlite3
from pathlib import Path
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();p=(P/'RESOLVER_PLAN.json').read_bytes();plan=json.loads(p);assert H(p)=='2935600b8b06bdf4d25ecd52ec32326d88111432389d249da7e34e2db009fc72'
raw=(P/'LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt').read_bytes();assert H(raw)==plan['list_sha256'];ids=list(map(int,raw.splitlines()));assert len(ids)==len(set(ids))==6406;assert (P/'RESOLVER.exit').read_text().strip()=='0';assert (P/'RESOLVER.transfer').read_text().startswith('http=200 ')
b=(P/'RESOLVER.txt').read_bytes();ls=b.decode('utf-8-sig').splitlines();assert ls[0].split('|')==['Target','TIC ID','GaiaDR2','GaiaDR3','KIC','EPIC'];assert len(ls)==len(ids)+1
rec=[]
def parse(s):
 if not s.strip():return []
 v=re.split(r'[,;\s]+',s.strip());assert all(re.fullmatch(r'[1-9]\d*',x)for x in v);a=list(map(int,v));assert all(0<x<2**63 for x in a);return sorted(set(a))
for l in ls[1:]:
 a=l.split('|');assert len(a)==6;rec.append({'tic':int(a[0]),'resolved':parse(a[1]),'dr2':parse(a[2]),'dr3':parse(a[3]),'kic':parse(a[4]),'epic':parse(a[5])})
assert [r['tic']for r in rec]==ids
weak=set(json.loads((R/'public-paired-astronomical-qualification/LOCAL_FROZEN_WEAK_50PPM.json').read_bytes()));assert len(weak)==25 and weak<=set(ids)
rev=collections.defaultdict(set)
for r in rec:
 for k in ('dr2','dr3','kic','epic'):
  for v in r[k]:rev[k,v].add(r['tic'])
def summary(rows):
 c=collections.Counter();
 for r in rows:
  t=r['tic'];c['rows']+=1;c['exact_TIC']+=r['resolved']==[t]
  for k in ('dr2','dr3','kic','epic'):
   c[k+'_present']+=bool(r[k]);c[k+'_multiple']+=len(r[k])>1;c[k+'_shared_in_whole_frame']+=any(len(rev[k,v])>1 for v in r[k])
  c['both_single_nominal_gaia']+=len(r['dr2'])==len(r['dr3'])==1;c['both_single_same_numeric']+=len(r['dr2'])==len(r['dr3'])==1 and r['dr2']==r['dr3'];c['both_single_different_numeric']+=len(r['dr2'])==len(r['dr3'])==1 and r['dr2']!=r['dr3'];c['unique_exact_TIC_and_both_gaia_nominal']+=r['resolved']==[t] and len(r['dr2'])==len(r['dr3'])==1 and all(len(rev[k,v])==1 for k in ('dr2','dr3')for v in r[k])
 return dict(c)
rs=[r for r in rec if r['tic']in weak];allc=summary(rec);wc=summary(rs)
with sqlite3.connect(':memory:')as db:
 db.executescript('create table t(t integer primary key,w integer,ex integer);create table a(t integer,k text,v integer,primary key(t,k,v));');db.executemany('insert into t values(?,?,?)',[(r['tic'],int(r['tic']in weak),int(r['resolved']==[r['tic']]))for r in rec]);db.executemany('insert into a values(?,?,?)',[(r['tic'],k,v)for r in rec for k in ('dr2','dr3','kic','epic')for v in r[k]])
 for where,s in [('1',allc),('w=1',wc)]:
  assert db.execute('select count(*),sum(ex) from t where '+where).fetchone()==(s['rows'],s['exact_TIC'])
  for k in ('dr2','dr3','kic','epic'):assert db.execute('select count(distinct t.t) from t join a using(t) where '+where+' and k=?',(k,)).fetchone()[0]==s[k+'_present']
# Preserve public nominal map locally; no cohort-specific identity list in public output.
m=(json.dumps(rec,sort_keys=True,separators=(',',':'))+'\n').encode();out=P/'LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json'
if out.exists():assert out.read_bytes()==m
else:out.write_bytes(m);out.chmod(0o600)
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(p),'provider_response_sha256':H(b),'provider_response_bytes':len(b),'public_map_sha256':H(m),'whole_frame':allc,'frozen_weak_50ppm_metadata_only':wc,'independent_SQLite_count_parity':True,'nominal_not_physical_astrometry':True,'protected_roster_access':False,'protected_membership_checked':False,'photometry_access':False,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
