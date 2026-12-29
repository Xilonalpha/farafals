"""Fail-closed metadata-only empirical covariate support screen; no flux search."""
import hashlib,json,math,struct,sys
from pathlib import Path
import numpy as np
from scipy.spatial import ConvexHull,QhullError
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
pr=(here/'PLAN.json').read_bytes();assert H(pr)=='e6ba1229ac454fb291138b37ae1851143926d4f935cf93d5dd3bcf959ccc3ecc';p=json.loads(pr)
sys.path.insert(0,str(here.parent/'cbv-conditional-pilot'));from check_cbv_predictive import hdus,table,cf_checks
from verify_cbv_alignment import verify
names=p['columns'][-6:]
def starts(t,N):
 cut=np.r_[0,np.flatnonzero(np.diff(t)>p['gap_max_cadences']*p['cadence_seconds']/86400)+1,len(t)]
 return np.concatenate([np.arange(l,r-N+1) for l,r in zip(cut[:-1],cut[1:]) if r-l>=N]) if any(r-l>=N for l,r in zip(cut[:-1],cut[1:])) else np.array([],dtype=int)
def windows(t,x,N):
 i=starts(t,N)
 if not len(i):return dict(n=0,finite=np.array([],dtype=bool),absolute=np.zeros((0,6)),relative=np.zeros((0,6)),range=np.zeros((0,6)))
 med=[];span=[]
 for col in range(x.shape[1]):
  w=np.lib.stride_tricks.sliding_window_view(x[:,col],N)[i]
  med.append(np.median(w,axis=1));span.append(np.ptp(w,axis=1))
 m=np.column_stack(med);s=np.column_stack(span);good=np.isfinite(m).all(axis=1)&np.isfinite(s).all(axis=1)
 rel=m.copy();rel[:,:4]-=np.nanmedian(np.where(np.isfinite(x[:,:4]),x[:,:4],np.nan),axis=0)
 rng=m.copy();rng[:,:4]=s[:,:4]
 return dict(n=len(i),finite=good,absolute=m,relative=rel,range=rng)
def hull(train,test):
 # Translate/scale both axes on the training set for numerical stability.
 if len(train)<3:return None
 c=train.mean(axis=0);scale=np.ptp(train,axis=0)
 if (scale<=0).any():return None
 a=(train-c)/scale;b=(test-c)/scale
 try:hh=ConvexHull(a)
 except QhullError:return None
 # Unit-scale rounding allowance only; ambiguous disagreements excluded.
 tol=32*np.finfo(float).eps
 half=(b@hh.equations[:,:2].T+hh.equations[:,2]<=tol).all(axis=1)
 v=a[hh.vertices].astype(np.longdouble);d=np.roll(v,-1,axis=0)-v
 # Independent oriented-edge test with explicit cross product.
 delta=b.astype(np.longdouble)[:,None,:]-v[None,:,:]
 cross=d[None,:,0]*delta[:,:,1]-d[None,:,1]*delta[:,:,0]
 edge=(cross>=-np.longdouble(tol)*np.sqrt((d*d).sum(axis=1))[None,:]).all(axis=1)
 ambiguous=half!=edge
 return half&edge,ambiguous,int(len(v))
def compare(a,b,mode):
 af=a['finite'];bf=b['finite'];x=a[mode][af];y=b[mode][bf]
 out=dict(train_windows=a['n'],test_windows=b['n'],train_finite=len(x),test_finite=len(y),test_missing=b['n']-len(y))
 if not len(x) or not len(y):
  out.update(status='UNAVAILABLE_NO_FINITE_WINDOWS',rectangle_inside=None,both_hulls_and_rectangle_inside=None);return out
 lo=x.min(axis=0);hi=x.max(axis=0);rect=((y>=lo)&(y<=hi)).all(axis=1)
 out.update(train_min=lo.tolist(),train_max=hi.tolist(),test_min=y.min(axis=0).tolist(),test_max=y.max(axis=0).tolist(),rectangle_inside=int(rect.sum()),coordinate_inside=((y>=lo)&(y<=hi)).sum(axis=0).tolist())
 h1=hull(x[:,:2],y[:,:2]);h2=hull(x[:,2:4],y[:,2:4])
 if h1 is None or h2 is None:
  out.update(status='UNAVAILABLE_DEGENERATE_HULL',both_hulls_and_rectangle_inside=None);return out
 v1,e1,n1=h1;v2,e2,n2=h2
 out.update(status='DESCRIPTIVE_EMPIRICAL_GEOMETRY_ONLY',position_hull_inside=int(v1.sum()),centroid_hull_inside=int(v2.sum()),hull_disagreements=int((e1|e2).sum()),hull_vertices=[n1,n2],both_hulls_and_rectangle_inside=int((rect&v1&v2).sum()))
 return out
products=[];rows=[]
for inp in p['inputs']:
 tic,sec=inp['tic'],inp['sector'];root=base/inp['root']/'terminal-output/custody';path=root/'fits'/(inp['digest']+'.fits')
 raw,hh=hdus(path,inp['digest']);h=hh[1][0];primary=hh[0][0];assert primary['TICID']==str(tic) and primary['SECTOR']==str(sec) and primary['SIMDATA']=='F' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h.get('BJDREFF','0'))==0
 tab=table(raw,h,hh[1][1]);assert all(f in tab.dtype.names for f in p['columns'])
 cfit=[]
 for col in p['columns']:
  j=next(j for j in range(1,int(h['TFIELDS'])+1) if h['TTYPE'+str(j)]==col);fmt=h['TFORM'+str(j)];ctype,typ={'D':(82,np.float64),'E':(42,np.float32),'J':(31,np.int32)}[fmt];cfit.append((j,col,ctype,typ))
 counts=verify(path,tab,cfit);cf=cf_checks(path);assert [None if x[1]==0 else x[1]==1 for x in cf]==[x[3] for x in hh]
 assert hh[0][3] and hh[1][3]
 # Exact prior admitted timestamp membership, not a new photometric quality gate.
 rawbin=(here.parent/'mono-screen-lane'/inp['filename']).read_bytes();assert H(rawbin)==inp['input_sha256'];n=struct.unpack('>i',rawbin[:4])[0];v=np.frombuffer(rawbin,dtype='>f8',offset=4).reshape(n,3)
 ids=np.flatnonzero(np.isfinite(tab['TIME']));tt=tab['TIME'][ids];assert np.all(np.diff(tt)>0)
 j=np.searchsorted(tt,v[:,0]);assert np.all(j<len(tt)) and np.array_equal(tt[j],v[:,0]);a=tab[ids[j]]
 assert np.all(a['QUALITY']==0) and np.array_equal(a['PDCSAP_FLUX_ERR'].astype(float),v[:,2])
 t=a['TIME'].astype(float)-a['TIMECORR'].astype(float);assert np.all(np.diff(t)>0)
 x=np.column_stack([a[c].astype(float) for c in names]);cut=np.r_[0,np.flatnonzero(np.diff(t)>p['major_gap_days'])+1,len(t)];segments=list(zip(cut[:-1].tolist(),cut[1:].tolist()))
 # No flux column used; only prevalidated membership and measurement-error metadata.
 products.append(dict(tic=tic,sector=sec,sha256=inp['digest'],native_rows=len(t),columns_verified=counts,segments=[dict(start=l,end=r,rows=r-l,startSpacecraftBTJD=float(t[l]),lastSpacecraftBTJD=float(t[r-1])) for l,r in segments],hdu_checksums=cf))
 comparisons=[]
 for k,(l,r) in enumerate(segments):
  mid=l+(r-l)//2;comparisons.append(('within_segment_half',k,l,mid,mid,r))
  if k+1<len(segments):
   m,n2=segments[k+1];comparisons.append(('consecutive_major_segments',k,l,r,m,n2))
 for typ,k,l,r,b,e in comparisons:
  for N in p['durations_cadences']:
   A=windows(t[l:r],x[l:r],N);B=windows(t[b:e],x[b:e],N)
   for mode in ('absolute','relative','range'):
    result=compare(A,B,mode)
    rows.append(dict(tic=tic,sector=sec,comparison=typ,index=k,train_index=[l,r],test_index=[b,e],durationCadences=N,representation=mode,**result))
summary=[]
for typ in ('within_segment_half','consecutive_major_segments'):
 for rep in ('absolute','relative','range'):
  z=[r for r in rows if (r['comparison'],r['representation'])==(typ,rep)]
  summary.append(dict(comparison=typ,representation=rep,n_comparisons=len(z),total_test_windows=sum(r['test_windows'] for r in z),finite_test=sum(r['test_finite'] for r in z),rectangle_inside=sum(r['rectangle_inside'] or 0 for r in z),both_hulls_and_rectangle=sum(r['both_hulls_and_rectangle_inside'] or 0 for r in z),hull_disagreements=sum(r.get('hull_disagreements',0) for r in z),unknown_comparisons=sum(r['status']!='DESCRIPTIVE_EMPIRICAL_GEOMETRY_ONLY' for r in z)))
out=dict(scope='METADATA_EMPIRICAL_SUPPORT_SCREEN_NO_SCIENTIFIC_CALIBRATION',plan_sha256=H(pr),products=products,feature_columns=names,rows=rows,summary=summary,protectedAccess=False,calibrationEligible=False,fap=None)
q=here/'RESULT.json';raw=(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n').encode()
if q.exists():assert q.read_bytes()==raw
else:q.write_bytes(raw)
print('products',len(products),'fields',sum(sum(x['columns_verified'].values()) for x in products),'comparison rows',len(rows),'SHA',H(raw))
print(json.dumps(summary,indent=2))
