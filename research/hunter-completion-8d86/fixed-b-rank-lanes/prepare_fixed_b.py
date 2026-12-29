#!/usr/bin/env python3
"""Read only the B bytes of the two admitted public native-cadence regressions after A seal freeze."""
from pathlib import Path
import json,sys,struct,hashlib,numpy as np
from build_fixed_b_plan import ROOTS,H
HERE=Path(__file__).resolve().parent
PLAN='d5ec97f0c2883e122f128c47aa118cc56f24eb16ac696aea09fb57635a1f782a'
if not __debug__:raise RuntimeError('Assertions required')
planraw=(HERE/'B_RANK_PLAN.json').read_bytes();assert H(planraw)==PLAN
plan=json.loads(planraw)
# Exact original, previously independently validated native parser and detrending implementation.
repo=HERE.parent/'exactrepo/research/hunter-completion-8d86';sys.path.insert(0,str(repo))
import audit_pairs
assert H(Path(audit_pairs.__file__).read_bytes())=='4bc38fbee8652c57f52cf3e84f564b9ebd1a68901af4dcf1da5d3bc3328aa661'
inputs=[]
for target,root in zip(plan['targets'],ROOTS,strict=True):
 if not target['native_cadence_eligible']:continue
 raw=(root/'terminal-receipt.json').read_bytes();assert H(raw)==target['receipt_sha256'];r=json.loads(raw);p=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');sha=p['sha256'];assert sha==target['B_fits_sha256']
 obs,_=audit_pairs.fits([str(target['tic']),str(p['sector']),sha,str(root/'fits'/(sha+'.fits'))]);t,y,s=audit_pairs.flatten(obs,None)
 assert len(t)==target['B_rows'] and np.all(np.diff(t)>0) and np.isfinite(y).all() and (s>0).all()
 content=struct.pack('>i',len(t))+np.column_stack([t,y,s]).astype('>f8').tobytes();path=HERE/f"B-{target['tic']}.bin";assert not path.exists();path.write_bytes(content)
 inputs.append({'tic':target['tic'],'B_fits_sha256':sha,'B_prepared_sha256':H(content),'rows':len(t),'file':path.name,'sector':p['sector']})
raw=(json.dumps({'plan_sha256':PLAN,'inputs':inputs,'scope':'ORIGINAL_NATIVE_B_PREPARED_NO_REFIT'},sort_keys=True,indent=2)+'\n').encode();out=HERE/'B_INPUTS.json';assert not out.exists();out.write_bytes(raw);print(H(raw))
