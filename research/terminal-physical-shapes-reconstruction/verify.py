"""Reproduce actual A-frozen held-out physical shape fits with independent numerical quadrature and LDL/QR."""
import ast,hashlib,struct,json,pathlib,numpy as np,math
from scipy.special import roots_legendre
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb'
pos=4;data={}
for _ in range(2):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;data[di,side.decode()]=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float).T;pos+=3*n*8
pin=(R/'audit_grouped_b_covariance.py').read_bytes();assert H(pin)=='f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd'
fs=[n for n in ast.parse(pin).body if isinstance(n,ast.FunctionDef)and n.name in {'factor_ldl','whiten'}];assert len(fs)==2;exec(compile(ast.Module(body=fs,type_ignores=[]),'exact_prior_ldl_whiten','exec'),globals())
nodes,weights=roots_legendre(128);theta=nodes*np.pi/2
def occultation(z,k,u1,u2):
 out=np.zeros_like(z);m=z<1+k
 if not np.any(m):return out
 z0=z[m]
 if u1==u2==0:
  full=z0<=1-k;ust=np.ones_like(z0);d=z0[~full]
  u=(d*d+k*k-1)/(2*d*k);v=(d*d+1-k*k)/(2*d)
  rad=(-d+k+1)*(d+k-1)*(d-k+1)*(d+k+1)
  ust[~full]=(k*k*np.arccos(np.clip(u,-1,1))+np.arccos(np.clip(v,-1,1))-.5*np.sqrt(np.maximum(rad,0)))/(np.pi*k*k)
  out[m]=np.clip(ust,0,1);return out
 # Radial intensity integral; full inner annulus evaluated analytically,
 # partial annuli using independent SciPy 128-node integration.
 full=np.clip(k-z0,0,1);r2=full*full
 total=(1-u1-u2)*r2+2*(u1+2*u2)*(1-(1-r2)**1.5)/3-u2*r2*(2-r2)/2
 lo=np.minimum(abs(z0-k),1);hi=np.minimum(z0+k,1);valid=(hi>lo)&(z0>0)
 d=z0[valid,None];half=(hi[valid,None]-lo[valid,None])/2;cen=(hi[valid,None]+lo[valid,None])/2
 rr=cen+half*np.sin(theta);mu=np.sqrt(np.maximum(0,1-rr*rr));inten=1-u1*(1-mu)-u2*(1-mu)**2
 alpha=np.arccos(np.clip((rr*rr+d*d-k*k)/(2*rr*d),-1,1))
 partial=np.sum(weights*alpha*rr*inten*half*np.cos(theta)*np.pi/2,axis=1)
 total[valid]+=2*partial/np.pi
 out[m]=np.maximum(total/((1-u1/3-u2/6)*k*k),0);return out
def profile(t,p,ep,h,shape):
 k=shape['radiusRatioAssumed'];b=shape['impactAssumed'];u1=shape['u1Assumed'];u2=shape['u2Assumed'];ar=np.sqrt(b*b+((1+k)**2-b*b)/np.sin(np.pi*h/24/p)**2)
 assert abs(ar-shape['aOverRConditional'])<1e-12
 result=np.zeros_like(t)
 for j in range(11):
  dt=t+120/86400*(j/10-.5)-ep;phase=dt-np.rint(dt/p)*p;ang=2*np.pi*phase/p
  z=np.hypot(ar*np.sin(ang),b*np.cos(ang));z=np.where(abs(phase)<p/4,z,10.)
  result+=occultation(z,k,u1,u2)/11
 return result
def independent_fit(t,y,err,p1,p2,noise):
 amp,tau,jitter=noise;U=np.full(len(t),amp);D=err*err+jitter*jitter+amp*amp;phi=np.exp(-np.diff(t)/tau);dd,w=factor_ldl(U,U,D,phi)
 X=np.column_stack([np.ones(len(t)),t-t[0],-p1,-p2,y]);Z=whiten(X,U,dd,w,phi)
 Q,R=np.linalg.qr(Z[:,:4],mode='reduced');beta=np.linalg.solve(R,Q.T@Z[:,4]);ri=np.linalg.inv(R);C=ri@ri.T
 return np.array([beta[2],beta[3],np.sqrt(C[2,2]),np.sqrt(C[3,3]),np.sqrt(C[2,2]+C[3,3]-2*C[2,3])])*1e6
ref=json.loads((P/'LOCAL_EXPECTED.json').read_text());kt=(P/'KOTLIN.tsv').read_bytes();lines=[l.decode().split('\t')for l in kt.splitlines()];assert len(lines)==18
count=0;counts=0;maxerr=0;results=[]
for c in ref['cases']:
 i=c['index'];t,y,err=data[c['dataset'],'B'];p,e,h=c['clock'];cycles=np.floor((t-e)/p+.5).astype(np.int64)
 cs=[]
 for s,expected in zip(c['shapes'],c['expected'],strict=True):
  name=s['name'];sl=next(l for l in lines if l[:3]==[str(i),'SHAPE',name])
  for x,k in zip(sl[3:],['radiusRatioAssumed','impactAssumed','u1Assumed','u2Assumed','aOverRConditional'],strict=True):assert float(x)==s[k];count+=1
  primary=profile(t,p,e,h,s);secondary=profile(t,p,e+c['shift']*p,h,s)
  for kind,first,second in [('primarySecondary',primary,secondary),('evenOdd',primary*(cycles%2==0),primary*(cycles%2!=0))]:
   q=expected[kind];l=next(l for l in lines if l[:4]==[str(i),'FIT',name,kind]);r=np.array([float(x)for x in l[4:9]])
   old=np.array([q[k]for k in ('firstDepthPpm','secondDepthPpm','firstConditionalErrorPpm','secondConditionalErrorPpm','differenceConditionalErrorPpm')])
   assert np.array_equal(r,old),(i,name,kind,r,old);count+=5;assert int(l[9])==q['rows']==len(t);counts+=1
   values=independent_fit(t,y,err,first,second,c['noise']);error=float(np.max(abs(values-r)));maxerr=max(maxerr,error);assert error<1e-4,(i,name,kind,error)
   cs.append(dict(shape=name,kind=kind,first_depth_ppm=r[0],second_depth_ppm=r[1],first_score=r[0]/r[2],difference_score=(r[0]-r[1])/r[4],max_independent_error_ppm=error))
 results.append(dict(clock_index=i,rows=len(t),fits=cs))
print(json.dumps(dict(scope='ACTUAL_FIXED_A_CONDITIONAL_GEOMETRY_REPLAY_NOT_CALIBRATION',archived_occurrences=9,physical_fits=12,exact_binary64=count,exact_counts=counts,max_independent_error_ppm=maxerr,cases=results,protected_access=False,calibrationEligible=False,FAP=None),indent=2,sort_keys=True))
