"""Fixed gap-aware empirical block model, artificial draws only; no Hunter FAP."""
import hashlib,json,math,struct
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
raw=(here/'PLAN.json').read_bytes();assert H(raw)=='f0b9fda4efebb53b017f27d257c2f278cc1666b77c98e13115e06c8ceb7d6924';plan=json.loads(raw)
assert plan['protectedAccess'] is False and plan['calibrationEligible'] is False
def jsonbytes(obj):return (json.dumps(obj,sort_keys=True,indent=2,allow_nan=False)+'\n').encode()
def boundaries(t):
 n=len(t);starts=np.r_[0,np.flatnonzero(np.diff(t)>plan['gap_max_cadences']*plan['cadence_seconds']/86400)+1];ends=np.r_[starts[1:],n];remaining=np.empty(n,dtype=int);labels=np.empty(n,dtype=int)
 for i,(l,r) in enumerate(zip(starts,ends,strict=True)):
  remaining[l:r]=r-np.arange(l,r);labels[l:r]=i
 return remaining,labels,list(zip(starts.tolist(),ends.tolist()))
def windows(t):
 rem,_,_=boundaries(t);return {n:np.flatnonzero(rem>=n) for n in plan['durations_cadences']}
def maxima(z,w):
 c=np.r_[0.,np.cumsum(z,dtype=float)]
 out=[]
 for n,i in w.items():
  assert len(i)>0
  a=(c[i+n]-c[i])/math.sqrt(n);out.append([float(-a.min()),float(a.max())])
 return dict(per_duration=out,joint=[max(x[0] for x in out),max(x[1] for x in out)])
def direct_verify(z,segments,actual):
 # independent direct windows, no prefix subtraction.
 for n,expected in zip(plan['durations_cadences'],actual['per_duration'],strict=True):
  a=np.concatenate([np.lib.stride_tricks.sliding_window_view(z[l:r],n).sum(axis=1)/math.sqrt(n) for l,r in segments if r-l>=n])
  assert np.allclose([-a.min(),a.max()],expected,rtol=1e-10,atol=1e-9)
def lags(z,labels):
 out={}
 for i in (1,15,30,120):
  keep=labels[:-i]==labels[i:];x,y=z[:-i][keep],z[i:][keep]
  out[str(i)]=float(np.corrcoef(x,y)[0,1]) if len(x)>1 else None
 return out
def generate(train,source_rem,target_rem,L,rng):
 n=len(target_rem)
 if L==1:
  return train[rng.integers(len(train),size=n)],n,1
 z=np.empty(n);i=0;blocks=0
 while i<n:
  j=int(rng.integers(len(train)));k=min(int(rng.geometric(1/L)),int(source_rem[j]),int(target_rem[i]))
  assert k>=1
  z[i:i+k]=train[j:j+k];i+=k;blocks+=1
 return z,blocks,n/blocks
rows=[];views={}
for item in plan['inputs']:
 sec=item['sector'];p=here.parent/'mono-screen-lane'/item['filename'];b=p.read_bytes()
 assert H(b)==item['input_sha256'];n=struct.unpack('>i',b[:4])[0];a=np.frombuffer(b,dtype='>f8',offset=4).reshape(n,3)
 cut=item['train_rows'];assert len(a)==cut+item['holdout_rows']
 t=a[:,0].astype(float);err=a[:,2].astype(float);assert np.all(err>0) and np.all(np.diff(t)>0)
 assert np.flatnonzero(np.diff(t)>.25).tolist()==[cut-1] and t[cut-1]==item['train_end'] and t[cut]==item['holdout_start']
 f=a[:cut,1].astype(float);m=float(np.median(f));assert m==item['train_median']
 train=(f-m)/err[:cut];sr,sl,sseg=boundaries(t[:cut]);tr,tl,tseg=boundaries(t[cut:]);w=windows(t[cut:]);tw=windows(t[:cut])
 tmax=maxima(train,tw);direct_verify(train,sseg,tmax)
 # Holdout flux values are deliberately not accessed here. Only times/errors/digest.
 views[sec]=(a,cut,m,err,tr,tl,tseg,w)
 for L in plan['models']:
  draws=[];means=[];counts=[];ac=[]
  for j in range(plan['draws']):
   rng=np.random.default_rng(np.random.SeedSequence([plan['seed'],sec,L,j]));z,blocks,meanlen=generate(train,sr,tr,L,rng)
   assert np.isfinite(z).all();vv=maxima(z,w)
   if j<3:direct_verify(z,tseg,vv)
   draws.append(vv);means.append(meanlen);counts.append(blocks);ac.append(lags(z,tl))
  rows.append(dict(sector=sec,L=L,draws=draws,mean_block_length=means,block_counts=counts,lag_correlations=ac,train_rows=len(train),target_rows=len(tr),source_segments=len(sseg),target_segments=len(tseg),window_counts={str(n):len(ids) for n,ids in w.items()},training_maxima=tmax,training_lags=lags(train,sl),training_mean=float(train.mean()),training_sd=float(train.std())))
draw_result=dict(scope='ARTIFICIAL_PREDICTIVE_DRAWS_TRAIN_ONLY_HOLDOUT_FLUX_NOT_EVALUATED',plan_sha256=H(raw),rows=rows,calibrationEligible=False,protectedAccess=False)
f=here/'DRAWS.json';b=jsonbytes(draw_result)
if f.exists():assert f.read_bytes()==b
else:f.write_bytes(b)
assert f.read_bytes()==b
# Freeze the artifact before evaluating actual holdout flux.
drawsha=H(b);observed={}
for sec,(a,cut,m,err,tr,tl,tseg,w) in views.items():
 hold=(a[cut:,1].astype(float)-m)/err[cut:];assert np.isfinite(hold).all()
 vmax=maxima(hold,w);direct_verify(hold,tseg,vmax)
 observed[sec]=dict(maxima=vmax,lags=lags(hold,tl),mean=float(hold.mean()),sd=float(hold.std()))
result=[]
for r in rows:
 sec=r['sector'];o=observed[sec];d=np.array([v['joint'] for v in r['draws']]);v=np.array(o['maxima']['joint']);counts=(d>=v).sum(axis=0)
 result.append(dict(sector=sec,L=r['L'],target_rows=r['target_rows'],source_segments=r['source_segments'],target_segments=r['target_segments'],window_counts=r['window_counts'],training_maxima=r['training_maxima'],training_lags=r['training_lags'],training_mean=r['training_mean'],training_sd=r['training_sd'],observed=o,artificial_median=np.median(d,axis=0).tolist(),artificial_975_quantile=np.quantile(d,.975,axis=0).tolist(),artificial_range=[d.min(axis=0).tolist(),d.max(axis=0).tolist()],artificial_ge_observed=counts.tolist(),inclusive_rank_numerators=(counts+1).tolist(),rank_denominator=plan['draws']+1,outside_predeclared_tail=(counts<=4).tolist(),median_actual_block_length=float(np.median(r['mean_block_length'])),median_lags={i:float(np.median([a[i] for a in r['lag_correlations'] if a[i] is not None])) for i in ('1','15','30','120')}))
out=dict(scope='EMPIRICAL_GENERATOR_HELDOUT_MODEL_CRITICISM_NOT_CALIBRATION',plan_sha256=H(raw),draws_sha256=drawsha,draws_total=len(rows)*plan['draws'],directions=['negative','positive'],results=result,calibrationEligible=False,protectedAccess=False,fap=None)
f=here/'RESULT.json';b=jsonbytes(out)
if f.exists():assert f.read_bytes()==b
else:f.write_bytes(b)
print('draws',out['draws_total'],'sha',drawsha,'result',H(b))
for r in result:print(r['sector'],r['L'],'observed',r['observed']['maxima']['joint'],'median',r['artificial_median'],'rank numerator',r['inclusive_rank_numerators'],'tail failure',r['outside_predeclared_tail'],'block',r['median_actual_block_length'])
