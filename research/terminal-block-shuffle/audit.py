import ast,hashlib,json,math,sys
from pathlib import Path
import numpy as np
here=Path(__file__).parent;p=Path(sys.argv[1]).resolve();H=lambda b:hashlib.sha256(b).hexdigest()
source=p/'instrument-mask-dependence/audit_instrument_conditioning.py';raw=source.read_text();assert H(raw.encode())=='cfe3a7bbc97ca4237ed305d9ff112ff75b80d48963b0bc239bb04b1a16fedaa6'
# The exact existing source prefix reads only four public FITS and bound original event clocks.
exec(compile(raw[:raw.index('def corr(')],str(source),'exec'))
seeds=list(range(2026123000,2026123032));out=[]
def cor(a,b):
 if len(a)<2:return None
 a=np.asarray(a,dtype=float);b=np.asarray(b,dtype=float);a=a-a.mean();b=b-b.mean();den=np.linalg.norm(a)*np.linalg.norm(b)
 if den==0:return None
 n=float(a@b/den);assert math.isclose(n,float(np.corrcoef(a,b)[0,1]),abs_tol=1e-12);return n

def lag(v,idx):
 m=np.diff(idx)==1;return cor(v[:-1][m],v[1:][m])
def summary(xs):
 x=[a for a in xs if a is not None];return {'n':len(x),'mean':float(np.mean(x)) if x else None,'min':min(x) if x else None,'max':max(x) if x else None}
for sec in (97,98):
 a=products[('231717326',sec)];b=products[('259377017',sec)];x=a['data'];y=b['data'];c,i,j=np.intersect1d(x['CADENCENO'],y['CADENCENO'],assume_unique=True,return_indices=True);sel=a['good'][i]&b['good'][j]&a['keep'][i]&b['keep'][j]; C=c[sel]
 for no,(lo,hi) in enumerate(ranges[sec],1):
  for flux in ('SAP_FLUX','PDCSAP_FLUX'):
   xa=x[flux][i][sel];yb=y[flux][j][sel];xa=xa/np.median(xa);yb=yb/np.median(yb);m=(C>=lo)&(C<=hi);cc=C[m];aa=xa[m];bb=yb[m]
   for size in (30,90):
    groups=(cc-lo)//size;idx=[];u=[];v=[]
    for k in np.unique(groups):
     g=groups==k;start=lo+int(k)*size
     if np.array_equal(cc[g],np.arange(start,start+size)):
      idx.append(int(k));u.append(float(aa[g].mean()));v.append(float(bb[g].mean()))
    idx=np.array(idx);u=np.array(u);v=np.array(v);orig=cor(u,v);n=len(idx);assert n>=2
    sh=[];sy=[];lu=[];lv=[]
    for seed in seeds:
     rng=np.random.default_rng(seed);perm=rng.permutation(n);other=rng.permutation(n);sh.append(cor(u[perm],v[other]));sy.append(cor(u[perm],v[perm]));lu.append(lag(u[perm],idx));lv.append(lag(v[perm],idx));assert math.isclose(sy[-1],orig,abs_tol=1e-11)
    out.append({'sector':sec,'orbit':no,'flux':flux,'size_cadences':size,'complete_blocks':n,'adjacent_block_links':int((np.diff(idx)==1).sum()),'original_pair_corr':orig,'independent_shuffle':summary(sh),'synchronized_shuffle':summary(sy),'original_lag_A':lag(u,idx),'original_lag_B':lag(v,idx),'synchronized_lag_A':summary(lu),'synchronized_lag_B':summary(lv)})
assert len(out)==32
print(json.dumps({'scope':'DESCRIPTIVE_BLOCK_SHUFFLE_COUNTEREXAMPLE_NOT_CALIBRATION','groups':out,'tests':len(out)*len(seeds),'same_time_sync_invariance':len(out)*len(seeds),'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
