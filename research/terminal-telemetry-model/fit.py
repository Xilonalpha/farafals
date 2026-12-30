import ctypes,hashlib,json,pathlib,struct,sys,math,numpy as np
from scipy import linalg,optimize,stats
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();r=json.loads((P/'RECEIPT.json').read_bytes());raw=(P/'INPUT.bin').read_bytes();assert H(raw)==r['input_sha256'];n,=struct.unpack_from('>i',raw);pos=4;data=[]
for i in range(n):
 k,=struct.unpack_from('>i',raw,pos);pos+=4;a=np.frombuffer(raw,'>f8',count=k*6,offset=pos).reshape(k,6).astype(float);pos+=k*48;data.append(a)
assert pos==len(raw) and n==6
lib=ctypes.CDLL('/tmp/terminal-telemetry-whiten.so');p=ctypes.POINTER(ctypes.c_double);nd=np.ctypeslib.ndpointer(np.float64,flags='C_CONTIGUOUS');lib.whiten.argtypes=[ctypes.c_int,ctypes.c_int,nd,nd,nd,ctypes.c_double,ctypes.c_double,ctypes.c_double,nd,p]
def design(a,mode):
 t,y,e,c1,c2,bg=a.T;X=np.column_stack([np.ones(len(t)),(t-t[0])/(t[-1]-t[0])]+([c1,c2,bg] if mode else []))
 if mode:X[:,2:]=(X[:,2:]-X[:,2:].mean(axis=0))/X[:,2:].std(axis=0)
 return np.ascontiguousarray(t),np.ascontiguousarray(e),np.ascontiguousarray(np.column_stack([X,y-y[0]]))
def eval_model(d,pars,coords=False):
 t,e,x=d;out=np.empty_like(x);ld=ctypes.c_double();assert lib.whiten(len(t),x.shape[1],t,e,x,*pars,out,ctypes.byref(ld))==0
 m=x.shape[1]-1;(q,tau),rr=linalg.qr(out[:,:m],mode='raw')
 assert abs(np.linalg.det(rr))>0
 v=np.array(out[:,-1,None],order='F');kw=dict(side='L',trans='T',a=q,tau=tau,c=v);_,w,info=linalg.lapack.dormqr(**kw,lwork=-1);assert info==0
 z,_,info=linalg.lapack.dormqr(**kw,lwork=int(w[0]));assert info==0;z=z[m:,0];ll=-.5*(float(z@z)+ld.value+len(t)*math.log(2*math.pi))
 return (ll,z)if coords else ll
rows=[];buf=bytearray(struct.pack('>i',12));ref=bytearray(struct.pack('>i',12))
for i in range(3):
 for mode in range(2):
  a,b=data[2*i:2*i+2];da,db=design(a,mode),design(b,mode);t,e,x=da;step=float(np.median(np.diff(t)));span=float(t[-1]-t[0]);sca=max(float(np.std(x[:,-1])),float(np.median(e)));lo=math.log(sca*1e-6);hi=math.log(sca*4);tl=math.log(step/4);th=math.log(span)
  candidates=[(eval_model(da,(0.,step,0.)),(0.,step,0.),{'case':'reported_errors_only','converged':True,'evaluations':1})]
  # Each fixed boundary family is fitted only in A. No B selection.
  for family in ['jitter','ou','ou_jitter']:
   if family=='jitter':bounds=[(lo,hi)];init=[math.log(sca*.25)];unpack=lambda z:(0.,step,math.exp(z[0]))
   elif family=='ou':bounds=[(lo,hi),(tl,th)];init=[math.log(sca*.5),math.log(step*10)];unpack=lambda z:(math.exp(z[0]),math.exp(z[1]),0.)
   else:bounds=[(lo,hi),(tl,th),(lo,hi)];init=[math.log(sca*.5),math.log(step*10),math.log(sca*.25)];unpack=lambda z:tuple(map(math.exp,z))
   q=optimize.minimize(lambda z:-eval_model(da,unpack(z)),init,method='L-BFGS-B',bounds=bounds,options={'maxiter':80,'maxfun':400,'ftol':1e-10})
   pars=unpack(q.x);candidates.append((-float(q.fun),pars,{'case':family,'converged':bool(q.success),'evaluations':int(q.nfev),'message':str(q.message)}))
  best=max(candidates,key=lambda x:x[0]);ll,pars,ctx=best;assert np.isfinite(ll)
  rr=dict(group=i,model='telemetry'if mode else 'baseline',A_fit_candidates=[dict(loglik=x[0],parameters=x[1],**x[2])for x in candidates],A_selected=ctx['case'],A_parameters=pars,A_fit_at_boundary=any((v==0 for v in (pars[0],pars[2]))),sides=[])
  for side,d in enumerate((da,db)):
   ix=(i*2+mode)*2+side;t,e,x=d;m=x.shape[1];l,z=eval_model(d,pars,True);buf+=struct.pack('>iii3d',ix,len(t),m,*pars)+np.column_stack([t,e,x]).astype('>f8').tobytes();ref+=struct.pack('>iid',ix,len(z),l)+z.astype('>f8').tobytes()
   h=len(z)//2;k=len(z)-h;F=float((z[:h]@z[:h]/h)/(z[h:]@z[h:]/k));sg=int(np.sum(z>0));sc=int(np.sum((z[1:]>0)!=(z[:-1]>0)));pval=dict(sign=float(stats.binomtest(sg,len(z),.5).pvalue),transitions=float(stats.binomtest(sc,len(z)-1,.5).pvalue),energy=float(min(1,2*min(stats.f.cdf(F,h,k),stats.f.sf(F,h,k)))))
   rr['sides'].append(dict(side='AB'[side],rows=len(t),coordinates=len(z),loglik=l,energy_ratio=F,energy_per_coordinate=float(z@z/len(z)),p_values=pval,model_check_rejected=any(v<=.025/18 for v in pval.values()) if side else None))
  rows.append(rr);print(i,mode,pars,rr['sides'][1]['energy_ratio'],rr['sides'][1]['model_check_rejected'],flush=True)
(P/'KOTLIN_INPUT.bin').write_bytes(buf);(P/'REFERENCE.bin').write_bytes(ref);(P/'RESULT.partial.json').write_text(json.dumps(dict(scope='DEVELOPMENTAL_RAW_PDCSAP_TELEMETRY_COVARIANCE_NOT_FAP',input_sha256=H(raw),kt_input_sha256=H(buf),reference_sha256=H(ref),models=rows,B_rejections=sum(q['sides'][1]['model_check_rejected'] for q in rows),FAP=None,FPP=None,NFPP=None,qualified_nulls=0,protected_access=False),indent=2,sort_keys=True)+'\n')
