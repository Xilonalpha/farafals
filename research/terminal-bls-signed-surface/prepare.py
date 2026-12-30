"""Reconstruct the exact four A scopes and ten observed BLS grids from authenticated public receipts."""
import ast,hashlib,math,json,struct,zipfile,collections
from pathlib import Path
import numpy as np
P=Path(__file__).parent;p=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=(p/'terminal-white-information/reconcile.py').read_text();s=prior[prior.index("pins="):prior.index("def bits(")]
exec(compile(s,'pinned_prior_input_setup','exec'))
prefix=prior[prior.index('rows=[];weights=[]'):prior.index('  reviews={}')]
# Same authenticated FITS preparation, no new search or cohort.
prefix += '''
  for pn,a in pp.items():
   outsets.append((tic,pn,a))
  for g in r['completedGrids']:
   id=g['orderedScoreReadback']['rawArchive']['identitySha256'];wid=g['windowCountCheckpointEvidence']['rawStatusArchive']['identitySha256']
   def get(k,id):
    path=k+'/'+id[:2]+'/'+id+'.bin';record=next(x for x in m['files']if x['path']==path)
    data=z.read(root+path);assert H(data)==record['sha256'] and len(data)==record['bytes'];return data
   score=get('ordered-grid-v1',id)[108:];counts=get('ordered-window-counts-v1',wid)[104:];nn=g['completedGridPoints'];assert len(score)==8*nn and len(counts)==12*nn
   outgrids.append((tic,g['pass'],g,score,counts))
'''
outsets=[];outgrids=[];exec(compile(prefix,'pinned_prior_four_prepared_scopes','exec'))
assert len(outsets)==4 and len(outgrids)==10
payload=bytearray(struct.pack('>i',len(outsets)))
idx={}
for i,(tic,pn,a) in enumerate(outsets):
 idx[tic,pn]=i;payload.extend(struct.pack('>ii',i,len(a[0])));payload.extend(np.column_stack(a).astype('>f8').tobytes())
payload.extend(struct.pack('>i',len(outgrids)));meta=[]
for i,(tic,pn,g,s,c) in enumerate(outgrids):
 n=g['completedGridPoints'];payload.extend(struct.pack('>5i2d',i,idx[tic,pn],n,g['phaseBins'],g['maxWidthBins'],g['minimumDays'],g['maximumDays']));payload.extend(s+c)
 meta.append(dict(grid_index=i,scope_index=idx[tic,pn],band=g['band'],periods=n,phaseBins=g['phaseBins'],maxWidthBins=g['maxWidthBins'],finite_windows=g['windowCountCheckpointEvidence']['finiteInformationWindows'],archived_score_sha256=H(s),archived_counts_sha256=H(c)))
(P/'LOCAL_INPUT.bin').write_bytes(payload);(P/'PLAN.json').write_text(json.dumps({'scope':'EXACT_ARCHIVED_BLS_GRID_ALL_SIGNED_WINDOWS','input_sha256':H(payload),'grids':meta},indent=2,sort_keys=True)+'\n')
print(len(outsets),len(outgrids),sum(g['periods']for g in meta),sum(g['finite_windows']for g in meta),H(payload))
