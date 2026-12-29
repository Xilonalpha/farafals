"""Descriptive polarity comparison on actual already-recorded same-detector paired windows."""
import collections as C,hashlib,json,math,sys
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent;plan=json.loads((here/'PLAN.json').read_text())
raw=Path(sys.argv[1]).read_bytes();assert H(raw)==plan['input_sha256'];data=json.loads(raw)
assert data['scope']=='CONTROL_WINDOW_SAME_DETECTOR_PEER_DESCRIPTIVE_NO_FAP' and len(data['rows'])==4933
assert len({(x['tic'],x['raw_cadence_window_sha256']) for x in data['rows']})==4933
groups=C.defaultdict(list)
for r in data['rows']:groups[r['tic']].append(r)
assert len(groups)==2
def signed(v):
 assert all(math.isfinite(x) for x in v)
 # Sweep each exact nonzero magnitude from high to low, treating ties together.
 c=C.Counter()
 for x in v:
  if x!=0:c[abs(x)]+=1 if x>0 else -1
 imbalance=0;worst=(0,0.)
 for u in sorted(c,reverse=True):
  imbalance+=c[u]
  if abs(imbalance)>abs(worst[0]):worst=(imbalance,u)
 # Independently compare inclusive sorted-tail counts with searchsorted.
 a=np.asarray(v);vpos=np.sort(a[a>0]);vneg=np.sort(-a[a<0]);grid=np.array(sorted(c,reverse=True));d=(len(vpos)-np.searchsorted(vpos,grid,side='left'))-(len(vneg)-np.searchsorted(vneg,grid,side='left'));i=int(np.argmax(np.abs(d)))
 assert int(d[i])==worst[0] and float(grid[i])==worst[1]
 return {'positive':sum(x>0 for x in v),'negative':sum(x<0 for x in v),'zero':sum(x==0 for x in v),'maximum_signed_survival_count_difference':worst[0],'absolute_z_at_maximum_difference':worst[1],'max_absolute_difference_fraction':abs(worst[0])/len(v)}
def calc(rows,col):
 v=[float(x['target'][col]['conditional_white_z']) for x in rows];w=[float(x['peer_flux'][col]['conditional_white_z']) for x in rows]
 assert all(math.isfinite(x) for x in v+w)
 a=np.array(v);b=np.array(w);out={'n':len(rows),'target':signed(v),'peer':signed(w),'tails':[]}
 for k in (1,2,3,5):
  c=[sum(x>=k for x in v),sum(x<=-k for x in v),sum(x>=k for x in w),sum(x<=-k for x in w),sum(x>=k and y>=k for x,y in zip(v,w)),sum(x<=-k and y<=-k for x,y in zip(v,w)),sum(x>=k and y<=-k for x,y in zip(v,w)),sum(x<=-k and y>=k for x,y in zip(v,w))]
  d=[int(np.sum(q)) for q in (a>=k,a<=-k,b>=k,b<=-k,(a>=k)&(b>=k),(a<=-k)&(b<=-k),(a>=k)&(b<=-k),(a<=-k)&(b>=k))]
  assert c==d
  out['tails'].append(dict(zip(('abs_z','target_positive','target_negative','peer_positive','peer_negative','joint_positive','joint_negative','target_positive_peer_negative','target_negative_peer_positive'),[k]+c)))
 return out
out={'scope':plan['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'source_sha256':H(raw),'unique_observed_masks':len(data['rows']),'groups':[], 'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
for name,rows in [('POOLED_DESCRIPTIVE',data['rows'])]+[(f'PUBLIC_DIRECTION_{i+1}',v) for i,(_,v) in enumerate(sorted(groups.items()))]:
 out['groups'].append({'scope':name,'results':{c:calc(rows,c) for c in ('SAP_FLUX','PDCSAP_FLUX')}})
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
