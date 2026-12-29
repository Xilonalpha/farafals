from sample import *
import numpy as np,time
def trial(arg):
 i,n=arg
 tic=int(n.split('-')[2])
 try:
  f=root/n
  t,y,e=b.read(f,tic,3)
  rng=np.random.default_rng(116000+i)
  blocks=np.floor((t-t[0]+rng.uniform(0,.5))/.5).astype(int)
  y=y*rng.choice([-1,1],size=blocks.max()+1)[blocks]
  p,t0,h,d,s=b.scan(t,y,e)
  _,hits=b.evaluate(t,y,e,p,t0,h,d)
  return dict(tic=tic,sde=float(s),hits=hits,passes=bool(s>=3 and hits>=2 and 1e-6<d<1),group='cal' if i%2==0 else 'test')
 except Exception as ex:return dict(tic=tic,error=repr(ex))
if __name__=='__main__':
 with cf.ProcessPoolExecutor(4) as pool,open('null.jsonl','w') as out:
  for i in range(0,len(names),8):
   for j in range(240):
    if len(Path('results.jsonl').read_text().splitlines())>=i+8:break
    time.sleep(2)
   for r in pool.map(trial,enumerate(names[i:i+8],i)):print(json.dumps(r),file=out,flush=True)
