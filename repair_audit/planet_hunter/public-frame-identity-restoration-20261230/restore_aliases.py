"""Recover original whole-public resolver bytes after local reset. No protected membership."""
import collections,hashlib,json,pathlib,re,sqlite3,zipfile
P=pathlib.Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();p=(P/'PLAN.json').read_bytes();plan=json.loads(p)
raw=(P/'LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt').read_bytes();assert H(raw)==plan['previous_complete_public_roster_sha256'];ids=list(map(int,raw.splitlines()));assert len(ids)==len(set(ids))==6406;assert (P/'RESOLVER.exit').read_text().strip()=='0' and (P/'RESOLVER.transfer').read_text().startswith('http=200 ')
b=(P/'RESOLVER.txt').read_bytes();assert H(b)==plan['previous_full_resolver_raw_sha256'];ls=b.decode('utf-8-sig').splitlines();assert ls[0].split('|')==['Target','TIC ID','GaiaDR2','GaiaDR3','KIC','EPIC'];assert len(ls)==len(ids)+1
rec=[]
def parse(s):
 if not s.strip():return []
 v=re.split(r'[,;\s]+',s.strip());assert all(re.fullmatch(r'[1-9]\d*',x)for x in v);a=list(map(int,v));assert all(0<x<2**63 for x in a);return sorted(set(a))
for l in ls[1:]:
 a=l.split('|');assert len(a)==6;rec.append({'tic':int(a[0]),'resolved':parse(a[1]),'dr2':parse(a[2]),'dr3':parse(a[3]),'kic':parse(a[4]),'epic':parse(a[5])})
assert [r['tic']for r in rec]==ids;assert all(r['resolved']==[r['tic']]for r in rec)
m=(json.dumps(rec,sort_keys=True,separators=(',',':'))+'\n').encode();assert H(m)==plan['previous_full_map_sha256'];out=P/'LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json'
if out.exists():assert out.read_bytes()==m
else:out.write_bytes(m);out.chmod(0o600)
w=(R/'LOCAL_RECOVERED_FROZEN_WEAK_50PPM.json').read_bytes();assert H(w)==plan['previous_weak_roster_sha256'];weak=set(json.loads(w));assert len(weak)==25
selected=[r for r in rec if r['tic']in weak];both=sum(len(r['dr2'])==len(r['dr3'])==1 for r in selected);assert len(selected)==25 and both==23
# Independently verify counts without floating-point ID conversion.
with sqlite3.connect(':memory:')as db:
 db.executescript('create table t(t integer primary key,w integer);create table a(t integer,k text,v integer,primary key(t,k,v));');db.executemany('insert into t values(?,?)',[(r['tic'],int(r['tic']in weak))for r in rec]);db.executemany('insert into a values(?,?,?)',[(r['tic'],k,v)for r in rec for k in ('dr2','dr3')for v in r[k]]);assert db.execute('select count(*) from t where w=1 and (select count(*) from a where a.t=t.t and k=\'dr3\')=1 and (select count(*) from a where a.t=t.t and k=\'dr2\')=1').fetchone()[0]==23
# Private, compact original-byte checkpoint. Do not send to GitHub or external provider.
manifest={'LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt':H(raw),'RESOLVER.txt':H(b)};dest=P/'SINTESYS-private-public-frame-resolver-recovery.zip';
with zipfile.ZipFile(dest,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
 for name,data in [('LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt',raw),('RESOLVER.txt',b)]:z.writestr(name,data)
 z.writestr('MANIFEST.sha256',''.join(f'{v}  {k}\n'for k,v in sorted(manifest.items())))
with zipfile.ZipFile(dest)as z:assert z.testzip()is None and all(H(z.read(k))==v for k,v in manifest.items());assert len(z.namelist())==3
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(p),'full_roster_sha256':H(raw),'provider_response_sha256':H(b),'canonical_map_sha256':H(m),'restored_exact_original_bytes':True,'exact_full_TICs':len(rec),'both_single_nominal_gaia':sum(len(r['dr2'])==len(r['dr3'])==1 for r in rec),'frozen_weak_hosts':len(selected),'weak_both_single_nominal_gaia':both,'weak_both_different_numeric_gaia':sum(len(r['dr2'])==len(r['dr3'])==1 and r['dr2']!=r['dr3']for r in selected),'private_checkpoint_sha256':H(dest.read_bytes()),'private_checkpoint_bytes':dest.stat().st_size,'private_manifest_payloads':len(manifest),'independent_SQLite_count_parity':True,'target_astrometry_not_reacquired':True,'protected_access':False,'photometry_downloads':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
