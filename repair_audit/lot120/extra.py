from build import *
import sys
sys.path.insert(0,'../lot119')
from follow import run,targets,initial
seen={r['file'] for r in map(json.loads,open('../lot119/follow.jsonl'))}
names=[]
for tic in targets:
 t=str(tic).zfill(16)
 names.extend(n for n in gzip.open(dest/(t[-2:]+'.gz'),'rt').read().splitlines() if '-'+t+'-' in n and int(n.split('-')[1][1:])!=initial[tic] and n not in seen)
print(len(names),len(set(n.split('-')[2] for n in names)),flush=True)
if __name__=='__main__':
 with cf.ThreadPoolExecutor(5) as pool,open('extra.jsonl','w') as out:
  for row in pool.map(run,names):print(json.dumps(row),file=out,flush=True)
