"""Public-only association, no protected roster read or outbound subset request."""
import pathlib,hashlib,json,re,collections,sqlite3
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'PUBLIC_CATALOG_ALL_221.txt').read_bytes();assert H(raw)=='9272e6a7029ab659ed2165948efda8f83699338c1b65f18d529a702066053fe2';ids=list(map(int,raw.splitlines()));assert len(ids)==len(set(ids))==221
table=(P.parent/'table2.txt').read_bytes();assert H(table)=='2768f92accbd26b58de424435f5c8dd4e100cf271a899e474fb112a7b0a035ac'
truth={int(l[:9]):int(l[10:29])for l in table.decode().splitlines()if len(l)>=401 and re.fullmatch(r'\s*\d+',l[:9])};assert set(truth)==set(ids)
fr=(P.parent/'LOCAL_FROZEN_SB2_FRAME.json').read_bytes();assert H(fr)=='b9179a6fde4cc0135fc4157742769ba2d93c9d736cbf3d688ea68588a8483977';frozen={r['tic']:r['gaia_dr3']for r in json.loads(fr)};assert len(frozen)==135 and all(truth[t]==g for t,g in frozen.items())
source=(P/'RESPONSE.txt').read_bytes();assert H(source)=='b2285a718bbb2b2e9324979455f960cedd7f2bb530fdb651b7e49da2f594363f' and (P/'TRANSFER.txt').read_text().startswith('http=200 ')
lines=source.decode().splitlines();assert lines[0].split('|')==['Target','TIC ID','GaiaDR2','GaiaDR3','KIC','EPIC']
def aliases(s):
 if not s.strip():return []
 parts=re.split(r'[,;\s]+',s.strip());assert all(re.fullmatch(r'\d+',x)for x in parts);v=list(map(int,parts));assert all(0<x<2**63 for x in v);return sorted(set(v))
out=[]
for l in lines[1:]:
 a=l.split('|');assert len(a)==6;t=int(a[0]);out.append(dict(tic=t,resolved=aliases(a[1]),dr2=aliases(a[2]),dr3=aliases(a[3]),kic=aliases(a[4]),epic=aliases(a[5]),paper_dr3=truth[t]))
assert [r['tic']for r in out]==ids
def summary(rs):
 c=collections.Counter()
 for r in rs:
  c['rows']+=1;c['exact_TIC']+=r['resolved']==[r['tic']];c['paper_exact_DR3']+=r['dr3']==[r['paper_dr3']];c['paper_DR3_missing']+=not r['dr3'];c['paper_DR3_conflict_or_multiple']+=bool(r['dr3'])and r['dr3']!=[r['paper_dr3']]
  for k in ('dr2','dr3','kic','epic'):c[k+'_present']+=bool(r[k]);c[k+'_multiple']+=len(r[k])>1
  c['exact_single_both_Gaia']+=len(r['dr2'])==len(r['dr3'])==1;c['same_numeric_value_across_releases']+=len(r['dr2'])==len(r['dr3'])==1 and r['dr2']==r['dr3'];c['different_numeric_value_across_releases']+=len(r['dr2'])==len(r['dr3'])==1 and r['dr2']!=r['dr3']
 for k in ('dr2','dr3'):
  rev=collections.Counter(v for r in rs for v in r[k]);c[k+'_shared_groups']=sum(n>1 for n in rev.values())
 return dict(c)
rs=[r for r in out if r['tic']in frozen];allstats=summary(out);substats=summary(rs)
db=sqlite3.connect(':memory:');db.executescript('create table observed(t integer primary key,paper integer,ex integer,subset integer);create table a(t integer,r text,g integer,primary key(t,r,g));')
db.executemany('insert into observed values (?,?,?,?)',[(r['tic'],r['paper_dr3'],int(r['resolved']==[r['tic']]),int(r['tic']in frozen))for r in out]);db.executemany('insert into a values (?,?,?)',[(r['tic'],k,g)for r in out for k in ('dr2','dr3','kic','epic')for g in r[k]])
for cond,st in [('1',allstats),('subset=1',substats)]:
 assert db.execute('select count(*),sum(ex) from observed where '+cond).fetchone()==(st['rows'],st['exact_TIC'])
 assert db.execute("select count(*) from observed o where "+cond+" and (select count(*) from a where t=o.t and r='dr3')=1 and exists(select 1 from a where t=o.t and r='dr3' and g=o.paper)").fetchone()[0]==st['paper_exact_DR3']
 for k in ('dr2','dr3','kic','epic'):
  assert db.execute("select count(distinct o.t) from observed o join a on a.t=o.t where "+cond+" and a.r=?",(k,)).fetchone()[0]==st[k+'_present']
m=(json.dumps(out,sort_keys=True,separators=(',',':'))+'\n').encode();(P/'PUBLIC_ALL_221_ALIAS_MAP.json').write_bytes(m)
print(json.dumps(dict(scope='PUBLIC_ENTIRE_SB2_CATALOG_RESOLVER_AND_LOCAL_PUBLIC_FRAME_ONLY',public_roster_sha256=H(raw),source_sha256=H(source),local_frozen_frame_sha256=H(fr),canonical_map_sha256=H(m),whole_catalog=allstats,frozen_frame=substats,independent_sqlite_parity=True,protected_roster_access=False,protected_overlap_checked=False,photometry_access=False,physical_independence_certified=False,certified_independent_nulls=0,FAP=None,FPP=None,NFPP=None),sort_keys=True,indent=2))
