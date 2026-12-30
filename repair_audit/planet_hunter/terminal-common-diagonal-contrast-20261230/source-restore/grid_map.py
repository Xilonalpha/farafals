"""Map measured positive raw grid words to the source-backed direct-weight diagonal contrast."""
import ast,hashlib,json,math,pathlib,statistics,struct,zipfile
import numpy as np
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());tp=P.parent/'public-terminal-worker-52810766364.zip';assert H(tp.read_bytes())==plan['terminal_artifact_sha256']
source=(P/'audit_raw.py').read_bytes()
want={'read_header','read_a','med','groups','window_medians','flatten','fb','input_digest','mask_rows'}
fns=[n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef)and n.name in want];assert len(fns)==len(want)
import bisect
exec(compile(ast.Module(body=fns,type_ignores=[]),'validated_raw_functions','exec'),globals())
out=[]
with zipfile.ZipFile(tp) as terminal:
 for aid,sha in plan['original_public_artifacts'].items():
  ap=P/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  scope='INDEX_ROSTER' if aid=='18071918422' else 'KNOWN_HOST_RESIDUALS'; tic='231717326' if scope=='INDEX_ROSTER'else '259377017';tpre=f'terminal-output/{tic}/custody/'
  tbytes=terminal.read(tpre+'terminal-receipt.json');tr=json.loads(tbytes);mf=json.loads(terminal.read(tpre+'manifest.json'));assert H(tbytes)==mf['terminalReceiptSha256']; files={x['path']:x for x in mf['files']}
  product=next(r for r in tr['verifiedProducts'] if r['lane']=='FITS_A')
  with zipfile.ZipFile(ap)as z:b=z.read('terminal-output/custody/fits/'+product['sha256']+'.fits')
  assert H(b)==product['sha256'];ph,h,pts=read_a(b);assert ph['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
  native=product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS';rows=flatten(pts,native);assert len(rows)==product['retainedCadences']
  weights={};by_pass={}
  for g in tr['completedGrids']:
   if g['band']!='STANDARD':continue
   p=g['pass']
   seqs=[x['detail']['maskResearchEvidence']['maskSequence'] for x in tr['analysisLaneTrace']['lanes'] if 'maskResearchEvidence' in x.get('detail',{})] if p==2 else []
   masks=seqs[0] if seqs else [];assert len(masks)==g['gridExecutionScope']['appliedMaskCount']
   residual=mask_rows(rows,masks);assert len(residual)==g['gridExecutionScope']['residualDiscoveryCadences']
   dg,w=input_digest(residual);roster=[r for r in mf['nativeStatusRosters']if r['preparedInputSha256']==dg];assert len(roster)==1 and roster[0]['requestedRanks']==roster[0]['measuredRanks']==12
   W=0.
   for v in w:W+=v
   weights[p]=W;by_pass[p]=g['gridExecutionScope']
  for g in tr['completedGrids']:
   p=g['pass'];gs=g['gridExecutionScope'];base=by_pass[p];assert all(gs[k]==base[k]for k in ('residualDiscoveryCadenceOrderSha256','residualDiscoveryCadences','appliedMaskSequenceSha256'))
   ro=g['orderedScoreReadback'];key=ro['rawArchive']['identitySha256'];path=f'ordered-grid-v1/{key[:2]}/{key}.bin';b=terminal.read(tpre+path);assert H(b)==files[path]['sha256'] and len(b)==files[path]['bytes']==ro['rawArchive']['bytes'];n=ro['evaluatedOrdinals']
   assert len(b)==108+8*n and b[:32].hex()==gs['discoveryGridInputSha256']
   vals=list(struct.unpack(f'>{n}d',b[108:]));assert all(math.isfinite(x)and x>=0 for x in vals)
   maximum=max(vals);ix=vals.index(maximum);assert maximum==g['maximumBlsSignalResidue']==ro['observedPositiveGridMaximum'] and ix==ro['firstMaximumOrdinal']
   W=weights[p];raw_q=[W*v*v for v in vals if v>0];assert raw_q and all(math.isfinite(v)and v>0 for v in raw_q)
   out.append({'scope':scope,'pass':p,'band':g['band'],'grid_ordinals':n,'positive_words':len(raw_q),'zero_words_unclassified':n-len(raw_q),'grid_and_A_weight_verified':True,'direct_total_inverse_variance':W,'maximum_diagonal_Q':max(raw_q),'maximum_diagonal_z':math.sqrt(max(raw_q)),'maximum_ordinal_unchanged':ix,'raw_grid_archive_sha256':H(b),'calibrationEligible':False})
assert len(out)==6
print(json.dumps({'plan_sha256':H((P/'GRID_PLAN.json').read_bytes()),'raw_audit_source_sha256':H(source),'records':out,'positive_total':sum(x['positive_words']for x in out),'zero_unclassified_total':sum(x['zero_words_unclassified']for x in out),'total_grid_ordinals':sum(x['grid_ordinals']for x in out),'FAP':None,'FPP':None,'NFPP':None,'whole_family_maximum':None,'protected_access':False},indent=2,sort_keys=True))
