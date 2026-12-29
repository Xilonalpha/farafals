import sys,json,hashlib,concurrent.futures as cf
from pathlib import Path
import numpy as np
sys.path.insert(0,'../lot108')
import blind as b
def run(item):
 i,r,ppm=item
 f=Path('/tmp/t116')/r['file']
 assert hashlib.sha256(f.read_bytes()).hexdigest()==r['sha256']
 t,y,e=b.read(f,r['tic'],3)
 rng=np.random.default_rng(117000+i)
 P=rng.uniform(1.2,6)
 E=t[0]+rng.uniform(0,P)
 h=.055*P**(-2/3)
 mask=abs((t-E)/P-np.rint((t-E)/P))<h
 y=(1+y)*(1-mask*ppm/1e6)-1
 p,ep,half,d,s=b.scan(t,y,e)
 _,hits=b.evaluate(t,y,e,p,ep,half,d)
 ok=abs(p/P-1)<.01 and abs((ep-E)/P-round((ep-E)/P))<h and hits>=2 and 1e-6<d<1
 return dict(tic=r['tic'],ppm=ppm,P=P,E=float(E),p=float(p),epoch=float(ep),sde=float(s),hits=hits,old=bool(ok and s>=3),high=bool(ok and s>=4.0560455766475),original=r['passes'])
if __name__=='__main__':
 with cf.ProcessPoolExecutor(7) as pool,open('injected.jsonl','w') as first,open('paired.jsonl','w') as rest:
  depths=[500,1500,5000,10000]
  jobs=((i,r,d) for i,r in enumerate(map(json.loads,open('../lot116/results.jsonl'))) for d in depths)
  for j,x in enumerate(pool.map(run,jobs)):
   print(json.dumps(x),file=first if j%4==(j//4)%4 else rest,flush=True)
