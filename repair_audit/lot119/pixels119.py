from follow import *
sys.path.insert(0,'../lot107')
import pixels, numpy as np
tic=309618860
n=next(r['file'] for r in map(json.loads,open('follow.jsonl')) if r['tic']==tic and r['sector']==3).replace('_lc.fits','_tp.fits')
f=root/n
get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n,f)
blob=f.read_bytes()
p=json.load(open('exploratory.json'))
x,y,a=pixels.maps(blob,str(tic),p['period'],p['epoch'],targets[tic]['half'],0)
print(x,y,pixels.classify(a,x,y))
out=dict(file=n,sha=sha(blob),target=[x,y],maps=[])
for shift in [0,.25,.5,.75]:
 x,y,a=pixels.maps(blob,str(tic),p['period'],p['epoch'],targets[tic]['half'],shift)
 out['maps'].append(dict(shift=shift,result=pixels.classify(a,x,y),events=a.tolist()))
print([z['result'] for z in out['maps']])
Path('pixels.json').write_text(json.dumps(out))
