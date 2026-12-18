"""Independent NumPy comparison of peak scores, before epoch vetting."""
import numpy as np, math,struct
from pathlib import Path
import json
base=Path(__file__).resolve().parent
def read(path,tic,sector):
 b=path.read_bytes()
 def field(k):
  i=b.index(k.ljust(8).encode()+b'= ')
  return int(b[i+10:i+30])
 assert field('TICID')==tic and field('SECTOR')==sector and field('NAXIS1')==100
 assert b.index(b'XTENSION')==5760 and b.index(b'END     ',5760)//2880==6
 for start,end in [(0,5760),(5760,20160+math.ceil(field('NAXIS2')*100/2880)*2880)]:
  assert sum(x for x, in struct.iter_unpack('>I',b[start:end]))%4294967295==0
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
 keep=(y>=-1)&(y<=.25)&(med>0)
 return t[keep],y[keep],(e/med)[keep]
def scan(t,y,err):
 w=err**-2
 assert np.isfinite(w).all() and y.min()>=-1 and y.max()<=.25
 w/=w.sum()
 original=y.copy()
 y=y-w@y
 origin=t[0]
 t=t-t[0]
 hi=min(30,.9*t[-1])
 periods=np.geomspace(hi,.5,min(4096,math.ceil(math.log(hi/.5)*t[-1]/.025)+1))
 scores=[]
 best=0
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

  if scores[-1]>best:
   best=scores[-1]
   i,j=np.unravel_index(np.argmax(np.where(valid,-a/np.sqrt(np.maximum(z*(1-z),1e-20)),0)),a.shape)
   period=p
   mid=((i+(j+1)/2)/256)%1
   half=(j+1)/512
   depth=-a[i,j]/(z[i,j]*(1-z[i,j]-a[i,j]))
 sde=(best-np.mean(scores))/np.std(scores)
 return period,origin+mid*period,half,depth,sde
def evaluate(t,flux,err,period,epoch,half,depth):
 cycles=(t-epoch)/period
 orbit=np.floor(cycles+.5)
 inside=(cycles-orbit>=-half)&(cycles-orbit<half)
 outside=flux[~inside]
 upper=lambda a:np.sort(a)[len(a)//2]
 level=upper(outside)
 noise=1.4826*upper(abs(outside-level))
 drops=level-flux
 hits=drops>=np.maximum(2*err,.25*depth*(1+level))
 residual=np.clip(flux-level,-4*noise,4*noise)
 pair=(~inside[1:])&(~inside[:-1])&(np.diff(t)<=2*np.median(np.diff(t)))
 a,b=residual[:-1][pair],residual[1:][pair]
 rho=max(0,min(1,2*(a@b)/(a@a+b@b))) if len(a)>=20 and a@a+b@b>0 else 0
 old=new=0
 for k in np.unique(orbit[inside]):
  mask=inside&(orbit==k)
  if hits[mask].sum()<2:continue
  old+=1
  m=mask.sum()
  inflation=1+2*sum((1-j/m)*rho**j for j in range(1,m))
  if drops[mask].sum()>=3*math.sqrt(inflation)*np.linalg.norm(np.maximum(err[mask],noise)):new+=1
 return sum((inside&(orbit==k)).sum()>=2 for k in np.unique(orbit[inside])), new
def run(n):
 path=base/n
 tic=int(n.split('-')[2])
 t,y,e=read(path,tic,3)
 p,t0,h,depth,sde=scan(t,y,e)
 cov,hits=evaluate(t,y,e,p,t0,h,depth)
 _,control=evaluate(t,y,e,p,t0+p/4,h,depth)
 return dict(tic=tic,trial_days=float(p),epoch=float(t0),half=float(h),depth=float(depth),sde=float(sde),covered=int(cov),supported=hits,control=control,passes=bool(sde>=3 and hits>=2 and 1e-6<depth<1))
if __name__=='__main__':
 import concurrent.futures
 names=json.loads((base/'selection.json').read_text())['names']
 assert len(set(names))==16
 with concurrent.futures.ProcessPoolExecutor(3) as pool:
  results=list(pool.map(run,names))
 print(json.dumps(results,indent=2))
