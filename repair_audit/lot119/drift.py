from follow import *
def scan(r):
 tic=r['tic'];a=targets[tic]
 t,y,e=b.read(root/r['file'],tic,r['sector'])
 p,ep,h,d,s=b.scan(t,y,e)
 offset=(ep-a['epoch'])/a['period']
 return dict(tic=tic,sector=r['sector'],period=float(p),sde=float(s),hits=int(b.evaluate(t,y,e,p,ep,h,d)[1]),offset=float(offset-round(offset)),relative=float(p/a['period']-1))
if __name__=='__main__':
 with cf.ProcessPoolExecutor(5) as pool:
  rows=[r for r in map(json.loads,open('follow.jsonl')) if r['tic'] in (309618860,31998451) and 'windows' in r]
  Path('drift.json').write_text(json.dumps(list(pool.map(scan,rows)),indent=2))
