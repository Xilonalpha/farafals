"""Verify direct-weight research receipt on the exact actual worker artifact."""
import ast,collections,hashlib,json,math,pathlib,struct,zipfile,bisect
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());p=P/'public-terminal-worker-52842120499.zip';old=R/'public-terminal-worker-52810766364.zip';assert H(p.read_bytes())==plan['new_artifact']['sha256'] and H(old.read_bytes())==plan['old_artifact_sha256']
s=(R/'source-restore/audit_raw.py').read_bytes();assert H(s)==plan['prior_independent_raw_source_sha256']; fns=[n for n in ast.parse(s).body if isinstance(n,ast.FunctionDef)];exec(compile(ast.Module(body=fns,type_ignores=[]),'prior_verified_raw_fits_functions','exec'),globals())
gr=(R/'source-restore/GRID_RESULT.json').read_bytes();assert H(gr)==plan['prior_independent_grid_result_sha256']; expected={(x['scope'],x['pass'],x['band']):x for x in json.loads(gr)['records']}
rawplan=json.loads((R/'source-restore/PLAN.json').read_bytes())
def bits(v):return str(struct.unpack('>q',struct.pack('>d',v))[0])
all_records=[]; raw_counts=collections.Counter(); manifest_count=0; raw_words=0
with zipfile.ZipFile(p)as z,zipfile.ZipFile(old)as a:
 assert z.testzip() is None and len(z.namelist())==82
 for aid,sha in rawplan['original_public_artifacts'].items():
  ap=R/'source-restore'/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  tic='231717326'if aid=='18071918422'else '259377017';prefix=f'terminal-output/{tic}/custody/'
  n=prefix+'terminal-receipt.json'; rr=z.read(n); tr=json.loads(rr); pr=json.loads(a.read(n))
  assert tr['receiptWriterBuild']['source_exact_git_commit']==plan['new_artifact']['commit']
  mf=json.loads(z.read(prefix+'manifest.json'));assert H(rr)==mf['terminalReceiptSha256'] and not mf['calibrationEligible']
  sr=json.loads(z.read(f'terminal-output/{tic}/result.json')); assert sr['actualGradleAppBytecode'] and sr['fullWorkerRunnerExecuted'] and not sr['actualWorkManagerDeviceExecuted'] and sr['resumedWithoutAdditionalSourceCalls'] and sr['result']=='COMPLETE' and not sr['calibrationEligible'] and sr['fap'] is None
  with zipfile.ZipFile(ap)as orig:
   for item in mf['files']:
    fn=item['path']; bb=orig.read('terminal-output/custody/'+fn) if fn.startswith('fits/') else z.read(prefix+fn)
    assert H(bb)==item['sha256'] and len(bb)==item['bytes'];manifest_count+=1
   for product in tr['verifiedProducts']: 
    bb=orig.read('terminal-output/custody/fits/'+product['sha256']+'.fits');assert H(bb)==product['sha256']
    if product['lane']=='FITS_A': rawA=bb; prod=product
  assert tr['verifiedProducts']==pr['verifiedProducts']
  for field in ('workerScientificDecision','cursorDisposition','workerCandidateCountBeforeHistory','savedAfterHistoryCount','catalogAlertEligibleAfterHistoryCount','preHistoryOperationalAlertEligibleCount','calibrationEndpointStatus','nullAdjudication','fapStatus','fppStatus','nfppStatus'):
   assert tr[field]==pr[field],field
  for field in ('terminalFamilyEndpoint','operationalBinaryEndpoint'):
   assert tr[field]['status']==pr[field]['status'] and tr[field]['reasons']==pr[field]['reasons'] and tr[field]['calibrationEligible'] is False
  for n in z.namelist():
   if n.startswith(prefix) and any('/'+x+'/' in n for x in ('ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1')):
    assert n in a.namelist() and z.read(n)==a.read(n);kind=n.split('/')[3];raw_counts[kind]+=1
  for n in a.namelist():
   if n.startswith(prefix) and any('/'+x+'/' in n for x in ('ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1')):assert n in z.namelist()
  for fn in ('input-manifest.json','source-receipt.json','replay-receipt.json'):
   assert z.read(f'public-fixture/{tic}/{fn}')==a.read(f'public-fixture/{tic}/{fn}')
  ph,h,pts=read_a(rawA);assert ph['TICID']==tic and len(pts)==prod['rawCadences'];rows=flatten(pts,tic=='259377017');assert len(rows)==prod['retainedCadences']
  weighted={}
  for g in tr['completedGrids']:
   if g['band']!='STANDARD':continue
   passn=g['pass']
   seqs=[x['detail']['maskResearchEvidence']['maskSequence'] for x in tr['analysisLaneTrace']['lanes'] if 'maskResearchEvidence' in x.get('detail',{})] if passn==2 else []
   residual=mask_rows(rows,seqs[0] if seqs else [])
   dg,w=input_digest(residual);assert any(x['preparedInputSha256']==dg for x in mf['nativeStatusRosters'])
   W=0.; tag=b'HUNTER_A_DIAGONAL_WEIGHT_CUSTODY_V1';hashinput=hashlib.sha256(struct.pack('>H',len(tag))+tag+struct.pack('>i',len(residual)))
   for (t,_,_),v in zip(residual,w):
    W+=v;hashinput.update(struct.pack('>dd',t,v))
   weighted[passn]=(W,hashinput.hexdigest(),len(residual))
  records=[]
  for oldgrid,g in zip(pr['completedGrids'],tr['completedGrids'],strict=True):
   c=g['researchDiagonalWeightContrast'];assert {k:v for k,v in g.items()if k!='researchDiagonalWeightContrast'}==oldgrid
   W,digest,nr=weighted[g['pass']];ex=expected[(tr['campaign'],g['pass'],g['band'])];order=g['orderedScoreReadback'];qm=(W*order['observedPositiveGridMaximum'])*order['observedPositiveGridMaximum']
   assert c['status']=='COMPLETE_DIRECT_WEIGHTED_CONTRAST_NOT_CALIBRATION' and c['rows']==nr and c['usesHoldoutFlux'] is False and c['calibrationEligible'] is False and c['wholeFamilyMaximum'] is None
   assert c['orderedTimeWeightBitsSha256']==digest and c['totalWeightBits']==bits(W)==bits(c['totalWeight'])
   assert c['maximumDiagonalContrastQBits']==bits(qm)==bits(c['maximumDiagonalContrastQ'])==bits(ex['maximum_diagonal_Q'])
   assert c['gridExecutionScopeSha256']==g['gridExecutionScopeSha256'] and c['ordinalScoreSha256']==order['ordinalScoreSha256'] and c['rawGridArchiveIdentitySha256']==order['rawArchive']['identitySha256'] and c['firstMaximumOrdinal']==order['firstMaximumOrdinal']
   raw_words+=ex['grid_ordinals']
   records.append({'pass':g['pass'],'band':g['band'],'ordinals':ex['grid_ordinals'],'direct_weight_bits_exact':True,'ordered_weight_digest_exact':True,'Q_bits_exact':True,'old_grid_unchanged_except_research_field':True,'Q':qm})
  all_records.append({'scope':tr['campaign'],'records':records,'decision':tr['workerScientificDecision'],'endpoint_status':tr['terminalFamilyEndpoint']['status'],'endpoint_reasons':tr['terminalFamilyEndpoint']['reasons'],'resume_exact_verified_by_real_test':True,'calibrationEligible':False})
assert raw_counts=={'ordered-grid-v1':6,'ordered-window-counts-v1':6,'native-rank-status-v2':36,'coherent-original-grid-v1':1} and raw_words==29162
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'actual_artifact_sha256':H(p.read_bytes()),'records':all_records,'manifest_records_verified':manifest_count,'old_raw_byte_identical_counts':dict(raw_counts),'raw_grid_words_unchanged':raw_words,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True))
