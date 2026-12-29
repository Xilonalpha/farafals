"""Numerically verify morphology and exact worker booleans independently, no new gates."""
import hashlib,json,math,struct,sys,collections
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
repo=here.parent/'exactrepo/research/hunter-completion-8d86';sys.path.insert(0,str(repo))
import audit_pairs
assert H(Path(audit_pairs.__file__).read_bytes())=='4bc38fbee8652c57f52cf3e84f564b9ebd1a68901af4dcf1da5d3bc3328aa661'
from physical import flatten,mask
p=(here/'INPUTS.json').read_bytes();assert H(p)=='d80b6a1770a0fe2e043f2489e23ec2dea9591f4786bf1d19fdd52a45b3b25d29';plan=json.loads(p)
kraw=(here/'KOTLIN.json').read_bytes();k=json.loads(kraw);assert len(k['results'])==len(plan['rows'])==140 and k['fap'] is None
def read(f):
 b=f.read_bytes();n=struct.unpack('>i',b[:4])[0];assert len(b)==4+24*n
 return b,np.frombuffer(b,dtype='>f8',offset=4).reshape(n,3).astype(float).T
def grouped(obs):
 t,f,s=obs;stride=max(2,math.ceil(len(t)/3600));edges=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)]
 groups=[slice(i,min(i+stride,b)) for a,b in zip(edges,edges[1:]) for i in range(a,b,stride)]
 mt=np.array([np.add.accumulate(t[g])[-1]/(g.stop-g.start) for g in groups]);mf=np.array([np.add.accumulate(f[g])[-1]/(g.stop-g.start) for g in groups]);me=np.array([math.sqrt(np.add.accumulate(s[g]*s[g])[-1])/(g.stop-g.start) for g in groups])
 scratch=min(len(mt),512); med=[]
 for i,(l,r) in enumerate(zip(mt.searchsorted(mt-.5),mt.searchsorted(mt+.5,side='right'))):
  q=np.sort(mf[l:r:max(1,(r-l)//scratch)][:scratch]);n=len(q);med.append(mf[i] if n==0 else q[n//2] if n%2 else q[n//2-1]/2+q[n//2]/2)
 med=np.array(med);norm=mf/med-1;keep=np.isfinite(med)&(med>0)&(norm>=-1)&(norm<=.25)
 return mt[keep],norm[keep],(me/med)[keep]
data={};input_errors=[]
for q in plan['inputs']:
 for side,prod in q['products'].items():
  b,x=read(here.parent/'mono-screen-lane'/prod['input_filename']);assert H(b)==prod['input_sha256'] and x.shape[1]==prod['rawRows']
  t=flatten(x,None) if prod['trend'].startswith('NATIVE') else grouped(x)
  assert len(t[0])==prod['retained']
  data[q['tic'],1,side]=t
  if q['mask']:
   m=q['mask']['mask'];data[q['tic'],2,side]=mask(t,m['periodDays'],m['epochBtjd'],m['durationHours'])
for x in k['inputs']:
 b,z=read(here/x['filename']);assert H(b)==x['seriesSha256'];t=np.array(data[x['tic'],x['pass'],x['side']]);assert np.array_equal(t,z),(x,float(np.max(abs(t-z))))
 input_errors.append(dict(tic=x['tic'],side=x['side'],pass_number=x['pass'],rows=x['rows'],sha256=H(b),exact=True))
def morph(data,geo):
 t,y,e=data;P,T,D=geo
 phase=(t-T)/P;half=D/(48*P);cyc=np.floor(phase+.5).astype(np.int64);sec=np.floor(phase).astype(np.int64)
 pm=(phase-cyc>=-half)&(phase-cyc<half);sm=~pm&(phase-sec-.5>=-half)&(phase-sec-.5<half);om=~(pm|sm)
 v=y[om];base=float(v.mean());ref=1+base;variance=float(np.var(v,ddof=1));dt=np.diff(t);cad=float(np.sort(dt)[len(dt)//2]);pairs=np.diff(t[om])<=1.5*cad
 a=(v[:-1]-base)[pairs];b=(v[1:]-base)[pairs];power=float(np.sum(a*a+b*b));rho=float(np.clip(np.sum(2*a*b)/power,0,.9)) if power>0 else 0
 inf=(1+rho)/(1-rho)
 def meanvar(m):return float(np.maximum(variance,e[m]**2).sum()*inf/m.sum()**2)
 def estimate(m,labels):
  events=[]
  for key in np.unique(labels[m]):
   q=m&(labels==key)
   if q.sum()>=2:events.append((float(y[q].mean()),meanvar(q)))
  if len(events)<2:return None,len(events)
  z=np.array(events);avg=float(z[:,0].mean());err=max(float(np.var(z[:,0],ddof=1)/len(z)),float(z[:,1].sum()/len(z)**2))
  if not np.isfinite(err) or err<=0:return None,len(events)
  return (base-avg,err),len(events)
 if len(v)<10 or ref<=0 or not math.isfinite(variance):raise ValueError('unexpected unmodeled invalid case')
 od,no=estimate(pm&(cyc%2!=0),cyc);ev,ne=estimate(pm&(cyc%2==0),cyc);se,ns=estimate(sm,sec)
 def ppm(x):return max(x[0],0)/ref*1e6 if x is not None and max(x[0],0)/ref<1 else None
 op,ep,sp=map(ppm,(od,ev,se))
 oes=abs(od[0]-ev[0])/math.sqrt(od[1]+ev[1]) if op is not None and ep is not None else None
 se_err=math.sqrt(se[1]+meanvar(om)) if sp is not None else None
 ss=max(se[0],0)/se_err if se_err is not None else None
 veto=oes is not None and 0<=oes<=3 and ss is not None and ss<3
 status='PASS' if veto else 'MEASURED_THRESHOLD_BREACH_NOT_EB_CONFIRMATION' if (oes is not None and oes>3) or (ss is not None and ss>=3) else 'MORPHOLOGY_UNAVAILABLE_OR_INVALID'
 return dict(oddDepthPpm=op,evenDepthPpm=ep,oddEvenSigmaDiff=oes,secondaryDepthPpm=sp,secondarySnr=ss,secondaryErrorPpm=se_err/ref*1e6 if se_err is not None else None,passesVeto=veto,evidenceStatus=status),dict(oddEvents=no,evenEvents=ne,secondaryEvents=ns,outsideRows=int(om.sum()),estimatedCorrelation=float(rho))
maxerr=collections.defaultdict(float);matches=0;measured=0;details=[];counts=collections.Counter();mismatches=[]
for i,(q,r) in enumerate(zip(plan['rows'],k['results'],strict=True)):
 assert r['index']==i
 for j,side in enumerate(('FITS_A','FITS_B')):
  actual=r['sides'][j];assert actual['side']==side
  expected,c=morph(data[q['tic'],q['pass_number'],side],q['geometry'])
  for a,v in expected.items():
   observed=actual[a]
   if type(v) is float:
    assert observed is not None
    diff=abs(v-observed);maxerr[a]=max(maxerr[a],diff)
    assert math.isclose(v,observed,rel_tol=2e-10,abs_tol=1e-8),(i,side,a,v,observed)
    measured+=1
   else:assert v==observed,(i,side,a,v,observed)
  if actual['passesVeto']==q['worker_veto'][j]:matches+=1
  else:mismatches.append(dict(index=i,tic=q['tic'],side=side,lane=q['lane'],pass_number=q['pass_number'],expected=q['worker_veto'][j],actual=actual['passesVeto']))
  if q['worker_measured']:
   for a,v in zip(('oddEvenSigmaDiff','secondarySnr'),q['worker_measured'][j*2:j*2+2],strict=True):
    assert math.isclose(actual[a],v,rel_tol=2e-10,abs_tol=1e-8)
  counts[actual['evidenceStatus']]+=1
  details.append(dict(index=i,tic=q['tic'],side=side,lane=q['lane'],rank=q['rank'],pass_number=q['pass_number'],geometry=q['geometry'],workerVeto=q['worker_veto'][j],independent=expected,coverage=c))
out=dict(scope='MORPHOLOGY_ALL_VISITED_RANKS_AND_DIRECT_CLOCKS_NO_RETIMING_NOT_FAP',input_sha256=H(p),kotlin_sha256=H(kraw),rows=140,side_checks=280,exact_prepared_inputs=input_errors,numeric_measurements_checked=measured,max_abs_error=dict(maxerr),worker_boolean_matches=matches,worker_mismatches=mismatches,states=dict(counts),calibrationEligible=False,protectedAccess=False,fap=None,details=details)
(here/'RESULT.json').write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False,default=lambda v:v.item())+'\n')
print(json.dumps({a:b for a,b in out.items() if a not in ('details','exact_prepared_inputs')},sort_keys=True))
assert not mismatches
