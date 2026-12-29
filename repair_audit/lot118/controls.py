from survey import *
def controls(r):
 t,y,e=b.read(root/r['file'],r['tic'],r['sector'])
 p,ep,h,d,s=b.scan(t,y,e)
 assert abs(p-r['real'][0])<1e-8
 hits=[int(b.evaluate(t,y,e,p,ep+k*p/4,h,d)[1]) for k in range(4)]
 assert hits[0]==r['real'][2]
 return dict(tic=r['tic'],period=float(p),epoch=float(ep),half=float(h),depth=float(d),hits=hits,alert=max(hits[1:])>0,high=r['real'][4])
with cf.ProcessPoolExecutor(6) as pool:
 x=list(pool.map(controls,[r for r in map(json.loads,open('survey.jsonl')) if r['real'][3]]))
 Path('controls.json').write_text(json.dumps(x,indent=2))
 print(len(x),sum(r['alert'] for r in x),sum(r['alert'] and r['high'] for r in x))
