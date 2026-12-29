from follow import *
import numpy as np
tic=309618860
r=targets[tic]
a=[v for v in map(json.loads,open('follow.jsonl')) if v['tic']==tic]
assert len(a)==11
def curve(z):return b.read(root/z['file'],tic,z['sector'])
x=[];y=[]
for z in a:
 if z['sector']>7:continue
 t,f,e=curve(z)
 p,ep,h,d,s=b.scan(t,f,e)
 mid=ep+round((np.median(t)-ep)/p)*p
 x.append(round((mid-r['epoch'])/r['period']))
 y.append(mid)
P,E=np.polyfit(x,y,1)
output=[]
for z in a:
 t,f,e=curve(z)
 phase=(t-E)/P
 def fit(*args):
  m=np.column_stack([np.ones(len(t)),*args])
  return float(1-np.var(f-m@np.linalg.lstsq(m,f,rcond=None)[0])/np.var(f))
 box=fit(abs(phase-np.rint(phase))<r['half'])
 wave=max(fit(np.cos(k*np.pi*phase),np.sin(k*np.pi*phase)) for k in (1,2,4))
 windows=[[int(x) for x in b.evaluate(t,f,e,P,E+P*k/4,r['half'],r['depth'])] for k in range(4)]
 output.append(dict(sector=z['sector'],fit=z['sector']<=7,box=box,wave=wave,windows=windows))
Path('exploratory.json').write_text(json.dumps(dict(period=P,epoch=E,rows=output),indent=2))
print(P,E)
for z in output:print(z['sector'],round(z['box'],3),round(z['wave'],3),z['windows'])
