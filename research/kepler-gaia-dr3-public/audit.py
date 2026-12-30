import pathlib,hashlib,json,re,collections,sqlite3,ctypes as C,ctypes.util
import numpy as np
here=pathlib.Path(__file__).parent;p=json.loads((here/'PLAN.json').read_bytes())
def load(f,sha):
 b=f.read_bytes();assert hashlib.sha256(b).hexdigest()==sha;return b
raw=load(here/'DR3.tsv',p['raw_sha256']);assert len(raw)==p['raw_bytes'];lines=raw.decode().splitlines();assert any(x=='#Name: J/A+A/696/A243/tablea1' for x in lines);assert not any('OVERFLOW' in x.upper() or x.startswith('#ERROR') for x in lines)
idx=lines.index('KIC\tGaiaDR3\tTIC\tFlNSS');assert lines[idx+2]=='--------\t-------------------\t---------\t-'
def integer(v):
 assert re.fullmatch(r'\d+',v);x=int(v);assert 0<x<2**63;return x
rows=[]
for line in lines[idx+3:]:
 if not line.strip():continue
 k,g,t,n=[x.strip() for x in line.split('\t')];assert n in ('0','1');rows.append((integer(k),integer(g),integer(t) if t else None,int(n)))
assert len(rows)==p['expected_rows'];byk=collections.defaultdict(list);bygaia=collections.defaultdict(set);byt=collections.defaultdict(set)
for r in rows:
 k,g,t,n=r;byk[k].append(r);bygaia[g].add(k)
 if t is not None:byt[t].add(k)
frame=json.loads(load(here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',p['frame_sha256']));wanted={r['kic']:r['tic'] for r in frame};assert len(wanted)==len(frame)==1189
joined=[r for r in rows if r[0] in wanted]
with sqlite3.connect(':memory:') as db:
 db.execute('create table f(k integer primary key,t integer)');db.execute('create table d(k integer,g integer,t integer,n integer)');db.executemany('insert into f values (?,?)',wanted.items());db.executemany('insert into d values (?,?,?,?)',rows);r=list(db.execute('select d.k,d.g,d.t,d.n from d inner join f on f.k=d.k'))
 # Compare multiplicity, not sort with None values.
 assert collections.Counter(r)==collections.Counter(joined)
# Read the exact same public DR4 crossmatch that was independently verified in prior lot.
f=here.parent/'kepler-gaia-public/kepler_dr4_1to1.fits';load(f,p['dr4_sha256']);lib=C.CDLL(C.util.find_library('cfitsio'));fp=C.c_void_p();st=C.c_int();typ=C.c_int();assert lib.ffopen(C.byref(fp),str(f).encode(),0,C.byref(st))==0
assert lib.ffmahd(fp,2,C.byref(typ),C.byref(st))==0 and typ.value==2
N=197877
def array(name):
 c=C.c_int();assert lib.ffgcno(fp,0,name.encode(),C.byref(c),C.byref(st))==0;x=np.empty(N,np.int64);nn=C.c_int();null=C.c_longlong(-1);assert lib.ffgcv(fp,81,c.value,C.c_longlong(1),C.c_longlong(1),C.c_longlong(N),C.byref(null),C.c_void_p(x.ctypes.data),C.byref(nn),C.byref(st))==0 and nn.value==0;return x
try:
 k4=array('kepid');g4=array('source_id');m4={int(k):int(g) for k,g in zip(k4,g4) if int(k) in wanted};assert len(m4)==1186
finally:assert lib.ffclos(fp,C.byref(st))==0
hosts=collections.Counter();same=collections.Counter();flag=collections.Counter()
for k,t in wanted.items():
 rr=byk.get(k,[])
 if not rr:hosts['no_DR3_KIC_match']+=1;continue
 gs={g for _,g,_,_ in rr};ts={v for _,_,v,_ in rr if v is not None};hosts['matched_DR3_KIC']+=1;hosts['multi_DR3_ID']+=len(gs)>1
 hosts['DR3_source_shared_with_other_KIC_in_public_table']+=any(len(bygaia[g])>1 for g in gs)
 hosts['missing_TIC_in_DR3_table']+=not ts
 hosts['exact_TIC_agreement']+=ts=={t}
 hosts['TIC_conflict']+=bool(ts and ts!={t})
 hosts['DR3_NSS_flag_any']+=any(n for _,_,_,n in rr)
 if k in m4:
  same['both_public_releases']+=1;same['numeric_DR3_DR4_equal_unique']+=gs=={m4[k]};same['numeric_DR3_DR4_different_or_ambiguous']+=gs!={m4[k]}
  if gs=={m4[k]} and ts=={t}:same['numeric_equal_with_exact_TIC_agreement']+=1
out={'scope':p['scope'],'catalog_rows':len(rows),'catalog_unique_KICs':len(byk),'catalog_unique_DR3_ids':len(bygaia),'catalog_unique_nonempty_TICs':len(byt),'catalog_duplicate_KICs':sum(len(v)>1 for v in byk.values()),'catalog_DR3_shared_across_KICs':sum(len(v)>1 for v in bygaia.values()),'catalog_missing_TIC_rows':sum(t is None for _,_,t,_ in rows),'catalog_NSS_flagged_rows':sum(n for *_,n in rows),'frame_size':len(wanted),'joined_rows':len(joined),'host_status':dict(hosts),'DR3_DR4_numeric_comparison':dict(same),'independent_SQLite_join_parity':True,'astrometric_covariance_verified':0,'official_DR3_DR4_neighbourhood_verified':0,'protected_alias_comparison_repeated':False,'protected_data_accessed':False,'targeted_outbound_requests':0,'photometry_downloads':0,'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
