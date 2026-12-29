from pathlib import Path
import sys,json,re,concurrent.futures as cf
sys.path.insert(0,'../lot118')
from survey import b,sha,get
root=Path('/tmp/t119');root.mkdir(exist_ok=True)
targets={r['tic']:r for r in json.load(open('../lot118/controls.json'))}
initial={r['tic']:r['sector'] for r in map(json.loads,open('../lot118/survey.jsonl'))}
def manifest(i):
 f=root/f'm{i}'
 try:
  get(f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{i}_lc.sh',f)
  names=set(re.findall(r'tess\d+-s\d+-\d+-\d+-s_lc.fits',f.read_text()))
  assert len(names)>1000
  return dict(sector=i,sha=sha(f.read_bytes()),count=len(names),files=sorted(n for n in names if int(n.split('-')[2]) in targets and initial[int(n.split('-')[2])]!=i))
 except Exception as ex:return dict(sector=i,error=repr(ex))
def run(n):
 i=int(n.split('-')[1][1:]);tic=int(n.split('-')[2]);r=targets[tic]
 f=root/n
 out=dict(tic=tic,sector=i,file=n)
 try:
  assert initial[tic]!=i
  get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n,f)
  out['sha']=sha(f.read_bytes())
  t,y,e=b.read(f,tic,i)
  out['windows']=[[int(x) for x in b.evaluate(t,y,e,r['period'],r['epoch']+r['period']*k/4,r['half'],r['depth'])] for k in range(4)]
  out['baseline']=[float(t[0]),float(t[-1])]
 except Exception as ex:out['error']=repr(ex)
 return out
if __name__=='__main__':
 with cf.ThreadPoolExecutor(6) as pool:
  ms=list(pool.map(manifest,list(range(1,14))+list(range(27,40))))
  Path('manifest.json').write_text(json.dumps(ms,indent=1))
  names=[n for m in ms for n in m.get('files',[])]
  print(len(names),flush=True)
  with open('follow.jsonl','w') as out:
   for row in pool.map(run,names):print(json.dumps(row),file=out,flush=True)
