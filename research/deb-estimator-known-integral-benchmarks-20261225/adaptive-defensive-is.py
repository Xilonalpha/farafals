import numpy as np, scipy, scipy.special as sp, math, time, resource, multiprocessing as mp, json, statistics as stats
N=512; K=63; BUDGET=N*(K+1); REPS=12
C=[
 ("narrow",[(1.,[.31,.43,.57,.67,.39],[.045,.055,.06,.04,.05])],np.ones(5)),
 ("multimodal",[(1.,[.23,.27,.25,.29,.24],[.045,.05,.055,.05,.045]),(.18,[.77,.71,.75,.73,.78],[.085,.09,.08,.075,.09])],np.ones(5)),
 ("hard",[(1.,[.04,.25,.46,.54,.52],[.025,.12,.08,.07,.09])],np.array([.08,.5,1.,1.,1.]))]
def truth(ci):
 name,cs,hi=C[ci]; return sum(a*np.prod(np.sqrt(2*np.pi)*np.array(s)*(sp.ndtr((hi-np.array(c))/s)-sp.ndtr(-np.array(c)/s))) for a,c,s in cs)
class Counter:
 def __init__(self,ci):self.ci=ci;self.n=0
 def __call__(self,x):
  self.n+=len(x)
  if self.n>BUDGET:raise RuntimeError('budget')
  _,cs,hi=C[self.ci]
  y=np.stack([math.log(a)-.5*np.sum(((x-np.array(c))/s)**2,axis=1) for a,c,s in cs],axis=1)
  l=sp.logsumexp(y,axis=1)
  l[np.any(x>=hi,axis=1)]=-np.inf
  return l
def wm(lw):
 if not np.any(np.isfinite(lw)):return (None,None,None)
 w=np.exp(lw-sp.logsumexp(lw));return (float(1/np.sum(w*w)),float(w.max()),float(np.sort(w)[-10:].sum()))

from scipy.cluster.vq import kmeans2
PILOT=8192; EVAL=24576
assert PILOT+EVAL==BUDGET
def adaptive(ci,rep,f):
 tr=np.random.default_rng(np.random.SeedSequence([20261225,ci,3,rep,0]))
 ev=np.random.default_rng(np.random.SeedSequence([20261225,ci,3,rep,1]))
 x=tr.random((PILOT,5)); p_logl=f(x); vp=float(np.isfinite(p_logl).mean())
 p_ess=wm(p_logl)[0]; fallback='NONE'
 means=[];scales=[];mass=[]
 if p_ess is None:
  fallback='PILOT_NO_SUPPORT_UNIFORM'
 else:
  weights=np.exp(p_logl-sp.logsumexp(p_logl))
  cdf=np.cumsum(weights);cdf[-1]=1.
  idx=np.searchsorted(cdf,(tr.random()+np.arange(4096))/4096,side='right')
  try:
   cent,_=kmeans2(x[idx],4,iter=10,minit='++',missing='raise',rng=tr)
   if not np.all(np.isfinite(cent)):raise ValueError('invalid_centroid')
   label=np.argmin(np.sum((x[:,None,:]-cent[None,:,:])**2,axis=2),axis=1)
  except Exception:
   # A deterministic weighted moment fallback; no additional likelihood evaluations.
   label=np.zeros(PILOT,dtype=int);fallback='KMEANS_SINGLE_COMPONENT'
  for j in np.unique(label):
   s=label==j; w=weights[s]; mj=float(w.sum())
   if mj<=0:continue
   w=w/mj; xx=x[s];mu=np.sum(w[:,None]*xx,axis=0)
   var=np.sum(w[:,None]*(xx-mu)**2,axis=0)
   sd=np.maximum(np.sqrt(var),.02)
   if not np.all(np.isfinite(mu)) or not np.all(np.isfinite(sd)):raise ValueError('nonfinite_fit')
   means.append(mu);scales.append(sd);mass.append(mj)
 if not mass:
  y=ev.random((EVAL,5));logq=np.zeros(EVAL)
 else:
  means=np.array(means);scales=np.array(scales);mass=np.array(mass);mass/=mass.sum()
  probs=np.r_[.2,.8*mass]; probs/=probs.sum()
  label=ev.choice(len(probs),size=EVAL,p=probs);y=np.empty((EVAL,5))
  s=label==0;y[s]=ev.random((int(s.sum()),5))
  lo=sp.ndtr(-means/scales);hi=sp.ndtr((1-means)/scales);z=hi-lo
  if np.any(z<=0) or not np.all(np.isfinite(z)):raise ValueError('invalid_normalizer')
  for j in range(len(mass)):
   s=label==j+1;n=int(s.sum())
   u=lo[j]+ev.random((n,5))*z[j]
   y[s]=means[j]+scales[j]*sp.ndtri(u)
  if not np.all(np.isfinite(y)) or np.any(y<0) or np.any(y>=1):raise ValueError('nonrepresentable_prior_draw')
  logcomp=np.stack([math.log(.8*mass[j])+np.sum(-.5*((y-means[j])/scales[j])**2
    -np.log(scales[j])-0.5*math.log(2*math.pi)-np.log(z[j]),axis=1) for j in range(len(mass))],axis=1)
  logq=sp.logsumexp(np.c_[np.full(EVAL,math.log(.2)),logcomp],axis=1)
  if not np.all(np.isfinite(logq)) or np.any(logq<math.log(.2)-1e-12):raise ValueError('invalid_defensive_q')
 ll=f(y); w=ll-logq
 ess,mx,top=wm(w)
 if ess is None:return dict(status='NO_EVAL_SUPPORT',logz=None,calls=f.n,pilot_viability=vp,
                           eval_viability=0.,pilot_ess=p_ess,fallback=fallback,components=len(mass))
 lz=float(sp.logsumexp(w)-math.log(EVAL))
 rel=math.sqrt(max(0,(EVAL/ess-1)/(EVAL-1)))
 return dict(status='COMPLETE',logz=lz,calls=f.n,pilot_calls=PILOT,eval_calls=EVAL,pilot_viability=vp,
  eval_viability=float(np.isfinite(ll).mean()),pilot_ess=p_ess,components=len(mass),fallback=fallback,
  raw_ess=ess,relative_mcse=rel,raw_max=mx,raw_top10=top,
  engineering_gate=bool(ess>=100 and rel<=.10 and mx<=.05 and top<=.25))
def run(args):
 ci,r=args;f=Counter(ci);t=time.perf_counter();cpu=time.process_time()
 try:out=adaptive(ci,r,f)
 except Exception as e:out=dict(status='ERROR_'+type(e).__name__,logz=None,calls=f.n)
 out.update(case=C[ci][0],method='adaptive_defensive_IS',rep=r,wall=time.perf_counter()-t,cpu=time.process_time()-cpu,
 peak_rss_kib=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
 return out
if __name__=='__main__':
 print('ENV',np.__version__,scipy.__version__,flush=True)
 for i,c in enumerate(C):print('TRUTH',c[0],format(truth(i),'.17g'),flush=True)
 ctx=mp.get_context('fork');args=[(ci,r) for ci in range(3) for r in range(REPS)]
 with ctx.Pool(2,maxtasksperchild=1) as pool:rows=pool.map(run,args,chunksize=1)
 for r in rows:print('ROW',json.dumps(r,allow_nan=False,separators=(',',':')),flush=True)
 for ci,c in enumerate(C):
  rr=[x for x in rows if x['case']==c[0]]
  ok=[x for x in rr if x['logz'] is not None and math.isfinite(x['logz'])]
  v=np.array([math.exp(x['logz'])/truth(ci) for x in ok]);loge=np.log(v)
  o=dict(case=c[0],method='adaptive_defensive_IS',n=len(ok),fail=len(rr)-len(ok),total_calls=sum(x['calls'] for x in rr),
    mean_ratio=float(v.mean()) if len(v) else None,sd_ratio=float(v.std(ddof=1)) if len(v)>1 else None,
    relative_mcse_mean=float(v.std(ddof=1)/math.sqrt(len(v))/v.mean()) if len(v)>1 else None,
    rmse=float(np.sqrt(np.mean((v-1)**2))) if len(v) else None,median_abs_log=float(np.median(np.abs(loge))) if len(v) else None,
    min_ratio=float(v.min()) if len(v) else None,max_ratio=float(v.max()) if len(v) else None,
    logz_range=float(loge.max()-loge.min()) if len(v) else None,wall_sum=sum(x['wall'] for x in rr),
    cpu_sum=sum(x['cpu'] for x in rr),max_rss_kib=max(x['peak_rss_kib'] for x in rr),
    engineering_gate_pass=sum(x.get('engineering_gate',False) for x in rr),fallbacks=sum(x.get('fallback','')!='NONE' for x in rr))
  for key in ['pilot_viability','eval_viability','pilot_ess','components','raw_ess','relative_mcse','raw_max','raw_top10']:
   a=[x[key] for x in ok if x.get(key) is not None]
   if a:o[key+'_median']=float(np.median(a));o[key+'_min']=float(min(a));o[key+'_max']=float(max(a))
  print('SUMMARY',json.dumps(o,allow_nan=False,separators=(',',':')),flush=True)
