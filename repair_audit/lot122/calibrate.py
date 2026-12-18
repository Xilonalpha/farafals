import sys,gzip
sys.path.insert(0,'../lot118')
from survey import *
def select():
 skip=used|{int(n.split('-')[2]) for n in json.load(open('../lot118/names.json'))}
 best={}
 for f in sorted(Path('../../app/src/main/resources/tess120').glob('*.gz')):
  for n in gzip.open(f,'rt'):
   n=n.strip();tic=int(n.split('-')[2]);s=int(n.split('-')[1][1:])
   if tic not in skip:
    rank=sha(('122/'+n).encode())
    if s not in best or rank<best[s][0]:best[s]=(rank,n)
 names=[best[s][1] for s in range(1,101)]
 assert len(set(int(n.split('-')[2]) for n in names))==100
 return names
def trial(t,y,e,P=None,E=None):
 p,ep,h,d,s=b.scan(t,y,e)
 assert h<.0625
 windows=[list(map(int,b.evaluate(t,y,e,p,ep+k*p/8,h,d))) for k in range(8)]
 ok=s>=3 and windows[0][1]>=2 and 1e-6<d<1
 recovered=bool(ok and abs(p/P-1)<.01 and abs((ep-E)/P-round((ep-E)/P))<.055*P**(-2/3)) if P else None
 return dict(p=float(p),ep=float(ep),sde=float(s),hits=windows,passes=bool(ok),recovered=recovered)
def process(n):
 tic=int(n.split('-')[2]);i=int(n.split('-')[1][1:])
 f=root/n;r=dict(file=n,tic=tic,sector=i)
 try:
  get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n,f)
  r['sha']=sha(f.read_bytes())
  t,y,e=b.read(f,tic,i)
  rng=np.random.default_rng(122000+tic)
  blocks=np.floor((t-t[0]+rng.uniform(0,.5))/.5).astype(int)
  z=y*rng.choice([-1,1],size=blocks.max()+1)[blocks]
  keep=(z>=-1)&(z<=.25)
  r['removed']=int(sum(~keep))
  P=rng.uniform(1.2,6);E=t[0]+rng.uniform(0,P)
  r['period']=P;r['epoch']=float(E)
  phase=(t-E)/P
  mask=abs(phase-np.rint(phase))<.055*P**(-2/3)
  r['null']=trial(t[keep],z[keep],e[keep])
  r['injected']=trial(t,(1+y)*(1-.0015*mask)-1,e,P,E)
 except Exception as ex:r['error']=repr(ex)
 return r
if __name__=='__main__':
 names=select()
 Path('names.json').write_text(json.dumps(names,indent=1))
 path=Path('results.jsonl')
 done={x['file']:x for x in map(json.loads,path.read_text().splitlines()) if 'error' not in x} if path.exists() else {}
 with cf.ProcessPoolExecutor(9) as pool,path.open('w') as out:
  for x in done.values():print(json.dumps(x),file=out,flush=True)
  for x in pool.map(process,[n for n in names if n not in done]):print(json.dumps(x),file=out,flush=True)
