import csv, collections, pathlib, hashlib, json, sqlite3, math, re
here=pathlib.Path(__file__).parent
p=json.loads((here/'PLAN.json').read_bytes())
def checked(f,h):
 b=f.read_bytes();assert hashlib.sha256(b).hexdigest()==h;return b
raw=checked(here/'TESS_EB.csv',p['raw_sha256']);assert len(raw)==p['raw_bytes']
frame=json.loads(checked(here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',p['frozen_frame_sha256']))
wanted={r['tic']:r for r in frame};assert len(wanted)==len(frame)==1189 and all(isinstance(t,int) and t>0 for t in wanted)
rows=list(csv.DictReader(raw.decode('utf-8-sig').splitlines()));assert len(rows)==4584 and all(None not in r and all(v is not None for v in r.values()) for r in rows)
def integer(x):assert re.fullmatch(r'\d+',x);return int(x)
def sector_list(s):
 if not s.strip():return set()
 assert re.fullmatch(r'\d+(?:\s*,\s*\d+)*',s.strip());v=[int(x) for x in s.strip().split(',')];assert all(x>0 for x in v) and len(v)==len(set(v));return set(v)
a=[(integer(r['tess_id']),integer(r['signal_id']),r,sector_list(r['sectors'])) for r in rows]
assert len({(t,s) for t,s,_,_ in a})==len(rows)
joined=[x for x in a if x[0] in wanted]
with sqlite3.connect(':memory:') as db:
 db.execute('create table input(t integer primary key)');db.execute('create table eb(t integer,s integer,primary key(t,s))')
 db.executemany('insert into input values (?)',[(t,) for t in wanted]);db.executemany('insert into eb values (?,?)',[(t,s) for t,s,_,_ in a]);ref=list(db.execute('select t,s from eb inner join input using(t) order by t,s'))
 assert ref==sorted((t,s) for t,s,_,_ in joined)
sectors=set().union(*(s for _,_,_,s in a));matches=collections.Counter();host_counts=collections.defaultdict(set)
for t,s,r,ss in joined:
 aa={v[0] for v in wanted[t]['A_options']};bb={v[0] for v in wanted[t]['B_options']};assert all(x<=54 for x in aa) and all(x>=55 for x in bb)
 hits_a=bool(aa&ss);hits_b=bool(bb&ss);k='both' if hits_a and hits_b else 'A_only' if hits_a else 'B_only' if hits_b else 'no_nominal_sector_match'
 matches[k]+=1;host_counts[k].add(t)
 if not ss:matches['missing_sector_list']+=1
 if any(x>26 for x in ss):matches['includes_sector_above_release_title']+=1
out={'scope':p['scope'],'catalog_signal_rows':len(a),'catalog_unique_TICs':len({t for t,_,_,_ in a}),'catalog_unique_signal_pairs':len({(t,s) for t,s,_,_ in a}),'catalog_sources':dict(collections.Counter(r['source'] for r in rows)),'catalog_sector_min':min(sectors),'catalog_sector_max':max(sectors),'catalog_distinct_sectors':len(sectors),'catalog_rows_with_missing_sectors':sum(not ss for _,_,_,ss in a),'catalog_rows_with_any_sector_above_26':sum(any(x>26 for x in ss) for _,_,_,ss in a),'frame_size':len(wanted),'matching_signal_rows':len(joined),'matching_TICs':len({t for t,_,_,_ in joined}),'matching_signal_sector_status':dict(matches),'matching_host_sector_status':{k:len(v) for k,v in sorted(host_counts.items())},'independent_SQLite_join_parity':True,'actual_source_attribution_verified':0,'actual_observational_coverage_verified':0,'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_data_accessed':False,'targeted_outbound_requests':0,'photometry_downloads':0}

# Independent Kepler catalogue: fixed release and exact expected count (not current live catalogue).
kp=json.loads((here/'KEPLER_PLAN.json').read_bytes());kr=checked(here/'KEPLER_CDS.tsv',kp['raw_sha256']);assert len(kr)==kp['raw_bytes']
lines=kr.decode().splitlines();assert any(x=='#Name: J/AJ/151/68/catalog' for x in lines);assert not any('OVERFLOW' in x.upper() or x.startswith('#ERROR') for x in lines)
idx=lines.index('KIC\tPer\tBJD0');assert lines[idx+2]=='--------\t------------\t------------';ka=[]
for line in lines[idx+3:]:
 if not line.strip():continue
 i,per,epoch=[x.strip() for x in line.split('\t')];assert re.fullmatch(r'\d{7,8}',i);k=int(i);period=float(per);assert math.isfinite(period) and period>0
 if epoch:assert math.isfinite(float(epoch))
 ka.append((k,period,epoch))
assert len(ka)==kp['expected_rows'];ks={r['kic']:r['tic'] for r in frame};assert len(ks)==len(frame)
kj=[r for r in ka if r[0] in ks];kt={ks[k] for k,_,_ in kj};tt={t for t,_,_,_ in joined}
with sqlite3.connect(':memory:') as db:
 db.execute('create table input(k integer primary key)');db.execute('create table eb(k integer)');db.executemany('insert into input values (?)',[(k,)for k in ks]);db.executemany('insert into eb values (?)',[(k,)for k,_,_ in ka]);assert list(db.execute('select k from eb inner join input using(k) order by k'))==sorted((k,)for k,_,_ in kj)
kepler={'scope':kp['scope'],'catalog_rows':len(ka),'catalog_unique_KICs':len({k for k,_,_ in ka}),'missing_epoch_rows':sum(not ep for _,_,ep in ka),'frame_hosts':len(ks),'matching_rows':len(kj),'matching_KICs':len(kt),'both_mission_EB_flags':len(kt&tt),'union_EB_flagged_hosts':len(kt|tt),'kepler_only':len(kt-tt),'TESS_only':len(tt-kt),'certified_nulls':0,'actual_source_attribution_verified':0,'FAP':None,'FPP':None,'NFPP':None,'protected_data_accessed':False}
print(json.dumps({'TESS':out,'Kepler':kepler},indent=2,sort_keys=True,allow_nan=False))
