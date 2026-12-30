"""One-sided public precision context for the new sector, no candidate selection."""
import contextlib,io,json,hashlib,gzip,re,collections,sqlite3
from pathlib import Path
from decimal import Decimal as D
P=Path(__file__).parent;R=P.parent/'public-precision-frame';H=lambda b:hashlib.sha256(b).hexdigest()
with contextlib.redirect_stdout(io.StringIO()):import audit as a
rec=json.loads((R/'NATIVE_FRAME_ACQUISITION.json').read_text());assert rec['requested']==rec['verified']==100
seen=set();early_ids=set();candidate=a.base;pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
for q in rec['all_receipts']:
 b=(R/'native-index-raw'/q['name']).read_bytes();assert H(b)==q['sha256'] and len(b)==q['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==q['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups())
  if s<=54 and t in candidate:
   early_ids.add(t);seen.add((s,t))
# Only one-sided nominal physical context. Earlier measurement noise and actual cadence coverage unknown.
controls=early_ids-a.events.keys();depths=(50,80,120,300,800);d='rrmscdpp01p0';out={}
N=14 # pre-existing optimistic 27.4-day hull for 2d periods, not actual observed event count.
for label,ids in [('all_public_exact_joined',candidate),('with_any_early_native_index',early_ids),('with_any_early_native_index_and_no_S109_TCE',controls)]:
 v={t:a.cdpp[t][d]for t in ids if a.cdpp[t][d]is not None};counts={}
 # Integer/rational calculation avoids boundary ambiguity; independent SQLite decimal UDF.
 db=sqlite3.connect(':memory:');db.execute('create table p(t integer primary key,d text)');db.executemany('insert into p values(?,?)',[(t,str(x))for t,x in v.items()])
 db.create_function('ok',2,lambda c,depth:int(D(depth)**2*N>=(D('7.1')*D(c))**2))
 for dep in depths:
  n=sum(D(dep)**2*N>=(D('7.1')*x)**2 for x in v.values());assert db.execute('select count(*) from p where ok(d,?)',(dep,)).fetchone()[0]==n
  counts[str(dep)]=n
 out[label]={'hosts':len(ids),'CDPP_valid':len(v),'optimistic_one_sector_counts_by_depth_ppm':counts}
print(json.dumps({'scope':'S109_ONE_SECTOR_OPTIMISTIC_PRECISION_CONTEXT','prior_native_public_shards_verified':100,'early_TIC_sector_index_links':len(seen),'context_period_days':2,'context_duration_hours':1,'optimistic_max_centers':N,'context_SPOC_SNR':7.1,'actual_early_precision_or_coverage_unknown':True,'historical_noTCE_is_not_null':True,'strata':out,'independent_sqlite_decimal_parity':True,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
