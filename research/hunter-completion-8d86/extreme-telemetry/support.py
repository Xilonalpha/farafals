"""Descriptive covariate support shift of all heldout windows, posthoc model criticism."""
import hashlib,json,sys
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
pr=(here/'PLAN.json').read_bytes();assert H(pr)=='38fdf00c70a64a83ae8eccd71b29b411dd95cc87280a1ef89fe0e8e970c80f5e';p=json.loads(pr)
r=(here/'RESULT.json').read_bytes();assert H(r)=='c023cde7dbfec103b2ad85692f60eb6fb3d46a8c82fe49581d3c273f5dcb41cf'
sys.path.insert(0,str(here.parent/'cbv-conditional-pilot'));from check_cbv_predictive import hdus,table
def starts(t,N):
 cut=np.r_[0,np.flatnonzero(np.diff(t)>p['gap_max_cadences']*p['cadence_seconds']/86400)+1,len(t)]
 return np.concatenate([np.arange(l,r-N+1) for l,r in zip(cut[:-1],cut[1:]) if r-l>=N])
def feature(v,i,N):
 w=np.lib.stride_tricks.sliding_window_view(v,N)[i];ok=np.isfinite(w).all(axis=1)
 # Do not silently drop nonfinite. Report exact missingness in each side.
 return ok,np.median(w,axis=1),np.ptp(w,axis=1)
cols=['POS_CORR1','POS_CORR2','MOM_CENTR1','MOM_CENTR2','SAP_BKG','PDCSAP_FLUX_ERR']
out=[]
for inp in p['inputs']:
 sec=inp['sector'];sha=inp['fits_sha256'];root=base/'public-terminal-audit/actual-52339825259/terminal-output/custody';raw,h=hdus(root/'fits'/(sha+'.fits'),sha);a=table(raw,h[1][0],h[1][1])
 use=(a['QUALITY']==0)&np.isfinite(a['TIME'])&np.isfinite(a['PDCSAP_FLUX'])&np.isfinite(a['PDCSAP_FLUX_ERR'])&(a['PDCSAP_FLUX_ERR']>0);a=a[use]
 cut=inp['train_rows'];t=a['TIME'].astype(float);assert len(a)==cut+inp['holdout_rows']
 for N in p['durations_cadences']:
  A=starts(t[:cut],N);B=starts(t[cut:],N);rows=[];matches={};finites={}
  for col in cols:
   v=a[col].astype(float);ao,am,ar=feature(v[:cut],A,N);bo,bm,br=feature(v[cut:],B,N)
   assert ao.any()
   mlo,mhi=float(am[ao].min()),float(am[ao].max());rlo,rhi=float(ar[ao].min()),float(ar[ao].max())
   mi=bo&(bm>=mlo)&(bm<=mhi);ri=bo&(br>=rlo)&(br<=rhi)
   matches[col]=mi;finites[col]=bo
   rows.append(dict(column=col,A_finite=int(ao.sum()),B_finite=int(bo.sum()),training_median_range=[mlo,mhi],holdout_median_range=[float(bm[bo].min()),float(bm[bo].max())] if bo.any() else None,B_median_inside=int(mi.sum()),B_within_window_range_inside=int(ri.sum()),training_within_window_range=[rlo,rhi]))
  pairs={}
  for label,c in [('position_corrections',cols[:2]),('measured_centroid',cols[2:4]),('all_four',cols[:4])]:
   pairs[label]=dict(B_finite=int(np.logical_and.reduce([finites[z] for z in c]).sum()),B_inside_axis_aligned_training_median_rectangle=int(np.logical_and.reduce([matches[z] for z in c]).sum()))
  out.append(dict(sector=sec,durationCadences=N,A_windows=len(A),B_windows=len(B),columns=rows,joint=pairs))
result=dict(scope='POSTHOC_COVARIATE_SUPPORT_DESCRIPTION_NOT_INDEPENDENT_OR_NULL_CERTIFICATION',plan_sha256=H(pr),extrema_result_sha256=H(r),rows=out,protectedAccess=False,calibrationEligible=False,fap=None)
q=here/'SUPPORT.json';raw=(json.dumps(result,sort_keys=True,indent=2,allow_nan=False)+'\n').encode()
if q.exists():assert q.read_bytes()==raw
else:q.write_bytes(raw)
print('support SHA',H(raw))
for row in out:print(row['sector'],row['durationCadences'],row['B_windows'],row['joint'],[(a['column'],a['B_median_inside'],a['B_within_window_range_inside']) for a in row['columns']])
