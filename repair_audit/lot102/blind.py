"""Independent NumPy comparison of peak scores, before epoch vetting."""
import numpy as np, math,struct
from pathlib import Path
for name in ['sample','sector3']:
 b=(Path(__file__).resolve().parents[1]/f'lot101/{name}.fits').read_bytes()
 off=b.index(b'NAXIS2  =')+10
 n=int(b[off:off+20])
 r=np.array([(t,f,e) for t,f,e,q in struct.iter_unpack('>d24xffi56x',b[20160:20160+100*n]) if q==0 and math.isfinite(f) and math.isfinite(t)])
 stride=math.ceil(len(r)/3600)
 groups=[]
 for segment in np.split(r,np.flatnonzero(np.diff(r[:,0])>.25)+1):
  for i in range(0,len(segment),stride):
   a=segment[i:i+stride]
   groups.append((a[:,0].mean(),a[:,1].mean(),np.linalg.norm(a[:,2])/len(a)))
 t,f,e=np.array(groups).T
 med=np.array([np.median(f[abs(t-x)<=.5]) for x in t])
 y=f/med-1
 w=(med/e)**2
 assert np.isfinite(w).all() and y.min()>=-1 and y.max()<=.25
 w/=w.sum()
 y-=w@y
 t=t-t[0]
 hi=min(30,.9*t[-1])
 periods=np.geomspace(hi,.5,min(4096,math.ceil(math.log(hi/.5)*t[-1]/.025)+1))
 scores=[]
 for p in periods:
  idx=((t/p%1)*256).astype(int)
  def boxes(values):
   v=np.bincount(idx,weights=values,minlength=256)
   s=np.cumsum(np.r_[0,v,v[:24]])
   return np.lib.stride_tricks.sliding_window_view(s[1:],25)-s[:256,None]
  a=boxes(w*y)
  z=boxes(w)
  num=boxes(None)
  valid=(num>=4)&(num<len(t)-4)&(z>1e-6)&(z<1-1e-6)&(a<0)
  scores.append(np.max(-a[valid]/np.sqrt(z[valid]*(1-z[valid]))))
 print(name,len(periods),periods[np.argmax(scores)],(max(scores)-np.mean(scores))/np.std(scores))
 if name=='sector3':
  assert abs(periods[np.argmax(scores)]-16.05058534)<.05
