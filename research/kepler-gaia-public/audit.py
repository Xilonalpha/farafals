"""Public FITS catalogue only, exact signed IDs plus independent CFITSIO reads.
No protected data, no target IDs in output, no photometry."""
import ctypes as C, ctypes.util, hashlib,json,math,pathlib,re,collections
import numpy as np
P=pathlib.Path;here=P(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest();raw=(here/'PLAN.json').read_bytes();plan=json.loads(raw)
fn=here/'kepler_dr4_1to1.fits';b=fn.read_bytes();assert H(b)==plan['raw_sha256'] and len(b)==plan['raw_bytes']
def header(at):
 d={}
 while True:
  block=b[at:at+2880];assert len(block)==2880;at+=2880
  for i in range(0,2880,80):
   s=block[i:i+80].decode('ascii');k=s[:8].strip()
   if k=='END':return d,at
   if s[8:10]!='= ':continue
   v=s[10:].strip()
   if v.startswith("'"):
    assert "'" in v[1:];v=v[1:v.index("'",1)].strip()
   else:v=v.split('/',1)[0].strip()
   assert k not in d;d[k]=v
h0,off=header(0);assert h0['SIMPLE']=='T' and h0['NAXIS']=='0'
h,off=header(off);assert h['XTENSION']=='BINTABLE' and h['CATALOG']=='kepler' and h['GAIA_DR']=='DR4'
assert float(h['CAT_EPOC'])==2000 and float(h['GAIA_EPO'])==2017.5
n=int(h['NAXIS2']);row=int(h['NAXIS1']);assert n==197877 and row==495 and int(h['TFIELDS'])==44 and int(h['PCOUNT'])==0 and int(h['GCOUNT'])==1
assert off+((n*row+2879)//2880)*2880==len(b)
cols={};pos=0
for i in range(1,45):
 name=h[f'TTYPE{i}'];form=h[f'TFORM{i}'];m=re.fullmatch(r'(\d*)([AKDEILB])',form);assert m
 count=int(m.group(1) or 1);code=m.group(2)
 assert f'TSCAL{i}' not in h and f'TZERO{i}' not in h and f'TNULL{i}' not in h
 if code=='A':dt=f'S{count}'
 else:
  assert count==1
  dt={'K':'>i8','D':'>f8','E':'>f4','I':'>i2','L':'S1','B':'u1'}[code]
 cols[name]=(i,pos,np.dtype(dt));pos+=np.dtype(dt).itemsize
assert pos==row
def array(k):
 i,p,dt=cols[k];return np.ndarray((n,),dtype=dt,buffer=b,offset=off+p,strides=(row,))
kid=array('kepid');sid=array('source_id')
assert kid.dtype==sid.dtype==np.dtype('>i8') and (kid>0).all() and (sid>0).all()
assert len(np.unique(kid))==len(np.unique(sid))==n
# Independent official FITS I/O CFITSIO: exact all-source ID and key raw numeric
# columns against lexical binary record parser, with explicit NaN parity.
lib=C.CDLL(C.util.find_library('cfitsio'))
fp=C.c_void_p();status=C.c_int();typ=C.c_int()
assert lib.ffopen(C.byref(fp),str(fn).encode(),0,C.byref(status))==0 and status.value==0
assert lib.ffmahd(fp,2,C.byref(typ),C.byref(status))==0 and typ.value==2
independent={}
try:
 for key,code,dt in [('kepid',81,np.int64),('source_id',81,np.int64),('ra',82,np.float64),('dec',82,np.float64),('pmra',82,np.float64),('pmdec',82,np.float64),('parallax',82,np.float64),('ang_dist',82,np.float64),('contamination_20arcsec',82,np.float64),('ruwe',82,np.float64)]:
  a=np.empty(n,dtype=dt);anynull=C.c_int();null=C.c_double(float('nan')) if code==82 else C.c_longlong(-1)
  rc=lib.ffgcv(fp,code,cols[key][0],C.c_longlong(1),C.c_longlong(1),C.c_longlong(n),C.byref(null),C.c_void_p(a.ctypes.data),C.byref(anynull),C.byref(status))
  assert rc==status.value==0
  ref=array(key).astype(dt);assert np.array_equal(a,ref,equal_nan=True)
  independent[key]=n
finally:assert lib.ffclos(fp,C.byref(status))==0
# Only blind-surviving frame accessed, never protected identity files.
rfile=here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json'
r=rfile.read_bytes();assert H(r)==plan['frozen_blind_survivor_sha256'];roster=json.loads(r)
wanted={int(v['kic']) for v in roster};assert len(roster)==len(wanted)==1189
indices=np.flatnonzero(np.isin(kid,np.array(sorted(wanted),dtype=np.int64)));assert len(indices)==len(set(int(kid[i]) for i in indices))
def txt(k,i):return bytes(array(k)[i]).decode('ascii').strip()
def val(k,i):return float(array(k)[i])
def summary(v):
 v=[x for x in v if math.isfinite(x)];return dict(count=len(v),minimum=min(v) if v else None,median=float(np.median(v)) if v else None,maximum=max(v) if v else None,positive=sum(x>0 for x in v),zero=sum(x==0 for x in v))
st=collections.Counter();match=collections.Counter();nasa=collections.Counter();gaia=collections.Counter();nssbits=collections.Counter();vari=collections.Counter()
for i in indices:
 match[txt('match_type',i)]+=1;nasa[txt('nasa_planet_status',i)]+=1;gaia[txt('gaia_planet_status',i)]+=1
 p=txt('pm_corrected',i);assert p in ('T','F')
 st['proper_motion_corrected']+=p=='T'
 st['finite_position']+=math.isfinite(val('ra',i)) and 0<=val('ra',i)<360 and math.isfinite(val('dec',i)) and -90<=val('dec',i)<=90
 st['both_finite_proper_motion']+=all(math.isfinite(val(k,i)) for k in ('pmra','pmdec'))
 st['finite_parallax']+=math.isfinite(val('parallax',i))
 st['finite_positive_G']+=math.isfinite(val('phot_g_mean_mag',i)) # valid G need not be positive; report finite below
 b0=int(array('non_single_star')[i]);assert b0>=0
 nssbits['nonzero_any']+=bool(b0)
 for bit,l in [(1,'astrometric'),(2,'spectroscopic'),(4,'eclipsing'),(8,'resolved')]:nssbits[l]+=bool(b0&bit)
 vf=txt('has_vari',i);assert vf in ('T','F');st['vari_summary_available']+=vf=='T'
 for t in txt('vari_tables',i).split(','):
  if t.strip():vari[t.strip()]+=1
st['finite_G']=st.pop('finite_positive_G')
out=dict(scope=plan['scope'],plan_sha256=H(raw),catalog_bytes=len(b),catalog_rows=n,unique_KIC_count=len(np.unique(kid)),unique_Gaia_DR4_count=len(np.unique(sid)),independent_CFITSIO_matches=independent,FITS_checksum_present='CHECKSUM' in h,hosts=1189,DR4_KIC_matches=len(indices),DR4_KIC_unmatched=1189-len(indices),status=dict(st),match_methods=dict(match),nasa_planet_status=dict(nasa),gaia_planet_status=dict(gaia),non_single_star_flags=dict(nssbits),variability_table_flags=dict(vari),angular_distance_arcsec=summary([val('ang_dist',i) for i in indices]),proxy_contamination_G_flux={str(a):summary([val(f'contamination_{a}arcsec',i) for i in indices]) for a in (1,4,20)},source_covariance_available=False,DR3_same_source_bridge_verified_count=0,actual_TESS_aperture_PRF_verified_count=0,protected_data_accessed=False,targeted_outbound_requests=0,photometry_downloads=0,cohort_released_for_FITS=False,certified_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
