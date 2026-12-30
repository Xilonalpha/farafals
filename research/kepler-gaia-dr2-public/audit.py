import pathlib,hashlib,json,re,collections,sqlite3,ctypes as C,ctypes.util,math
import numpy as np
here=pathlib.Path(__file__).resolve().parent;p=json.loads((here/'PLAN.json').read_bytes())
def load(f,sha):
 b=f.read_bytes();assert hashlib.sha256(b).hexdigest()==sha;return b
def integer(s):
 assert re.fullmatch(r'\d+',s);x=int(s);assert 0<x<2**63;return x
raw=load(here/'BERGER_DR2.tsv',p['berger_sha256']);assert len(raw)==p['berger_bytes'];lines=raw.decode().splitlines();assert '#Name: J/ApJ/866/99/table1' in lines and not any('OVERFLOW' in x.upper() or x.startswith('#ERROR') for x in lines)
i=lines.index('KIC\tGaia\tBin');assert lines[i+2]=='--------\t-------------------\t-';rows=[]
for line in lines[i+3:]:
 if not line.strip():continue
 k,g,f=(x.strip() for x in line.split('\t'));assert f in ('','0','1','2','3');rows.append((integer(k),integer(g),int(f) if f else None))
assert len(rows)==p['berger_rows'];byk=collections.defaultdict(list);rev=collections.defaultdict(set)
for k,g,f in rows:byk[k].append((g,f));rev[g].add(k)
frame=json.loads(load(here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',p['frame_sha256']));w={x['kic']:x['tic'] for x in frame};assert len(w)==1189
f3=json.loads(load(here.parent/'kepler-gaia-dr3-public/PRIVATE_DR3_IDENTITY_FRAME.json',p['dr3_frame_sha256']));dr3={x['kic']:x for x in f3};assert len(dr3)==1162
join=[r for r in rows if r[0] in w]
with sqlite3.connect(':memory:') as db:
 db.execute('create table f(k integer primary key)');db.execute('create table d(k integer,g integer,b integer)');db.executemany('insert into f values (?)',[(k,)for k in w]);db.executemany('insert into d values (?,?,?)',rows);assert collections.Counter(db.execute('select d.* from d inner join f on f.k=d.k'))==collections.Counter(join)
# Exact independent public DR3 map from the previously audited CDS projection.
godoy=load(here.parent/'kepler-gaia-dr3-public/DR3.tsv',p['godoy_dr3_sha256']).decode().splitlines();i=godoy.index('KIC\tGaiaDR3\tTIC\tFlNSS');full3={}
for line in godoy[i+3:]:
 if not line.strip():continue
 k,g,_,_=line.split('\t');k=integer(k.strip());assert k not in full3;full3[k]=integer(g.strip())
assert len(full3)==196762
f=here/'kepler_dr3_good.fits';raw3=load(f,p['bedell_sha256']);assert len(raw3)==p['bedell_bytes']
# Full FITS extent, independent direct parser for the exact ID lanes.
def hdr(at):
 d={}
 while 1:
  block=raw3[at:at+2880];assert len(block)==2880;at+=2880
  for j in range(0,2880,80):
   s=block[j:j+80].decode('ascii');key=s[:8].strip()
   if key=='END':return d,at
   if s[8:10]!='= ':continue
   v=s[10:].strip();d[key]=v[1:v.index("'",1)].strip() if v.startswith("'") else v.split('/',1)[0].strip()
h0,pos=hdr(0);h,pos=hdr(pos);assert h0['SIMPLE']=='T' and h0['NAXIS']=='0' and h['XTENSION']=='BINTABLE'
N=int(h['NAXIS2']);width=int(h['NAXIS1']);assert N==p['bedell_rows'] and int(h['PCOUNT'])==0 and pos+((N*width+2879)//2880)*2880==len(raw3)
col={};offset=0
for j in range(1,int(h['TFIELDS'])+1):
 name=h[f'TTYPE{j}'];m=re.fullmatch(r'(\d*)([AKDEILB])',h[f'TFORM{j}']);assert m;count=int(m.group(1) or 1);code=m.group(2);dt=np.dtype(f'S{count}' if code=='A' else {'K':'>i8','D':'>f8','E':'>f4','I':'>i2','L':'S1','B':'u1'}[code]);assert code=='A' or count==1;col[name]=(j,offset,dt);offset+=dt.itemsize
assert offset==width
# Independent CFITSIO full raw ID parity with explicit null check.
lib=C.CDLL(C.util.find_library('cfitsio'));fp=C.c_void_p();st=C.c_int();typ=C.c_int();assert lib.ffopen(C.byref(fp),str(f).encode(),0,C.byref(st))==0
assert lib.ffmahd(fp,2,C.byref(typ),C.byref(st))==0 and typ.value==2
def act(name,typ,dt):
 j,off,xdt=col[name];a=np.empty(N,dt);nn=C.c_int();null=C.c_longlong(-1) if typ==81 else C.c_double(float('nan'))
 assert lib.ffgcv(fp,typ,j,C.c_longlong(1),C.c_longlong(1),C.c_longlong(N),C.byref(null),C.c_void_p(a.ctypes.data),C.byref(nn),C.byref(st))==0
 ref=np.ndarray((N,),dtype=xdt,buffer=raw3,offset=pos+off,strides=(width,)).astype(dt)
 if typ==81:assert nn.value==0 and np.array_equal(a,ref)
 else:assert np.array_equal(a,ref,equal_nan=True)
 return a
try:
 k3=act('kepid',81,np.int64);g3=act('source_id',81,np.int64)
 nums={n:act(n,82,np.float64) for n in ('ra','dec','pmra','pmdec','pmra_error','pmdec_error','parallax','parallax_error','ruwe','angdist','kepler_gaia_ang_dist')}
finally:assert lib.ffclos(fp,C.byref(st))==0
assert len(set(k3))==N and all(k>0 for k in k3) and all(g>0 for g in g3)
fit3={int(k):int(g) for k,g in zip(k3,g3)};joint=set(fit3)&set(full3);same=sum(fit3[k]==full3[k] for k in joint)
meta=collections.Counter();ix=[i for i,k in enumerate(k3) if int(k) in w]
for i in ix:
 k=int(k3[i]);meta['finite_position']+=math.isfinite(nums['ra'][i]) and 0<=nums['ra'][i]<360 and math.isfinite(nums['dec'][i]) and -90<=nums['dec'][i]<=90
 meta['finite_PM_and_positive_PM_errors']+=all(math.isfinite(nums[v][i]) for v in ['pmra','pmdec','pmra_error','pmdec_error']) and all(nums[v][i]>0 for v in ['pmra_error','pmdec_error'])
 meta['finite_parallax_positive_error']+=math.isfinite(nums['parallax'][i]) and math.isfinite(nums['parallax_error'][i]) and nums['parallax_error'][i]>0
 meta['finite_RUWE']+=math.isfinite(nums['ruwe'][i]);meta['same_DR3_as_CDS']+=full3.get(k)==fit3[k]
stat=collections.Counter();tri=collections.Counter();frozen=[]
for k,t in sorted(w.items()):
 rr=byk.get(k,[])
 if not rr:stat['DR2_KIC_absent']+=1;continue
 gs={g for g,_ in rr};stat['DR2_KIC_present']+=1;stat['multiple_DR2_associations']+=len(gs)>1;stat['shared_DR2_across_public_KICs']+=any(len(rev[g])>1 for g in gs)
 stat['binary_flag_nonzero']+=any(b is not None and b>0 for _,b in rr);stat['binary_flag_missing_all']+=all(b is None for _,b in rr)
 if k in dr3:
  a=dr3[k];tri['DR2_DR3_nominal_both']+=1;tri['DR2_DR3_numeric_equal']+=gs=={a['dr3']};tri['DR2_DR3_numeric_different_or_ambiguous']+=gs!={a['dr3']};tri['all_three_numeric_equal']+=gs=={a['dr3']} and a['dr3']==a['dr4_nominal']
 if len(gs)==1 and len(rr)==1 and all(len(rev[g])==1 for g in gs):frozen.append({'kic':k,'tic':t,'dr2':next(iter(gs))})
assert len({r['kic'] for r in frozen})==len({r['dr2'] for r in frozen})==len(frozen)
# Output only commitments/counts; private file is created by a separate local invocation, never public artifacts.
fb=(json.dumps(frozen,sort_keys=True,separators=(',',':'))+'\n').encode()
out={'scope':p['scope'],'Berger_rows':len(rows),'Berger_unique_KIC':len(byk),'Berger_unique_DR2':len(rev),'Berger_DR2_shared_across_KICs':sum(len(v)>1 for v in rev.values()),'Bedell_DR3_rows':N,'Bedell_DR3_unique_KIC':len(fit3),'Bedell_DR3_CDS_common_KIC':len(joint),'Bedell_DR3_CDS_exact_id_agreement':same,'Bedell_DR3_CDS_disagreement':len(joint)-same,'independently_parsed_FITS_column_values':N*(2+len(nums)),'DR3_source_covariance_present':False,'DR3_RA_DEC_error_columns_present':all(x in col for x in ['ra_error','dec_error']),'cohort_size':len(w),'DR3_metadata_matched':len(ix),'DR3_metadata_status':{k:int(v) for k,v in meta.items()},'DR2_status':dict(stat),'DR2_DR3_DR4_numeric_diagnostic':dict(tri),'private_nominal_DR2_frame_count':len(frozen),'private_nominal_DR2_frame_sha256':hashlib.sha256(fb).hexdigest(),'private_nominal_DR2_frame_bytes':len(fb),'certified_nulls':0,'protected_data_accessed':False,'targeted_outbound_requests':0,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
