"""Public December 2026 Tschudi v2.0 audit; never reads SINTESYS protected data."""
import csv, json, hashlib, collections as C, pathlib, sqlite3, decimal
P=pathlib.Path(__file__).parent
def read(n,delimiter=','):
 return list(csv.DictReader((P/n).open(),delimiter=delimiter))
def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
manifest=json.loads((P/'DOWNLOADS.json').read_text())
for m in manifest:
 b=(P/m['name']).read_bytes()
 assert hashlib.sha256(b).hexdigest()==m['sha256']
 assert hashlib.sha1(b'blob '+str(len(b)).encode()+b'\0'+b).hexdigest()==m['git_blob']
a=read('injection_results.csv'); idx=read('injection_index.csv')
ii={r['inj_id']:r for r in idx}; rr={r['inj_id']:r for r in a}
assert len(ii)==len(idx) and len(rr)==len(a) and rr.keys()<=ii.keys()
assert all(r['finished']=='True' and r['null']=='False' for r in a)
mismatches=C.Counter(k for r in a for k,v in ii[r['inj_id']].items() if r[k]!=v)
def keep(r): return r['status_03f']=='ok' and r['fa_any_03f']=='False'
def measures(rows):
 return dict(injections=len(rows),hosts=len(set(r['tic'] for r in rows)),
  recovered=sum(r['recovered']=='True' for r in rows),direct=sum(r['match']=='direct' for r in rows),
  kept=sum(keep(r) for r in rows),direct_kept=sum(keep(r) and r['match']=='direct' for r in rows))
bins=[(0,50),(50,80),(80,120),(120,300),(300,800),(800,float('inf'))]
depth={f'{lo}-{hi}':measures([r for r in a if lo<=float(r['depth_mean_ppm'])<hi]) for lo,hi in bins}
period={f'{lo}-{hi}':measures([r for r in a if lo<=float(r['period'])<hi]) for lo,hi in [(0,1),(1,10),(10,30),(30,101)]}
catalog=read('exofop_toi_snapshot_2026-12-02.csv','|')
key=lambda s: str(decimal.Decimal(s).normalize())
cat={key(r['TOI']):r for r in catalog}; assert len(cat)==len(catalog)
ct=read('controls_readout_toi_2026-11.csv')
assert all(int(cat[key(r['toi'])]['TIC ID'])==int(r['tic']) for r in ct)
assert all(cat[key(r['toi'])]['TFOPWG Disposition']==r['cls'] for r in ct)
inverted=read('inversion_readout_inverted_signals_2026-11.csv')
assert len(set((r['tic_id'],r['planet_num']) for r in inverted))==len(inverted)
# Independent SQLite re-aggregation on exactly the same raw public rows.
db=sqlite3.connect(':memory:')
db.execute('create table a(tic text,depth real,period real,recovered integer,direct integer,kept integer)')
db.executemany('insert into a values(?,?,?,?,?,?)',[(r['tic'],float(r['depth_mean_ppm']),float(r['period']),int(r['recovered']=='True'),int(r['match']=='direct'),int(keep(r))) for r in a])
for ranges,col,groups in [(bins,'depth',depth),([(0,1),(1,10),(10,30),(30,101)],'period',period)]:
 for lo,hi in ranges:
  result=db.execute(f'select count(*),count(distinct tic),coalesce(sum(recovered),0),coalesce(sum(direct),0),coalesce(sum(kept),0),coalesce(sum(direct*kept),0) from a where {col}>=? and {col}<?',(lo,hi)).fetchone()
  assert tuple(groups[f'{lo}-{hi}'].values())==result
db.execute('create table catalog(toi text primary key,tic text,cls text)')
db.executemany('insert into catalog values(?,?,?)',[(key(r['TOI']),r['TIC ID'],r['TFOPWG Disposition']) for r in catalog])
db.execute('create table controls(toi text,tic text,cls text)')
db.executemany('insert into controls values(?,?,?)',[(key(r['toi']),r['tic'],r['cls']) for r in ct])
assert db.execute('select count(*) from controls join catalog using(toi,tic,cls)').fetchone()[0]==len(ct)
out=dict(source='https://arxiv.org/abs/2607.23781v4',version='v2.0, paper revision 2026-12-11',
 snapshot=dict(rows=len(catalog),unique_tic=len(set(r['TIC ID'] for r in catalog)),types=dict(C.Counter(r['TFOPWG Disposition'] for r in catalog)),control_rows_exact=len(ct)),
 injection_index=len(idx),results=measures(a),missing_index_rows=len(ii.keys()-rr.keys()),index_field_mismatches=dict(mismatches),
 host_multiplicity=dict(C.Counter(C.Counter(r['tic'] for r in a).values())),depth_ppm=depth,period_days=period,
 found_by=dict(C.Counter(r['found_by'] for r in a)),stage=dict(C.Counter(r['status_03f'] for r in a)),
 recovered_pre_event_time_screen=sum(r['recovered']=='True' for r in a),after_event_time_screen=sum(r['status_03f']=='ok' for r in a),
 inverted_stage_03c=dict(signals=len(inverted),hosts=len(set(r['tic_id'] for r in inverted)),after_fa=sum(not r['fa_cut'] for r in inverted),after_fa_and_clean=sum(not r['fa_cut'] and r['status_05']=='PLANET_CANDIDATE' for r in inverted)),
 note='External benchmark, injections clustered by host; not independent Hunter controls; no Hunter run or calibrated FAP/FPP/NFPP; no protected access.',fap=None,fpp=None,nfpp=None)
(P/'RESULT.json').write_text(json.dumps(out,indent=2,sort_keys=True)+'\n')
print(json.dumps(out,indent=2,sort_keys=True))
