import sys
sys.path.insert(0,'../lot122')
from calibrate import *
def process123(r):
 f=root/r['file']
 get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+f.name,f)
 assert sha(f.read_bytes())==r['sha']
 t,y,e=b.read(f,r['tic'],r['sector'])
 P=r['period'];E=r['epoch'];phase=(t-E)/P
 u=abs(phase-np.rint(phase))/(.055*P**(-2/3))
 z=dict(tic=r['tic'],sector=r['sector'])
 for ppm in (500,1500,5000):
  profile=np.clip((1-u)/.2,0,1)
  z[str(ppm)]=trial(t,(1+y)*(1-ppm*1e-6*profile)-1,e,P,E)
 return z
if __name__=='__main__':
 with cf.ProcessPoolExecutor(8) as pool,open('results.jsonl','w') as out:
  for x in pool.map(process123,map(json.loads,open('../lot122/results.jsonl'))):print(json.dumps(x),file=out,flush=True)
