from blind import *
tic=167549764
r=next(x for x in json.loads((base/'blind.json').read_text()) if x['tic']==tic)
for path in sorted(base.glob('*167549764*.fits')):
 sector=int(path.name.split('-')[1][1:])
 t,y,e=read(path,tic,sector)
 p,t0,h,d,sde=scan(t,y,e)
 ph=((t-t0)/p+.5)%1-.5
 curve=np.array([np.median(y[abs((ph-i/20+.5)%1-.5)<.025]) for i in range(20)])
 def fit(k):
  x=np.array([np.ones(len(t))]+[f(ph*2*np.pi*j) for j in range(1,k+1) for f in [np.sin,np.cos]]).T
  return 1-np.var(y-x@np.linalg.lstsq(x,y,rcond=None)[0])/np.var(y)
 box=1-np.var(y+(abs(ph)<h)*d)/np.var(y)
 print(sector,round(float(p),7),round(float(sde),3),round(float(box),3),round(float(fit(1)),3),round(float(fit(2)),3),np.round(curve*1000,1).tolist(),flush=True)
