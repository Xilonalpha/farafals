from survey import *
def repeat(r):
 t,y,e=b.read(root/r['file'],r['tic'],r['sector'])
 rng=np.random.default_rng(118000+r['tic'])
 blocks=np.floor((t-t[0]+rng.uniform(0,.5))/.5).astype(int)
 z=y*rng.choice([-1,1],size=blocks.max()+1)[blocks]
 keep=(z>=-1)&(z<=.25)
 assert not keep.all()
 return dict(tic=r['tic'],removed=int(sum(~keep)),maximum=float(max(z)),alternative=measure(t[keep],z[keep],e[keep]))
a=list(map(json.loads,open('survey.jsonl')))
with cf.ProcessPoolExecutor(4) as pool:
 x=list(pool.map(repeat,[r for r in a if 'nullError' in r]))
 Path('sensitivity.json').write_text(json.dumps(x,indent=2))
 v=[r['null'] for r in a if 'null' in r]+[r['alternative'] for r in x]
 print(len(v),sum(z[3] for z in v),sum(z[4] for z in v))
