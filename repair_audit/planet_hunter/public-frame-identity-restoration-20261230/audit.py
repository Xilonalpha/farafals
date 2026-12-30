"""Recover exact public whole observational frame and compare published HALO metadata on unchanged strata."""
import collections,csv,hashlib,json,pathlib,sqlite3
from fractions import Fraction as F
P=pathlib.Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw);p=json.loads((R/'RECOVERY_PLAN.json').read_bytes());d={}
for x in p['receipts']:
 s=x['sector'];b=(R/f'CDPP-S{s}.csv').read_bytes();assert H(b)==x['sha256'];rd=csv.DictReader(z for z in b.decode('utf-8-sig').splitlines()if z.strip()and not z.startswith('#'));rd.fieldnames=[v.strip()for v in rd.fieldnames];rows={}
 for v in rd:
  t=int(v['ticid']);assert t not in rows
  try:n=F(v['rrmscdpp01p0']);assert n>0
  except(ValueError,TypeError,ZeroDivisionError,AssertionError):n=None
  rows[t]=n
 d[s]=rows
pairs=[(t,x,y,d[x][t],d[y][t])for x in (31,32,33,34)for y in (105,106,107,108,109)for t in sorted(d[x].keys()&d[y].keys())];assert len(pairs)==14869 and len({(t,x,y)for t,x,y,*_ in pairs})==len(pairs);hosts={t for t,*_ in pairs};assert len(hosts)==6406
roster=''.join(f'{t}\n'for t in sorted(hosts)).encode();assert H(roster)==plan['previous_complete_public_roster_sha256'];f=P/'LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt'
if f.exists():assert f.read_bytes()==roster
else:f.write_bytes(roster);f.chmod(0o600)
# The prior exact LC/TP/planned/CDPP pair set is a subset of this full CDPP pair set and has identical 14869 cardinality, so equals it. No individual row is selected by later outcomes.
strata={'all_hosts':hosts};nrows={}
for dep in (50,80,120,300,800):
 ss=[r for r in pairs if r[3] is not None and r[4] is not None and max((F(71,10)*F(r[3]))**2,(F(71,10)*F(r[4]))**2)<=F(dep**2*14)];strata[f'{dep}ppm']={r[0]for r in ss};nrows[f'{dep}ppm']=len(ss)
assert [nrows[f'{x}ppm']for x in (50,80,120,300,800)]==[52,302,1221,6585,10064] and [len(strata[f'{x}ppm'])for x in (50,80,120,300,800)]==[25,148,547,2933,4502]
assert H((json.dumps(sorted(strata['50ppm']),separators=(',',':'))+'\n').encode())==plan['previous_weak_roster_sha256']
b=(R/'LOCAL_PUBLIC_HALO_98_METADATA.json').read_bytes();assert H(b)=='5acefa88a8bc710c3ab011a57e58aa7bf6c1c47cfe57354fea93dc25c5f20233';halo={r['tic']:r for r in json.loads(b)};assert len(halo)==98
out={}
with sqlite3.connect(':memory:')as db:
 db.executescript('create table f(s text,t integer,primary key(s,t));create table h(t integer primary key,n integer,nh integer,np integer,v text);');db.executemany('insert into h values (?,?,?,?,?)',[(t,r['N'],r['NH'],r['NP'],r['variability'])for t,r in halo.items()]);db.executemany('insert into f values (?,?)',[(k,t)for k,vs in strata.items()for t in vs]);
 for k,ids in strata.items():
  rs=[halo[t]for t in ids&halo.keys()];c=collections.Counter();
  for x in rs:c.update({'hosts':1,'historical_sectors':x['N'],'good_halo':x['NH'],'good_pipeline':x['NP'],'variability_nonblank':bool(x['variability']),'H_gt_P':x['NH']>x['NP'],'P_gt_H':x['NP']>x['NH'],'equal':x['NH']==x['NP']})
  c={a:int(v)for a,v in c.items()};assert db.execute('select count(*) from f join h using(t) where s=?',(k,)).fetchone()[0]==len(rs);assert db.execute('select coalesce(sum(n),0),coalesce(sum(nh),0),coalesce(sum(np),0) from f join h using(t) where s=?',(k,)).fetchone()==tuple(c.get(z,0)for z in ('historical_sectors','good_halo','good_pipeline'));out[k]={'hosts':len(ids),'HALO_exact_host_matches':len(rs),'HALO_quality_margins':c,'HALO_raw_label_counts':dict(collections.Counter(x['variability']or 'UNCLASSIFIED_BLANK'for x in rs))}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'complete_public_roster_sha256':H(roster),'public_hosts':len(hosts),'public_paired_visits':len(pairs),'exact_prior_cardinalities_and_roster_digest':True,'exact_prior_weak_roster_digest':True,'strata':out,'independent_SQLite_count_parity':True,'protected_access':False,'photometry_downloads':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
