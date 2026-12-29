import sys, io, zipfile, hashlib, csv, base64, urllib.request, importlib.abc, importlib.util
import numpy as np, scipy, scipy.special as sp, math, time, resource, multiprocessing as mp, json, warnings, platform
URL='https://files.pythonhosted.org/packages/e8/4b/febd9ed8c74417905949f770ce4cefa50d0433698cbb8cf1ca8136f962b0/dynesty-3.2.0-py3-none-any.whl'
SHA='ff7d1e13d07c86d82a98bb3f3415cc593f32e6b9eada0bbb27c8fe6e7339311b'
WHEEL=urllib.request.urlopen(URL,timeout=20).read()
assert len(WHEEL)==110847 and hashlib.sha256(WHEEL).hexdigest()==SHA
Z=zipfile.ZipFile(io.BytesIO(WHEEL))
record='dynesty-3.2.0.dist-info/RECORD'
members={n for n in Z.namelist() if not n.endswith('/')}
assert len(Z.namelist())==len(set(Z.namelist()))
records=list(csv.reader(io.StringIO(Z.read(record).decode())))
assert {r[0] for r in records}==members
verified=0
for path,h,size in records:
 if path==record:
  assert h==size==''
  continue
 algo,expected=h.split('=',1);assert algo=='sha256'
 data=Z.read(path)
 assert len(data)==int(size) and base64.urlsafe_b64encode(hashlib.sha256(data).digest()).decode().rstrip('=')==expected
 verified+=1
# Exact verified pure-Python wheel in a Linux memory file, standard zipimport
# and importlib.metadata (no source edits, no filesystem installation).
import os, importlib.metadata
memfd=os.memfd_create('dynesty-3.2.0.whl')
assert os.write(memfd,WHEEL)==len(WHEEL)
sys.path.insert(0,f'/proc/self/fd/{memfd}')
assert importlib.metadata.version('dynesty')=='3.2.0'
import dynesty
assert dynesty.__version__=='3.2.0',dynesty.__version__
print('ENV',json.dumps(dict(python=platform.python_version(),numpy=np.__version__,scipy=scipy.__version__,dynesty=dynesty.__version__,wheel_sha=SHA,wheel_size=len(WHEEL),record_verified=verified,record_entries=len(records))),flush=True)
BUDGET=32768; REPS=12; NLIVE=128; DLOGZ=.01
C=[
 ("narrow",[(1.,[.31,.43,.57,.67,.39],[.045,.055,.06,.04,.05])],np.ones(5)),
 ("multimodal",[(1.,[.23,.27,.25,.29,.24],[.045,.05,.055,.05,.045]),(.18,[.77,.71,.75,.73,.78],[.085,.09,.08,.075,.09])],np.ones(5)),
 ("hard",[(1.,[.04,.25,.46,.54,.52],[.025,.12,.08,.07,.09])],np.array([.08,.5,1.,1.,1.]))]
def truth(ci):
 name,cs,hi=C[ci]; return sum(a*np.prod(np.sqrt(2*np.pi)*np.array(s)*(sp.ndtr((hi-np.array(c))/s)-sp.ndtr(-np.array(c)/s))) for a,c,s in cs)
class Exhausted(BaseException):pass
class Counter:
 def __init__(self,ci):
  self.n=0;self.finite=0;_,cs,self.hi=C[ci];self.cs=[(math.log(a),np.array(c),np.array(s)) for a,c,s in cs]
 def __call__(self,x):
  if self.n>=BUDGET:raise Exhausted()
  self.n+=1
  if np.any(x>=self.hi):return -np.inf
  self.finite+=1
  l=[a-.5*np.sum(((x-c)/s)**2) for a,c,s in self.cs]
  return float(l[0] if len(l)==1 else np.logaddexp.reduce(l))
def prior(u):return u
def run(args):
 ci,r=args;f=Counter(ci);rng=np.random.default_rng(np.random.SeedSequence([20261225,ci,3,r]))
 t=time.perf_counter();cpu=time.process_time();sampler=None; last=None
 rec=dict(case=C[ci][0],method='dynesty_static_multi_unif',rep=r,seed=[20261225,ci,3,r],logz=None,status='UNKNOWN')
 try:
  with warnings.catch_warnings(record=True) as captured:
   warnings.simplefilter('always')
   sampler=dynesty.NestedSampler(f,prior,5,nlive=NLIVE,bound='multi',sample='unif',rstate=rng,queue_size=1)
   rec['init_calls']=f.n;rec['init_finite']=f.finite;rec['initial_logvol']=float(sampler.logvol_init)
   for step in sampler.sample(dlogz=DLOGZ,save_bounds=False):
    last=step
   if last is None: raise ValueError('zero dead iterations')
   delta=float(np.logaddexp(0.,max(sampler.live_logl)+last.logvol-last.logz))
   rec['estimated_dlogz_remaining']=delta
   rec['dead']=int(sampler.it-1)
   rec['stop_plateau']=bool(np.ptp(sampler.live_logl)==0)
   rec['status']='DLOGZ_STOP' if delta<DLOGZ else ('PLATEAU_STOP' if rec['stop_plateau'] else 'STOP_UNCLASSIFIED')
   sampler.add_final_live(print_progress=False)
   res=sampler.results
   logz=float(res.logz[-1]);logzerr=float(res.logzerr[-1]);lw=np.asarray(res.logwt,dtype=float)
   assert np.isfinite(logz) and np.isfinite(logzerr) and np.any(np.isfinite(lw))
   norms=float(sp.logsumexp(lw));w=np.exp(lw-norms)
   rec.update(logz=logz,model_logzerr=logzerr,posterior_quad_ess=float(1/np.sum(w*w)),posterior_quad_max=float(w.max()),posterior_quad_top10=float(np.sort(w)[-10:].sum()),logweight_normalization_difference=norms-logz,native_calls=int(sampler.ncall))
   assert rec['native_calls']==f.n, (rec['native_calls'],f.n)
   rec['warnings']=[str(x.message)[:300] for x in captured]
 except Exhausted:
  rec['status']='CAP_REACHED';rec['logz']=None
  if sampler is not None: rec['native_calls_committed']=int(sampler.ncall);rec['dead']=int(sampler.it-1)
 except Exception as e:
  rec['status']='ERROR_'+type(e).__name__;rec['error']=str(e)[:500];rec['logz']=None
 rec.update(calls=f.n,finite_calls=f.finite,wall=time.perf_counter()-t,cpu=time.process_time()-cpu,peak_rss_kib=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
 assert rec['calls']<=BUDGET
 return rec
if __name__=='__main__':
 for i,c in enumerate(C):print('TRUTH',c[0],format(truth(i),'.17g'),flush=True)
 ctx=mp.get_context('fork');rows=[]
 with ctx.Pool(2,maxtasksperchild=1) as pool:
  for row in pool.imap(run,[(i,r) for i in range(3) for r in range(REPS)],chunksize=1):
   rows.append(row);print('ROW',json.dumps(row,allow_nan=False,separators=(',',':')),flush=True)
 for ci,c in enumerate(C):
  rr=[x for x in rows if x['case']==c[0]];ok=[x for x in rr if x['logz'] is not None and math.isfinite(x['logz'])]
  v=np.array([math.exp(x['logz'])/truth(ci) for x in ok]);loge=np.log(v)
  summary=dict(case=c[0],method='dynesty_static_multi_unif',n=len(ok),fail=len(rr)-len(ok),statuses={s:sum(x['status']==s for x in rr) for s in sorted({x['status'] for x in rr})},total_calls=sum(x['calls'] for x in rr),
    mean_ratio=float(v.mean()) if len(v) else None,sd_ratio=float(v.std(ddof=1)) if len(v)>1 else None,
    relative_mcse_mean=float(v.std(ddof=1)/math.sqrt(len(v))) if len(v)>1 else None,
    rmse=float(np.sqrt(np.mean((v-1)**2))) if len(v) else None,median_abs_log=float(np.median(np.abs(loge))) if len(v) else None,
    min_ratio=float(v.min()) if len(v) else None,max_ratio=float(v.max()) if len(v) else None,
    logz_range=float(loge.max()-loge.min()) if len(v) else None,wall_sum=sum(x['wall'] for x in rr),cpu_sum=sum(x['cpu'] for x in rr),max_rss_kib=max(x['peak_rss_kib'] for x in rr))
  for key in ['init_calls','init_finite','initial_logvol','posterior_quad_ess','posterior_quad_max','posterior_quad_top10','model_logzerr','dead','estimated_dlogz_remaining','calls']:
   a=[x[key] for x in ok if x.get(key) is not None]
   if a:summary[key+'_median']=float(np.median(a));summary[key+'_min']=float(min(a));summary[key+'_max']=float(max(a))
  print('SUMMARY',json.dumps(summary,allow_nan=False,separators=(',',':')),flush=True)
