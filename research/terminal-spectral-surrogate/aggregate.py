import json,sys,numpy as np
x=json.load(open(sys.argv[1]));rows=x.pop('rows');x['groups_by_channel']={f:sum(r['channel']==f for r in rows) for f in ('SAP_FLUX','PDCSAP_FLUX')}
ks=[];err=[];skewdiff=[];taildiff=[]
for r in rows:
 for k in range(2):
  old=r['original'][k]; ss=[s['star'][k] for s in r['surrogates']]
  ks.extend(s['ks'] for s in ss)
  if old['abs_error_corr'] is not None:
   v=[s['abs_error_corr'] for s in ss if s['abs_error_corr'] is not None]
   if v:err.append(abs(old['abs_error_corr']-float(np.mean(v))))
  skewdiff.append(abs(old['skew']-np.mean([s['skew'] for s in ss])))
  taildiff.append(abs(old['neg3']-np.mean([s['neg3'] for s in ss])))
x['max_KS']=max(ks);x['median_KS']=float(np.median(ks));x['median_absolute_error_correlation_change']=float(np.median(err));x['max_absolute_error_correlation_change']=max(err);x['error_association_comparable_series']=len(err);x['max_absolute_skew_change']=float(max(skewdiff));x['max_absolute_negative_3_tail_change']=float(max(taildiff));print(json.dumps(x,indent=2,sort_keys=True,allow_nan=False))
