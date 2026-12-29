import re,sys,json,subprocess,hashlib,concurrent.futures as cf
from pathlib import Path
import numpy as np
sys.path.insert(0,'../lot108')
import blind as b
root=Path('/tmp/t118');root.mkdir(exist_ok=True)
sha=lambda x:hashlib.sha256(x).hexdigest()
used={int(n.split('-')[2]) for n in json.load(open('../lot108/selection.json'))['names']+json.load(open('../lot116/targets.json'))[1]}|{25155310,388104525,100100827,150428135}
def get(url,path):
 if not path.exists():
  tmp=path.with_suffix('.part')
  subprocess.run(['curl','-fsSL','--max-time','40','--retry','2',url,'-o',tmp],check=True)
  tmp.rename(path)
def select():
 lists=[]
 for i in [1,2,4,29,30,31]:
  path=Path('/tmp/t116')/f's{i}'
  path.parent.mkdir(exist_ok=True)
  get(f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{i}_lc.sh',path)
  names=sorted(set(re.findall(r'tess\d+-s\d+-\d+-\d+-s_lc.fits',path.read_text())),key=lambda n:sha(('118/'+n).encode()))
  a=[]
  for n in names:
   tic=int(n.split('-')[2])
   if tic not in used:used.add(tic);a.append(n)
   if len(a)==16:break
  assert len(a)==16
  lists.append(a)
 return [n for row in zip(*lists) for n in row]
def measure(t,y,e,P=None,E=None):
 p,ep,h,d,s=b.scan(t,y,e)
 _,hits=b.evaluate(t,y,e,p,ep,h,d)
 ok=hits>=2 and 1e-6<d<1
 if P:ok=ok and abs(p/P-1)<.01 and abs((ep-E)/P-round((ep-E)/P))<.055*P**(-2/3)
 return [float(p),float(s),int(hits),bool(ok and s>=3),bool(ok and s>=4.0560455766475)]
def run(n):
 tic=int(n.split('-')[2]);i=int(n.split('-')[1][1:])
 f=root/n;r=dict(file=n,tic=tic,sector=i)
 try:
  get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n,f)
  r['sha']=sha(f.read_bytes())
  t,y,e=b.read(f,tic,i)
  r['real']=measure(t,y,e)
  rng=np.random.default_rng(118000+tic)
  blocks=np.floor((t-t[0]+rng.uniform(0,.5))/.5).astype(int)
  z=y*rng.choice([-1,1],size=blocks.max()+1)[blocks]
  P=rng.uniform(1.2,6);E=t[0]+rng.uniform(0,P)
  r['P']=P;r['E']=float(E)
  phase=(t-E)/P
  mask=abs(phase-np.rint(phase))<.055*P**(-2/3)
  for k,v in [('null',z),('injected',(1+y)*(1-.0015*mask)-1)]:
   try:r[k]=measure(t,v,e,P if k=='injected' else None,E)
   except Exception as ex:r[k+'Error']=repr(ex)
 except Exception as ex:r['error']=repr(ex)
 return r
if __name__=='__main__':
 path=Path('names.json')
 names=json.loads(path.read_text()) if path.exists() else select()
 path.write_text(json.dumps(names,indent=1))
 saved={r['file']:r for r in map(json.loads,Path('survey.jsonl').read_text().splitlines()) if 'real' in r} if Path('survey.jsonl').exists() else {}
 names=[n for n in names if n not in saved]
 Path('survey.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in saved.values()))
 with cf.ProcessPoolExecutor(8) as pool,open('survey.jsonl','a') as out:
  for r in pool.map(run,names):print(json.dumps(r),file=out,flush=True)
