"""Independent native rolling-window median and isolated-dip grouping, no probabilities."""
import hashlib,json,struct
from pathlib import Path
import numpy as np
from collections import Counter
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
def read(p,width):
 b=p.read_bytes();n=struct.unpack('>i',b[:4])[0];assert len(b)==4+n*width*8
 return b,np.frombuffer(b,dtype='>f8',offset=4).reshape(n,width).astype(float)
plan=json.loads((here/'INPUTS.json').read_bytes()); raw=(here/'KOTLIN.json').read_bytes();k=json.loads(raw)
assert len(k['results'])==len(plan['inputs'])==6 and k['probability'] is None
results=[];max_error=np.zeros(5)
for u,v in zip(plan['inputs'],k['results'],strict=True):
 assert (u['tic'],u['sector'])==(v['tic'],v['sector'])
 b,x=read(here/u['filename'],3);assert H(b)==u['input_sha256']==v['input_sha256'];t,f,e=x.T
 assert len(t)==u['rawCadences'] and (np.diff(t)>1e-9).all() and (e>0).all()
 # Direct explicit local medians, no running-window tree implementation.
 l=np.searchsorted(t,t-.5);r=np.searchsorted(t,t+.5,side='right')
 med=np.array([np.median(f[a:b]) for a,b in zip(l,r,strict=True)])
 y=f/med-1;s=e/med
 keep=np.isfinite(med)&(med>0)&(y>=-1)&(y<=.25)
 z=np.column_stack([t,f,y,s,e])[keep]
 br,observed=read(here/(u['filename']+'.normalized'),5)
 assert H(br)==v['normalized_sha256'] and len(z)==v['rows']
 error=np.max(np.abs(z-observed),axis=0);max_error=np.maximum(error,max_error)
 assert np.array_equal(z,observed), error
 t,_,y,s,_=z.T
 base=np.sort(y)[len(t)//2];noise=1.4826*np.sort(np.abs(y-base))[len(t)//2];dt=np.diff(t);cad=np.sort(dt)[len(dt)//2]
 assert len(t)>=40 and noise>0 and cad>0
 below=(base-y)>=3*np.maximum(noise,s)
 # Vectorized segmentation based only on original consecutive indices and actual time gaps.
 indices=np.nonzero(below)[0]
 cuts=np.nonzero((np.diff(indices)>1)|(np.diff(t[indices])>1.5*cad))[0]+1
 all_groups=np.split(indices,cuts) if len(indices) else []
 groups=[g for g in all_groups if len(g)>=3]
 event=None
 if not groups:status='ZERO_QUALIFYING_GROUPS'
 elif len(groups)>1:status='MULTIPLE_QUALIFYING_GROUPS'
 else:
  g=groups[0];a,b=int(g[0]),int(g[-1])
  if a==0 or b==len(t)-1 or t[a]-t[a-1]>1.5*cad or t[b+1]-t[b]>1.5*cad or abs(y[a-1]-base)>2*noise or abs(y[b+1]-base)>2*noise or t[b]-t[a]>1:status='GROUP_UNBRACKETED_OR_OVERLONG'
  else:
   status='SCREEN_DIP'
   def depth(x):return (base-x)/(1+base)*1e6 if 1+base>0 else None
   mid=np.median(y[g]);h=len(g)//2
   event=dict(epoch=(t[a]+t[b])/2,before=t[a-1],firstBelow=t[a],lastBelow=t[b],after=t[b+1],cadenceSeconds=cad*86400,baseline=base,robustScatter=noise,eventMedian=mid,depthPpm=depth(mid),below=len(g),distinct=len(t),firstHalfDepthPpm=depth(np.median(y[g[:h]])),secondHalfDepthPpm=depth(np.median(y[g[-h:]])),thresholdLowerHours=(t[b]-t[a])*24,thresholdUpperHours=(t[b+1]-t[a-1])*24)
 assert status==v['outcome'] and len(groups)==v['groups']
 if event is None:assert v['event'] is None
 else:
  assert event.keys()==v['event'].keys()
  for name,value in event.items():
   assert value==v['event'][name],(name,value,v['event'][name])
 # Raw opportunity count: number of adjacent triples satisfying the original cadence constraint.
 # This is not a calibrated statistic and overlapping triples are not independent.
 eligible=(dt[:-1]<=1.5*cad)&(dt[1:]<=1.5*cad)
 score=(base-y)/np.maximum(noise,s)
 triple_min=np.minimum(np.minimum(score[:-2],score[1:-1]),score[2:])
 assert np.sum(eligible&(triple_min>=3))==sum(max(0,len(g)-2) for g in all_groups)
 results.append(dict(tic=u['tic'],sector=u['sector'],rawRows=u['rawCadences'],retainedRows=len(z),normalizedSha256=H(br),thresholdRuns=len(all_groups),qualifyingRuns=len(groups),qualifyingRunLengths=[len(g) for g in groups],baseline=float(base),robustScatter=float(noise),medianCadenceSeconds=float(cad*86400),adjacentTripleOpportunities=int(eligible.sum()),adjacentTripleThresholdCrossings=int(np.sum(eligible&(triple_min>=3))),largestTripleMinimum=float(triple_min[eligible].max()),outcome=status,event=event))
out=dict(scope='NATIVE_MONO_SCREEN_PARITY_ONLY_NOT_FULL_WORKER_NOT_TERMINAL_FAP',input_sha256=H((here/'INPUTS.json').read_bytes()),kotlin_output_sha256=H(raw),plan_sha256=plan['plan_sha256'],products=len(results),raw_rows=sum(r['rawRows'] for r in results),retained_rows=sum(r['retainedRows'] for r in results),exact_row_fields=sum(5*r['retainedRows'] for r in results),max_field_difference=max_error.tolist(),outcomes=dict(Counter(r['outcome'] for r in results)),groups=sum(r['qualifyingRuns'] for r in results),triple_opportunities=sum(r['adjacentTripleOpportunities'] for r in results),triple_crossings=sum(r['adjacentTripleThresholdCrossings'] for r in results),results=results,calibrationEligible=False,protectedAccess=False,fap=None)
# numpy scalars are normalized for deterministic JSON.
(here/'RESULT.json').write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False,default=lambda v:v.item())+'\n')
print(json.dumps({k:v for k,v in out.items() if k!='results'},sort_keys=True))
