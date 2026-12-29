from pathlib import Path
import json,sys,hashlib,concurrent.futures as cf
sys.path.insert(0,'../lot119')
from follow import root,get,targets,b,sha
rows=[r for name in ('../lot119/follow.jsonl','../lot120/extra.jsonl') for r in map(json.loads,open(name))]
def run(v):
 n=v['file'];f=root/n
 get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n,f)
 assert sha(f.read_bytes())==v['sha']
 r=targets[v['tic']]
 t,y,e=b.read(f,v['tic'],v['sector'])
 w=[[int(x) for x in b.evaluate(t,y,e,r['period'],r['epoch']+r['period']*k/8,r['half'],r['depth'])] for k in range(8)]
 assert w[::2]==v['windows']
 return dict(tic=v['tic'],sector=v['sector'],windows=w)
if __name__=='__main__':
 assert len(rows)==len(set(r['sha'] for r in rows))==164
 assert max(r['half'] for r in targets.values())<1/16
 with cf.ProcessPoolExecutor(5) as pool:
  out=list(pool.map(run,rows))
 Path('eight.json').write_text(json.dumps(out))
 for tic in targets:
  a=[r for r in out if r['tic']==tic]
  if a: print(tic,[sum(r['windows'][i][1] for r in a) for i in range(8)])
