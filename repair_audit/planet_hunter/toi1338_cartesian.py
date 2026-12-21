import numpy as np
from scipy.integrate import solve_ivp
m=np.array([1.03784970719363567, .297388770751337850, .0000906017229632760055])
r=np.array([[.0195196590778876217,.000132648896371446897,.0222880532978689296],[-.0682335050435495666,-.000465900424342245798,-.0778747286204819755],[.368709659800795730,.00975628498103004414,.302645766911772141]])
v=np.array([[-.00766586168788931707,.0000545640776560390306,.00913006908476301365],[.0267578221143398472,-.000190441050119945319,-.0318697187907663951],[-.0161533175726252566,.0000631089229491667655,.0227034214206392367]])
# Gaussian astronomical units, AU, days and solar masses.
G=.01720209895**2
def ode(t,y):
 r,v=y.reshape(2,3,3)
 delta=r[None,:,:]-r[:,None,:]
 d2=(delta**2).sum(axis=-1);np.fill_diagonal(d2,np.inf)
 return np.concatenate([v,(G*delta*m[None,:,None]/d2[:,:,None]**1.5).sum(axis=1)]).ravel()
def event(t,y):
 r,v=y.reshape(2,3,3)
 return np.dot((r[2]-r[0])[:2],(v[2]-v[0])[:2])
event.direction=1
def run(rtol, step=.25):
 hits=[]
 sol=solve_ivp(ode,[186,4060],np.r_[r.ravel(),v.ravel()],rtol=rtol,atol=rtol*0.01,method='DOP853',max_step=step,events=event)
 for t,y in zip(sol.t_events[0],sol.y_events[0]):
  delta=y.reshape(2,3,3)[0,2]-y.reshape(2,3,3)[0,0]
  if t>3380 and delta[2]>0 and np.linalg.norm(delta[:2])<.0064:
   hits.append((t-2000,float(np.linalg.norm(delta[:2])),float(delta[2])))
 if not sol.success: raise RuntimeError(sol.message)
 return hits
def benchmark():
    events = run(1e-12)
    finer = run(3e-13, .125)
    if len(events) != len(finer) or len(events) != 8:
        raise ValueError("Transit classification changed with numerical convergence check")
    error_s = max(abs(a[0]-b[0])*86400 for a,b in zip(events,finer))
    print("Maximum step/tolerance convergence error (seconds):",error_s,flush=True)
    if error_s > 1:
        raise ValueError("Event times not converged")
    for t,b,z in events: print(f"BTJD={t:.10f} projected_AU={b:.9f} foreground_AU={z:.9f}",flush=True)
    return [events[i][0] for i in (1,2,7)]

if __name__=='__main__': benchmark()
