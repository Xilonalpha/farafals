from sample import *
import urllib.parse as u
def fetch(url):
 return subprocess.check_output(['curl','-fsSL','--retry','2','--max-time','40',url])
def catalog(i):
 ids=[str(int(n.split('-')[2])) for n in names[i:i+32]]
 for tag,q in [('toi','select tid,toi,pl_orbper,tfopwg_disp from toi where tid in ('+','.join(ids)+')'),('ps',"select tic_id,pl_name,pl_orbper from pscomppars where tic_id in ("+','.join("'TIC "+x+"'" for x in ids)+")")]:
  url='https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+u.urlencode(dict(query=q,format='json'))
  f=Path(f'{tag}{i}.json')
  if not f.exists():
   x=json.loads(fetch(url));assert isinstance(x,list)
   f.write_text(json.dumps(dict(url=url,data=x)))
def manifest2(i):
 f=root/f's{i}'
 if not f.exists():f.write_bytes(fetch(f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{i}_lc.sh'))
 return i,f.read_text()
def follow(r):
 tic=r['tic'];f=Path(f'follow{tic}.json')
 if f.exists():return
 errors=[]
 for i,txt in sec:
  m=re.search(r'tess\d+-s\d+-'+str(tic).zfill(16)+r'-\d+-s_lc.fits',txt)
  if not m:continue
  try:
   n=m[0];file=root/n
   if not file.exists():file.write_bytes(fetch('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n))
   t,y,e=b.read(file,tic,i)
   a=[b.evaluate(t,y,e,r['trial_days'],r['epoch']+r['trial_days']*shift,r['half'],r['depth']) for shift in [0,.25,.5,.75]]
   f.write_text(json.dumps(dict(tic=tic,file=n,sha256=sha(file.read_bytes()),windows=a),default=int));return
  except Exception as ex:errors.append(str(ex))
 print(tic,errors,flush=True)
if __name__=='__main__':
 with cf.ThreadPoolExecutor(4) as pool:
  jobs=[pool.submit(catalog,i) for i in range(0,128,32)]
  sec=list(pool.map(manifest2,[4,2,1,29,30,31]))
  list(pool.map(follow,[r for r in map(json.loads,open('results.jsonl')) if r.get('passes')]))
  for job in jobs:job.result()
