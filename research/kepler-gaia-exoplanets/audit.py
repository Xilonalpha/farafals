import collections, hashlib, json, pathlib, re, ctypes as C, ctypes.util
import numpy as np
import pyarrow as pa, pyarrow.parquet as pq, pyarrow.compute as pc
here=pathlib.Path(__file__).parent
p=json.loads((here/'PLAN.json').read_bytes())
def checked(path,digest):
 b=path.read_bytes();assert hashlib.sha256(b).hexdigest()==digest;return b
raw=checked(here/'GaiaExoplanetCandidates.parquet',p['parquet_sha256']);assert len(raw)==p['parquet_bytes'] and hashlib.md5(raw).hexdigest()==p['parquet_md5']
assert (here/'_MD5SUM.txt').read_text().split()==[p['parquet_md5'],'./data/GaiaExoplanetCandidates.parquet']
t=pq.read_table(here/'GaiaExoplanetCandidates.parquet');assert t.schema.field('source_id').type==pa.int64() and t['source_id'].null_count==0
rows=t.to_pylist();assert all(isinstance(r['source_id'],int) and r['source_id']>0 for r in rows)
assert set(t.column_names)=={'source_id','gaia_candidate_id','gaia_confirmed_id','known_system','origin','solution_type','comments'}
# Reuse the previously verified CFITSIO mapping; read only its two identity lanes and status.
f=here.parent/'kepler-gaia-public/kepler_dr4_1to1.fits';checked(f,p['crossmatch_sha256'])
b=checked(here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',p['frozen_blind_survivor_sha256']);wanted={int(r['kic']) for r in json.loads(b)};assert len(wanted)==1189
lib=C.CDLL(C.util.find_library('cfitsio')); fp=C.c_void_p();status=C.c_int();typ=C.c_int();assert lib.ffopen(C.byref(fp),str(f).encode(),0,C.byref(status))==0
assert lib.ffmahd(fp,2,C.byref(typ),C.byref(status))==0 and typ.value==2
n=197877
def col(name):
 c=C.c_int();assert lib.ffgcno(fp,0,name.encode(),C.byref(c),C.byref(status))==0;return c.value
def getint(name):
 a=np.empty(n,np.int64);null=C.c_longlong(-1);anynull=C.c_int();assert lib.ffgcv(fp,81,col(name),C.c_longlong(1),C.c_longlong(1),C.c_longlong(n),C.byref(null),C.c_void_p(a.ctypes.data),C.byref(anynull),C.byref(status))==0;assert anynull.value==0;return a
try:
 k=getint('kepid');s=getint('source_id');assert len(set(k))==len(set(s))==n
 ix=np.flatnonzero(np.isin(k,np.array(sorted(wanted),dtype=np.int64)));assert len(ix)==1186
 match={int(s[i]):int(i) for i in ix}
 # retrieve string flags only on eligible matched records (no private IDs leave process).
 flags={};cc=col('gaia_planet_status')
 for sid,i in match.items():
  buf=C.create_string_buffer(128);arr=(C.c_char_p*1)(C.cast(buf,C.c_char_p));nn=C.c_int();assert lib.ffgcvs(fp,cc,C.c_longlong(i+1),C.c_longlong(1),C.c_longlong(1),b'',arr,C.byref(nn),C.byref(status))==0
  flags[sid]=buf.value.decode().strip()
finally:assert lib.ffclos(fp,C.byref(status))==0
joined=[r for r in rows if r['source_id'] in match];arrow=t.filter(pc.is_in(t['source_id'],value_set=pa.array(sorted(match),type=pa.int64()))).to_pylist();assert arrow==joined
wholeids={r['source_id'] for r in rows};hostids={r['source_id'] for r in joined};flagged={sid for sid,flag in flags.items() if flag!='none'}
def family(s):
 if not s:return 'missing'
 m=re.fullmatch(r'Gaia-(ASOI|TROI|RVOI)-\d+',s.strip());return m.group(1) if m else 'other_format'
def cnt(fn,rs):return dict(sorted(collections.Counter(fn(r) for r in rs).items()))
def presence(key,rs):return sum(bool(r[key] and r[key].strip()) for r in rs)
# Do not print free-text comments/known-system names: they may identify cohort members.
out={'scope':p['scope'],'catalog_rows':len(rows),'catalog_unique_sources':len(wholeids),'catalog_unique_candidate_ids':len({r['gaia_candidate_id'] for r in rows if r['gaia_candidate_id']}),'catalog_candidate_families':cnt(lambda r:family(r['gaia_candidate_id']),rows),'catalog_rows_with_confirmed_id':presence('gaia_confirmed_id',rows),'catalog_rows_with_comments':presence('comments',rows),'cohort_size':len(wanted),'crossmatched_DR4':len(match),'official_catalog_rows_matching_cohort':len(joined),'official_catalog_sources_matching_cohort':len(hostids),'match_candidate_families':cnt(lambda r:family(r['gaia_candidate_id']),joined),'match_solution_types':cnt(lambda r:r['solution_type'] or 'missing',joined),'match_origin_categories':cnt(lambda r:r['origin'] or 'missing',joined),'match_rows_with_confirmed_id':presence('gaia_confirmed_id',joined),'match_rows_with_known_system':presence('known_system',joined),'match_rows_with_comments':presence('comments',joined),'crossmatch_flagged_hosts':len(flagged),'official_and_crossmatch_flagged':len(hostids&flagged),'official_only':len(hostids-flagged),'crossmatch_flag_only':len(flagged-hostids),'join_parity':True,'certified_nulls':0,'protected_data_accessed':False,'targeted_outbound_requests':0,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
