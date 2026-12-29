from injections import *
def sector(f):
 i=int(f.name.split('-')[1][1:])
 t,y,e=b.read(f,260352702,i)
 p,ep,h,d,s=b.scan(t,y,e)
 cycles=(t-ep)/p
 z=abs(cycles-np.rint(cycles))<h
 box=1-np.var(y+d*z)/np.var(y)
 def harmonic(k):
  w=cycles*2*np.pi*k
  m=np.column_stack([np.ones(len(w)),np.sin(w),np.cos(w)])
  return 1-np.var(y-m@np.linalg.lstsq(m,y,rcond=None)[0])/np.var(y)
 return dict(sector=i,period=p,sde=s,box=box,wave=max(harmonic(1),harmonic(2)),supported=b.evaluate(t,y,e,p,ep,h,d)[1])
with cf.ProcessPoolExecutor(3) as pool:
 print(json.dumps(list(pool.map(sector,sorted(Path('/tmp/t116').glob('*-0000000260352702-*.fits')))),indent=1,default=float))
