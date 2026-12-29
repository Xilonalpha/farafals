"""A-only joint nuisance fit + fixed-B covariance diagnostic.
No B nuisance/timing/noise fit, no threshold change, no FAP.
Original Kotlin solver coefficients and inverse normal covariance independently verified."""
import hashlib,json,math,struct,sys
from pathlib import Path
import numpy as np
from physical import sector
D=Path(__file__).parent; OLD=D.parent/"nuisance"
H=lambda x:hashlib.sha256(x).hexdigest()
raw=(D/"PLAN.json").read_bytes()
assert H(raw)=="42625f103627442cd255ff1ad6ecec59bc848837f3cb85777ad154cfc5a53521"
p=json.loads(raw);assert p["no_B_fit"] and not p["calibrationEligible"]
for name,h in p["source_sha256"].items():assert H((OLD/name).read_bytes())==h
def read(n):
    b=(OLD/(n+'.bin')).read_bytes();assert H(b)==p["data"][n]["sha256"]
    q=struct.unpack('>i',b[:4])[0];a=np.frombuffer(b,dtype='>f8',offset=4).reshape(q,3).astype(float)
    assert q==p["data"][n]["rows"] and np.all(np.diff(a[:,0])>0) and np.isfinite(a).all() and (a[:,2]>0).all()
    return a.T
templates=[p["primary"]]+[q["template"] for q in p["nuisance"]]
exp=120/86400
def profile(t,box):
    P,E,d=box;x=(t-E)-np.rint((t-E)/P)*P;left=x-exp/2;right=x+exp/2;r=.15*d;outer=d/2;inner=outer-r
    def inte(z):
        out=np.zeros_like(z);m=(z>=-outer)&(z<-inner);out[m]=(z[m]+outer)**2/(2*r);m=(z>=-inner)&(z<=inner);out[m]=r/2+z[m]+inner;m=(z>inner)&(z<outer);out[m]=d-r-(outer-z[m])**2/(2*r);out[z>=outer]=d-r
        return out
    return np.clip((inte(right)-inte(left))/exp,0,1)
def white(t,s,X,amp,tau):
    v=amp*amp;state=np.zeros(X.shape[1]);Z=np.empty_like(X)
    for i in range(len(t)):
        if i:
            dt=t[i]-t[i-1];decay=math.exp(-dt/tau);state*=decay;v=decay*decay*v+amp*amp*(-math.expm1(-2*dt/tau))
        total=v+s[i]**2;innovation=X[i]-state;Z[i]=innovation/math.sqrt(total);state+=v/total*innovation;v*=s[i]**2/total
    return Z
def owvar(t,s,w,amp,tau):
    q=w*w;out=float(np.dot(q,s*s+amp*amp));running=0.
    for i in range(1,len(t)):
        running=(running+w[i-1])*math.exp(-(t[i]-t[i-1])/tau)
        out+=2*amp*amp*w[i]*running
    return out
def a_fit(A,model):
    t,y,s=A;amp,tau=model
    X=np.column_stack([np.ones(len(t)),t-t[0]]+[-profile(t,k) for k in templates])
    # K_AB consists of a single outer product u_A v_B^T in stationary OU,
    # because every A timestamp precedes B. u includes amp².
    u=amp*amp*np.exp(-(t[-1]-t)/tau)
    Z=white(t,s,np.column_stack([X,y,u]),amp,tau);W=Z[:,:5]
    beta=np.linalg.lstsq(W,Z[:,5],rcond=None)[0];cov=np.linalg.inv(W.T@W)
    cross=cov@(W.T@Z[:,6])
    return beta,cov,cross,np.linalg.cond(W)
# Independent direct-dense verification of the covariance identities, no astronomical observations.
rng=np.random.default_rng(20261228);t=np.cumsum(rng.uniform(.01,.3,18));s=rng.uniform(.0002,.001,18)
amp=.0007;tau=.08;X=np.column_stack([np.ones(10),t[:10]-t[0],rng.normal(size=(10,3))]);U=np.exp(-(t[9]-t[:10])/tau)*amp*amp;V=np.exp(-(t[10:]-t[9])/tau)
C=amp*amp*np.exp(-np.abs(t[:,None]-t[None,:])/tau)+np.diag(s*s)
Caa,Cbb,Cab=C[:10,:10],C[10:,10:],C[:10,10:]
W=white(t[:10],s[:10],np.column_stack([X,U]),amp,tau);cv=np.linalg.inv(W[:,:5].T@W[:,:5]);cross=cv@(W[:,:5].T@W[:,5])
direct=np.linalg.inv(X.T@np.linalg.solve(Caa,X))
assert np.allclose(cv,direct,rtol=1e-10,atol=1e-13)
assert np.allclose(Cab,U[:,None]*V[None,:],rtol=1e-12,atol=1e-24)
directcross=direct@X.T@np.linalg.solve(Caa,Cab)
assert np.allclose(directcross,cross[:,None]*V[None,:],rtol=1e-10,atol=1e-24)
w=rng.normal(size=8);h=rng.normal(size=(8,2));x=h.T@w
var=owvar(t[10:],s[10:],w,amp,tau)+x@cv[3:,3:]@x+2*(x@cross[3:])*(w@V)
Cpred=Cbb+h@direct[3:,3:]@h.T+h@directcross[3:,:]+directcross[3:,:].T@h.T
assert np.isclose(var,w@Cpred@w,rtol=1e-10,atol=1e-20)
# A-only computations closed and checked BEFORE B is opened.
A=read("A");K=json.loads((D/"FIT_A_JOINT.json").read_bytes());assert len(K)==len(p["models"])==3
fits=[]
for i,model in enumerate(p["models"]):
    b,c,x,cn=a_fit(A,model);k=K[i]
    assert k["noise_index"]==i and k["rows"]==len(A[0])
    kb=np.array(k["coefficients"]);kc=np.array(k["covariance_columns"]).T
    assert np.allclose(b,kb,rtol=2e-8,atol=1e-12) and np.allclose(c,kc,rtol=2e-8,atol=1e-15)
    assert np.allclose(kc,kc.T,rtol=1e-10,atol=1e-18) and np.linalg.eigvalsh(kc).min()>0
    fits.append(dict(model=model,coeff=kb.tolist(),covariance=kc.tolist(),cross_beta_u=x.tolist(),condition_number=float(cn),max_coeff_difference=float(abs(b-kb).max()),max_covariance_difference=float(abs(c-kc).max())))
seal=D/"A_CHECKED.json"
assert not seal.exists();seal.write_text(json.dumps(fits,sort_keys=True,indent=2,allow_nan=False)+"\n")
sealed_sha=H(seal.read_bytes())
B=read("B");t,y,s=B;assert t[0]>A[0][-1]
prim=p["primary"];box=dict(periodDays=prim[0],epochBtjd=prim[1],durationHours=24*prim[2],depthPpm=3132.360857521215)
ph=p["phase_order"];orig=[sector(B,box,f) for f in ph];assert orig==[(7,7),(8,0),(6,0),(8,1)]
HB=np.column_stack([profile(t,v) for v in templates[1:]])
# Fixed phase event and common-outside weights are functions only of timestamps,
# reported errors and the original frozen A ephemeris, never of B flux.
events=[];mask_union=np.zeros(len(t),dtype=bool)
for phase in ph:
    u=(t-(prim[1]+phase*prim[0]))/prim[0];cy=np.floor(u+.5);half=prim[2]/(2*prim[0])
    inside=(u-cy>=-half)&(u-cy<half);mask_union|=inside
    for j in np.unique(cy[inside]):
        sel=inside&(cy==j)
        if sel.sum()>=2:events.append((phase,int(j),sel))
assert len(events)==sum(a for a,_ in orig)
outside=~mask_union;weight=1/s**2
base=np.where(outside,weight,0.);base/=base.sum()
C=[]
for phase,j,sel in events:
    iw=np.where(sel,weight,0.);iw/=iw.sum();w=base-iw
    assert abs(w.sum())<1e-12
    C.append((phase,j,sel,w))
out=[]
for k,fit in enumerate(fits):
    amp,tau=fit["model"];b=np.array(fit["coeff"]);cv=np.array(fit["covariance"]);x=np.array(fit["cross_beta_u"])
    corrected=y+HB@b[3:]
    counts=[sector((t,corrected,s),box,f) for f in ph]
    v=np.exp(-(t-A[0][-1])/tau);rr=[]
    for phase,j,sel,w in C:
        h=HB.T@w
        vb=owvar(t,s,w,amp,tau);vn=float(h@cv[3:,3:]@h);vx=float(2*(h@x[3:])*(w@v));vt=vb+vn+vx
        assert vb>0 and vn>=-1e-24 and vt>0 and math.isfinite(vt)
        rr.append(dict(phase=phase,cycle=j,center_btjd=float(prim[1]+prim[0]*(phase+j)),rows=int(sel.sum()),raw_contrast_ppm=float(w@y)*1e6,corrected_contrast_ppm=float(w@corrected)*1e6,conditional_noise_sigma_ppm=math.sqrt(vb)*1e6,nuisance_parameter_sigma_ppm=math.sqrt(max(0,vn))*1e6,cross_covariance_ppm2=vx*1e12,conditional_total_sigma_ppm=math.sqrt(vt)*1e6,conditional_sigma_ratio=math.sqrt(vt/vb)))
    out.append(dict(model=fit["model"],A_primary_depth_ppm=b[2]*1e6,A_nuisance_depth_ppm=(b[3:]*1e6).tolist(),nuisance_covariance_ppm2=(cv[3:,3:]*1e12).tolist(),nuisance_correlation=float(cv[3,4]/np.sqrt(cv[3,3]*cv[4,4])),B_phase_counts=counts,max_sigma_ratio=max(q["conditional_sigma_ratio"] for q in rr),max_abs_cross_covariance_ppm2=max(abs(q["cross_covariance_ppm2"]) for q in rr),all_fixed_event_contrasts=rr))
result=dict(scope=p["scope"],plan_sha256=H(raw),A_checked_sha256=sealed_sha,Kotlin_A_sha256=H((D/"FIT_A_JOINT.json").read_bytes()),A_rows=len(A[0]),B_rows=len(t),A_B_gap_days=float(t[0]-A[0][-1]),A_fit_checks= [{"condition_number":x["condition_number"],"max_coeff_difference":x["max_coeff_difference"],"max_covariance_difference":x["max_covariance_difference"]} for x in fits],dense_synthetic_covariance_identity_verified=True,phase_order=ph,original_B_counts=orig,models=out,production_decision="B_CONTROL_ALERT_UNCHANGED",FAP=None,calibrationEligible=False)
(D/"RESULT.json").write_text(json.dumps(result,indent=2,sort_keys=True,allow_nan=False)+"\n")
print(json.dumps({k:v for k,v in result.items() if k!="models"},indent=2))
for m in out:print(m["model"],m["A_nuisance_depth_ppm"],m["B_phase_counts"],m["max_sigma_ratio"],m["max_abs_cross_covariance_ppm2"])
