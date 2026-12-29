from sweep import *
def natural(r):
 f=root/r['file']
 assert sha(f.read_bytes())==r['sha']
 t,y,e=b.read(f,r['tic'],r['sector'])
 return dict(tic=r['tic'],original=trial(t,y,e,r['period'],r['epoch']))
if __name__=='__main__':
 with cf.ProcessPoolExecutor(8) as pool:
  Path('baseline.json').write_text(json.dumps(list(pool.map(natural,map(json.loads,open('../lot122/results.jsonl')))),indent=1))
