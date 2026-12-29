"""Diagnostic replica of supportedEpochs only, crosschecked against exact Kotlin counts."""
import sys,csv,pathlib
import numpy as np
root=pathlib.Path(sys.argv[1])
rows=list(csv.DictReader(open(root/'nominees.tsv'),delimiter='\t'))+list(csv.DictReader(open(root/'reference-nominees.tsv'),delimiter='\t'))
held={}
for file in ('heldout.tsv','reference-heldout.tsv'):
 for line in (root/file).read_text().splitlines():
  r=line.split('\t');held[r[0],r[1]]=r[3:5]
def calc(t,y,e,p,t0,d,depth):
 cycles=(t-t0)/p;k=np.floor(cycles+.5).astype(np.int64)
 offset=cycles-k;half=d/(2*p)
 inside=(offset>=-half)&(offset<half)
 base=np.sort(y[~inside])[sum(~inside)//2]
 noise=1.4826*np.sort(np.abs(y[~inside]-base))[sum(~inside)//2]
 steps=np.sort(np.diff(t));gap=steps[len(steps)//2]+steps[(len(steps)-1)//2]
 good=~inside[1:]&~inside[:-1]&(np.diff(t)<=gap)
 vals=np.clip(y-base,-4*noise,4*noise)
 x,z=vals[:-1][good],vals[1:][good]
 rho=np.clip(2*np.dot(x,z)/(np.dot(x,x)+np.dot(z,z)),0,1)
 amp=depth*(1+base)
 for cycle in np.unique(k[inside]):
  i=inside&(k==cycle); n=int(sum(i))
  drop=base-y[i];sigma=e[i]
  hits=int(sum(drop>=np.maximum(2*sigma,.25*amp)))
  var=np.sum(np.maximum(sigma,noise)**2)
  inflation=1+sum(2*(1-l/n)*rho**l for l in range(1,n))
  denom=np.sqrt(var*inflation)
  snr=np.sum(drop)/denom
  result=hits>=2 and snr>=3
  yield cycle,n,hits,noise*1e6,rho,float(np.mean(drop)*1e6),snr,result,amp*1e6
with open(root/'event-breakdown.tsv','w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n')
 w.writerow('tic method cycle cadences hits noise_ppm rho measured_mean_drop_ppm event_heuristic_snr supported expected_A_depth_ppm'.split())
 for r in rows:
  tic=r['tic'];method=r['method']
  path=root/(tic+'.heldout-cadences.tsv')
  if not path.exists():continue
  t,y,e=np.loadtxt(path).T
  result=list(calc(t,y,e,*[float(r[k]) for k in ('period','epoch','duration_days','depth')]))
  for event in result:w.writerow([tic,method,*event])
  covered=sum(x[1]>=2 for x in result);support=sum(x[-2] for x in result)
  assert [covered,support]==list(map(int,held[tic,method])),(tic,method,covered,support,held[tic,method])
