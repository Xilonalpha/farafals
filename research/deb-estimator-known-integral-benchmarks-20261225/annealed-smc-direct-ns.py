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
def move(x,ll,beta,rng,f):
 n=len(x); s=np.where(rng.random(n)<.5,.02,.2); p=np.mod(x+rng.normal(size=x.shape)*s[:,None],2.)
 p=np.where(p>1.,2.-p,p); ind=rng.random(n)<.1;p[ind]=rng.random((int(ind.sum()),x.shape[1]))
 new=f(p); ok=np.isfinite(new); old=np.isfinite(ll); both=ok&old
 accept=ok&(~old)
 accept[both]=np.log(rng.random(both.sum()))<beta*(new[both]-ll[both])
 x[accept]=p[accept];ll[accept]=new[accept]
 return int(accept.sum())
def anneal(ci,mi,rng,f):
 x=rng.random((N,5));ll=f(x);viable=int(np.isfinite(ll).sum());anc=np.arange(N)
 if viable==0:
  return dict(status='NO_INITIAL_SUPPORT', logz=None, viability=0., calls=f.n)
 smc=mi==1;lw=np.zeros(N) if not smc else np.full(N,-math.log(N)); logz=0.; miness=N; resamps=0; acc=0;prev=0.
 for beta in (np.arange(1,K+1)/K)**3:
  lw=lw+(beta-prev)*ll
  if smc:
   increment=sp.logsumexp(lw)
   if not np.isfinite(increment):return dict(status='NO_WEIGHT',logz=None,viability=viable/N,calls=f.n)
   logz+=increment;lw-=increment
   ess=wm(lw)[0];miness=min(miness,ess)
   if ess<N/2:
    cum=np.cumsum(np.exp(lw));cum[-1]=1.
    idx=np.searchsorted(cum,(rng.random()+np.arange(N))/N,side='right')
    x=x[idx].copy();ll=ll[idx].copy();anc=anc[idx];lw.fill(-math.log(N));resamps+=1
  acc+=move(x,ll,beta,rng,f);prev=beta
 ess,mx,top=wm(lw)
 if not smc:
  logz=sp.logsumexp(lw)-math.log(N)
  relse=math.sqrt(max(0,(N/ess-1)/(N-1)))
  return dict(status='COMPLETE',logz=float(logz),viability=viable/N,calls=f.n,
    ais_path_ess=ess,path_max=mx,path_top10=top,relative_mcse=relse,acceptance=acc/(K*N))
 weights=np.exp(lw-sp.logsumexp(lw));ancestral=np.bincount(anc,weights=weights,minlength=N)
 return dict(status='COMPLETE',logz=float(logz),viability=viable/N,calls=f.n,incremental_min_ess=miness,
  particle_ess=ess,particle_max=mx,particle_top10=top,ancestry_ess=float(1/np.sum(ancestral**2)),
  ancestry_unique=int(np.count_nonzero(ancestral)),resamples=resamps,acceptance=acc/(K*N))
def nested(ci,rng,f):
 x0=rng.random((N,5));l0=f(x0);good=np.flatnonzero(np.isfinite(l0));p=len(good)/N
 if len(good)<2:return dict(status='INSUFFICIENT_INITIAL_SUPPORT',logz=None,viability=p,calls=f.n)
 idx=good[:64];x=x0[idx].copy();ll=l0[idx].copy();n=len(ll);i=0;logdead=[];dead_l=[]
 while f.n<BUDGET:
  worst=int(np.argmin(ll));cut=ll[worst];found=False
  while f.n<BUDGET:
   est=max(1/BUDGET,p*math.exp(-i/n))
   k=min(64,int(math.ceil(1/est)),BUDGET-f.n)
   prop=rng.random((k,5));l=f(prop);valid=np.flatnonzero(l>cut)
   if len(valid):
    t=valid[0];found=True;break
  if not found:break
  logdead.append(-i/n+math.log(-math.expm1(-1/n))+cut);dead_l.append(cut)
  x[worst]=prop[t];ll[worst]=l[t];i+=1
 live=-i/n-math.log(n)+ll
 terms=np.r_[logdead,live];logs=np.r_[dead_l,ll]
 cond=float(sp.logsumexp(terms));ess,mx,top=wm(terms);w=np.exp(terms-cond)
 H=float(np.sum(w*(logs-cond)));livefrac=float(np.exp(sp.logsumexp(live)-cond))
 dz=float(np.logaddexp(sp.logsumexp(logdead),-i/n+float(ll.max()))-sp.logsumexp(logdead)) if logdead else None
 return dict(status='CAP_REACHED',logz=math.log(p)+cond,viability=p,calls=f.n,nlive=n,dead=i,
  posterior_quad_ess=ess,posterior_quad_max=mx,posterior_quad_top10=top,
  model_logzerr=math.sqrt(max(0,H)/n),estimated_live_fraction=livefrac,estimated_dlogz_remaining=dz)
def run(args):
 ci,mi,r=args;f=Counter(ci);rng=np.random.default_rng(np.random.SeedSequence([20261225,ci,mi,r]));t=time.perf_counter();cpu=time.process_time()
 try:
  result=anneal(ci,mi,rng,f) if mi<2 else nested(ci,rng,f)
 except Exception as e:
  result=dict(status='ERROR_'+type(e).__name__,logz=None,calls=f.n)
 result.update(case=C[ci][0],method=['AIS','SMC','NS_direct'][mi],rep=r,wall=time.perf_counter()-t,cpu=time.process_time()-cpu,peak_rss_kib=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
 return result
if __name__=='__main__':
 print('ENV',np.__version__,scipy.__version__,flush=True)
 for i,c in enumerate(C):print('TRUTH',c[0],format(truth(i),'.17g'),flush=True)
 # One process per run gives process peak RSS; two concurrent runs fixed for bounded resource use.
 ctx=mp.get_context('fork')
 args=[(ci,mi,r) for ci in range(3) for mi in range(3) for r in range(REPS)]
 with ctx.Pool(2,maxtasksperchild=1) as pool:
  rows=pool.map(run,args,chunksize=1)
 for x in rows:print('ROW',json.dumps(x,allow_nan=False,separators=(',',':')),flush=True)
 for ci,c in enumerate(C):
  zt=truth(ci)
  for mi,m in enumerate(['AIS','SMC','NS_direct']):
   rr=[x for x in rows if x['case']==c[0] and x['method']==m]
   ok=[x for x in rr if x['logz'] is not None and math.isfinite(x['logz'])]
   v=np.array([math.exp(x['logz'])/zt for x in ok]);loge=np.log(v)
   summary=dict(case=c[0],method=m,n=len(ok),fail=len(rr)-len(ok),total_calls=sum(x['calls'] for x in rr),
    mean_ratio=float(v.mean()) if len(v) else None,sd_ratio=float(v.std(ddof=1)) if len(v)>1 else None,
    relative_mcse_mean=float(v.std(ddof=1)/math.sqrt(len(v))) if len(v)>1 else None,
    rmse=float(np.sqrt(np.mean((v-1)**2))) if len(v) else None,median_abs_log=float(np.median(np.abs(loge))) if len(v) else None,
    min_ratio=float(v.min()) if len(v) else None,max_ratio=float(v.max()) if len(v) else None,
    logz_range=float(loge.max()-loge.min()) if len(v) else None,wall_sum=sum(x['wall'] for x in rr),
    cpu_sum=sum(x['cpu'] for x in rr),max_rss_kib=max(x['peak_rss_kib'] for x in rr))
   metrics=['viability','ais_path_ess','path_max','path_top10','relative_mcse','incremental_min_ess','particle_ess','particle_max','particle_top10','ancestry_ess','ancestry_unique','resamples','acceptance','nlive','dead','posterior_quad_ess','posterior_quad_max','posterior_quad_top10','model_logzerr','estimated_live_fraction','estimated_dlogz_remaining']
   for key in metrics:
    a=[x[key] for x in ok if x.get(key) is not None]
    if a:summary[key+'_median']=float(np.median(a));summary[key+'_min']=float(min(a));summary[key+'_max']=float(max(a))
   print('SUMMARY',json.dumps(summary,allow_nan=False,separators=(',',':')),flush=True)
