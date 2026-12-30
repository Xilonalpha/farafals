import ast,hashlib,json,pathlib,struct,math,sys
import numpy as np
from scipy import stats,linalg
from scipy.linalg.lapack import dormqr
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prefix='SEGMENT_' if len(sys.argv)>1 and sys.argv[1]=='--segment' else '';r=json.loads((P/(prefix+'RECEIPT.json')).read_bytes());raw=(P/(prefix+'INPUT.bin')).read_bytes();assert H(raw)==r['input_sha256'];kt=(P/(prefix+'KOTLIN.bin')).read_bytes()
pin=(R/'audit_grouped_b_covariance.py').read_bytes();assert H(pin)==r['pins']['audit_grouped_b_covariance.py'];fs=[n for n in ast.parse(pin).body if isinstance(n,ast.FunctionDef)and n.name in {'factor_ldl','whiten'}];assert len(fs)==2;exec(compile(ast.Module(body=fs,type_ignores=[]),'exact_prior_ldl_whiten','exec'),globals())
pos=kp=0;n,=struct.unpack_from('>i',raw,pos);pos+=4;nk,=struct.unpack_from('>i',kt,kp);kp+=4;assert n==nk==len(r['cases'])==(10 if prefix else 5)
def orth(q,tau,v,transpose):
 v=np.array(v.reshape(-1,1),order='F');kw=dict(side='L',trans='T' if transpose else 'N',a=q,tau=tau,c=v)
 _,w,info=dormqr(**kw,lwork=-1);assert info==0
 z,_,info=dormqr(**kw,lwork=int(w[0]));assert info==0;return z[:,0]
def unwhiten(z,U,d,w,phi):
 out=np.empty_like(z);s=0.
 for i in range(len(d)):
  v=z[i]*math.sqrt(d[i]);out[i]=v+U[i]*s
  if i<len(phi):s=phi[i]*(s+w[i]*v)
 return out
allcases=[];maxerr=0.;limits=.025/(3*n)
for meta in r['cases']:
 ix,n,amp,tau,jitter=struct.unpack_from('>iiddd',raw,pos);pos+=32;assert ix==meta['case'] and n==meta['rows']
 t,y,err=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float).T;pos+=24*n
 j,m=struct.unpack_from('>ii',kt,kp);kp+=8;assert j==ix and m==n-2
 kord=np.frombuffer(kt,'>f8',count=m,offset=kp).astype(float);kp+=8*m
 u=np.full(n,amp);d,w=factor_ldl(u,u,err**2+jitter*jitter+amp*amp,np.exp(-np.diff(t)/tau));phi=np.exp(-np.diff(t)/tau)
 x=np.column_stack([np.ones(n),(t-t[0])/(t[-1]-t[0]),y-y[0]]);z=whiten(x,u,d,w,phi)
 (q,tauq),rr=linalg.qr(z[:,:2],mode='raw')
 o=orth(q,tauq,z[:,2],True);res=o[2:];delta=float(np.max(abs(res-kord)));assert delta<1e-8;maxerr=max(maxerr,delta)
 assert np.all(res!=0);qpos=int(np.sum(res>0));qflip=int(np.sum((res[1:]>0)!=(res[:-1]>0)));h=len(res)//2;b=len(res)-h
 F=float((res[:h]@res[:h]/h)/(res[h:]@res[h:]/b))
 pvals={'sign_count':float(stats.binomtest(qpos,len(res),.5).pvalue),'sign_transition':float(stats.binomtest(qflip,len(res)-1,.5).pvalue),'half_energy_ratio':float(min(1.,2*min(stats.f.cdf(F,h,b),stats.f.sf(F,h,b))))}
 # No simulation p-values are used as detection significance. Conditional rotation invariants only.
 rng=np.random.default_rng(231226+ix);norm=float(np.linalg.norm(res));normerr=0.;fiterr=0.;roundtrip=0.;invwherr=0.
 for rep in range(16):
  g=rng.normal(size=len(res));v=np.r_[o[:2],g*(norm/np.linalg.norm(g))]
  zr=orth(q,tauq,v,False);back=orth(q,tauq,zr,True);fiterr=max(fiterr,float(np.max(abs(back[:2]-o[:2]))));normerr=max(normerr,abs(float(np.linalg.norm(back[2:]))-norm))
  yr=unwhiten(zr,u,d,w,phi);rrr=whiten(yr[:,None],u,d,w,phi)[:,0];invwherr=max(invwherr,float(np.max(abs(rrr-zr))));roundtrip=max(roundtrip,float(np.max(abs(back-v))))
 assert max(fiterr,normerr,roundtrip,invwherr)<1e-8
 allcases.append(dict(**meta,coordinates=m,positive=qpos,adjacent_sign_changes=qflip,energy_ratio=F,skew=float(stats.skew(res)),excess_kurtosis=float(stats.kurtosis(res)),model_check_p_values=pvals,conditional_model_rejected=any(v<=limits for v in pvals.values()),rotation_count=16,max_rotation_norm_error=normerr,max_nuisance_coordinate_error=fiterr,max_rotation_roundtrip_error=roundtrip,max_whitening_roundtrip_error=invwherr,Kotlin_independent_max_abs_error=delta))
assert pos==len(raw) and kp==len(kt)
print(json.dumps(dict(scope='CONDITIONAL_A_FIXED_GAUSSIAN_MODEL_FEASIBILITY_NOT_FAP',input_sha256=H(raw),Kotlin_sha256=H(kt),cases=allcases,total_coordinates=sum(x['coordinates']for x in allcases),case_rejections=sum(x['conditional_model_rejected']for x in allcases),conditional_tests=3*n,model_check_Bonferroni=limits,max_Kotlin_independent_error=maxerr,qualified_nulls=0,FAP=None,FPP=None,NFPP=None,protected_access=False),indent=2,sort_keys=True))
