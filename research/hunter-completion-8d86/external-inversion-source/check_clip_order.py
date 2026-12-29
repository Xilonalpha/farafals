#!/usr/bin/env python3
"""Isolate the external code's asymmetric clip on existing public development inputs."""
from pathlib import Path
import hashlib,json,struct
import numpy as np
D=Path(__file__).resolve().parent;B=D.parent/'fixed-b-rank-lanes';H=lambda b:hashlib.sha256(b).hexdigest()
raw=(D/'CLIP_ORDER_PLAN.json').read_bytes();p=json.loads(raw);ir=(B/'B_INPUTS.json').read_bytes();assert H(ir)==p['input_manifest_sha256'];inp=json.loads(ir);rows=[]
for m in inp['inputs']:
 b=(B/m['file']).read_bytes();assert H(b)==m['B_prepared_sha256'];n=struct.unpack('>i',b[:4])[0];assert n==m['rows'];t,r,s=np.frombuffer(b,dtype='>f8',offset=4).reshape(n,3).astype(float).T;sig=1.4826*np.median(abs(r-np.median(r)));assert sig>0 and np.isfinite(r).all()
 u=r>=4*sig;v=-r>=4*sig;assert not (u&v).any()
 def groups(x):
  idx=np.flatnonzero(x);return int(len(idx)>0)+int(np.sum((np.diff(idx)>1)|(np.diff(t[idx])>1.5*120/86400)))
 rows.append({'public_development_case':m['tic'],'rows':n,'prepared_sha256':m['B_prepared_sha256'],'robust_sigma_ppm':float(sig*1e6),'positive_clip_rejected':int(u.sum()),'negative_clip_rejected_if_negated_first':int(v.sum()),'mask_symmetric_difference':int((u^v).sum()),'positive_rejected_group_count':groups(u),'negative_rejected_group_count':groups(v),'min_residual_ppm':float(r.min()*1e6),'max_residual_ppm':float(r.max()*1e6),'inverted_after_positive_clip_min_ppm':float((-r[~u]).min()*1e6),'inverted_after_positive_clip_max_ppm':float((-r[~u]).max()*1e6)})
print(json.dumps({'scope':p['scope'],'plan_sha256':H(raw),'input_manifest_sha256':H(ir),'rows':rows,'fap':None,'protected_access':False},sort_keys=True,indent=2,allow_nan=False))
