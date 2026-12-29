"""Independent exact artifact custody and prior-host comparison; no new photometry computation."""
import zipfile,pathlib,hashlib,json,collections,sys,struct
p=pathlib.Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();head='f04134c907183a4d0bc5fe92af939d977780b3ad'
inputs=[('231717326','public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),('259377017','public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')]
a=p/'exact-app-residual-success.zip';assert H(a.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
cur=zipfile.ZipFile(a);assert cur.testzip() is None and len(cur.namelist())==len(set(cur.namelist()))==79
assert f'SOURCE_GIT_HEAD = "{head}"' in cur.read('public-build-identity.txt').decode();assert 'SOURCE_GIT_STATE = "CLEAN"' in cur.read('public-build-identity.txt').decode()
def rewrite(v,writer,refs):
 if isinstance(v,dict):return {k:writer if k=='receiptWriterBuild' else rewrite(x,writer,refs) for k,x in v.items()}
 if isinstance(v,list):return [rewrite(x,writer,refs) for x in v]
 if isinstance(v,str):return refs.get(v,v)
 return v
out={'scope':'ACTUAL_APP_RESIDUAL_ROUTE_CUSTODY_AND_PRIOR_HOST_COMPARISON_NOT_CALIBRATION','artifact_sha256':H(a.read_bytes()),'actual_app_sha':head,'protected_access':False,'new_photometry_requests':0,'scientific_fap':None,'fpp':None,'nfpp':None,'independent_nulls_certified':0,'cases':{}}
for t,fn,h in inputs:
 f=p/fn;assert H(f.read_bytes())==h;o=zipfile.ZipFile(f);assert o.testzip() is None and len(o.namelist())==len(set(o.namelist()))
 new=f'terminal-output/{t}/custody/';old='terminal-output/custody/'
 m=json.loads(cur.read(new+'manifest.json'));x=json.loads(cur.read(new+'terminal-receipt.json'));result=json.loads(cur.read(f'terminal-output/{t}/result.json'));write=x['receiptWriterBuild'];assert write['source_exact_git_commit']==head and write['source_git_state']=='CLEAN' and write['app_application_id']=='com.syntesys.debug'
 assert result['result']=='COMPLETE' and result['actualGradleAppBytecode'] and result['resumedWithoutAdditionalSourceCalls'] and result['exactWriterCommit']==head and not result['actualWorkManagerDeviceExecuted']
 assert H(cur.read(new+'terminal-receipt.json'))==m['terminalReceiptSha256']==result['terminalReceiptSha256'] and H(cur.read(new+'manifest.json'))==result['manifestSha256']
 orig=json.loads(o.read(old+'terminal-receipt.json'));assert orig['tic']==x['tic']==int(t)
 assert cur.read(f'public-fixture/{t}/input-manifest.json')==o.read('public-fixture/input-manifest.json') and cur.read(f'public-fixture/{t}/source-receipt.json')==o.read('public-fixture/source-receipt.json')
 # Original FITS excluded from new ZIP; materialize from independently pinned old artifact only.
 seen=set();fits=0;total=0
 for row in m['files']:
  path=row['path'];assert path not in seen;seen.add(path)
  if path.startswith('fits/'):
   data=o.read(old+path);fits+=1
  else:data=cur.read(new+path)
  assert len(data)==row['bytes'] and H(data)==row['sha256'],(t,path);total+=len(data)
 assert fits==len(x['verifiedProducts'])==2
 for row in x['verifiedProducts']:
  assert m['fitsByFilename'][row['filename']]==row['sha256'] and 'fits/'+row['sha256']+'.fits' in seen
 # Raw score/count/native/coherent evidence must be byte-identical across old host and actual app.
 kinds=['ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1'];parity={}
 for k in kinds:
  nr={n.removeprefix(new) for n in cur.namelist() if n.startswith(new+k+'/')};pr={n.removeprefix(old) for n in o.namelist() if n.startswith(old+k+'/')};assert nr==pr and all(cur.read(new+n)==o.read(old+n) for n in nr),(t,k);parity[k]=len(nr)
 # Pair original review bodies after exact writer/source replacement and iterative hash reference rebinding.
 def reviews(z,prefix):return {pathlib.Path(n).stem:json.loads(z.read(n)) for n in z.namelist() if n.startswith(prefix+'reviews/') and n.endswith('.json')}
 rv,pv=reviews(cur,new),reviews(o,old);refs={};unmatched=set(pv);available=set(rv)
 while unmatched:
  added=[]
  for ph in sorted(unmatched):
   cand=[nh for nh in available if rewrite(pv[ph],write,refs)==rv[nh]]
   if len(cand)==1:added.append((ph,cand[0]))
  if not added:break
  for ph,nh in added:assert nh in available;refs[ph]=nh;unmatched.remove(ph);available.remove(nh)
 # Fail closed for any remaining differences; record exact top-level keys, not invented equivalence.
 unresolved=[]
 for ph in sorted(unmatched):
  oldrow=rewrite(pv[ph],write,refs)
  cand=[nh for nh in available if rv[nh].get('reviewLane')==oldrow.get('reviewLane') and rv[nh].get('schema')==oldrow.get('schema')]
  unresolved.append({'old_sha':ph,'candidate_differences':{nh:sorted(k for k in set(oldrow)|set(rv[nh]) if oldrow.get(k)!=rv[nh].get(k)) for nh in cand}})
 # Independently adjudicate the only unresolved nested raw-candidate record.
 candidate_delta=None
 if t=='231717326':
  assert len(unmatched)==len(available)==1
  ph=next(iter(unmatched));nh=next(iter(available));previous=pv[ph]['diagnostic'];actual=rv[nh]['diagnostic']
  for v in (previous,actual):assert H(v['candidateRawJson'].encode())==v['candidateBytesSha256']
  pa=json.loads(previous['candidateRawJson']);aa=json.loads(actual['candidateRawJson']);dif=[]
  def descend(a,b,path=''):
   if type(a)!=type(b):dif.append({'path':path,'old':a,'new':b});return
   if isinstance(a,dict):
    for k in sorted(set(a)|set(b)):
     if k not in a or k not in b:dif.append({'path':path+'/'+k,'old':a.get(k),'new':b.get(k)})
     else:descend(a[k],b[k],path+'/'+k)
   elif isinstance(a,list):
    assert len(a)==len(b)
    for j,(u,v) in enumerate(zip(a,b)):descend(u,v,path+'/'+str(j))
   elif a!=b:dif.append({'path':path,'old':a,'new':b})
  descend(pa,aa)
  assert {x['path'] for x in dif}=={'/pixelAndExternalVetting/field/checkedAtMillis','/pixelAndExternalVetting/field/status','/pixelAndExternalVetting/pixels/0/checkedAtMillis','/pixelAndExternalVetting/pixels/1/checkedAtMillis','/reviewedAt'}
  assert next(x for x in dif if x['path'].endswith('/status'))=={'path':'/pixelAndExternalVetting/field/status','old':'UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK','new':'TIC_COORDINATES_UNAVAILABLE'}
  candidate_delta={'old_review_sha256':ph,'new_review_sha256':nh,'raw_candidate_hashes_verified':True,'differences':dif,'semantic_difference_preserved':True,'scientific_field_scope_still_unverified':True}
 else:assert not unmatched and not available
 # Progress envelope checks, including keys re-bound only by previously verified content maps.
 def progress(z,pre):
  h,b=z.read(pre+'research-progress-v1').split(b'\n',1);assert H(b)==h.decode();return json.loads(b)
 po,pn=progress(o,old),progress(cur,new)
 if t=='259377017':
  def progress_rebind(v):
   if isinstance(v,dict):return {refs.get(k,k):progress_rebind(x) for k,x in v.items()}
   if isinstance(v,list):return [progress_rebind(x) for x in v]
   return refs.get(v,v) if isinstance(v,str) else v
  assert progress_rebind(po)==pn
 else:assert po==pn
 masks=[r['detail'] for r in x['analysisLaneTrace']['lanes'] if 'maskBasis' in r.get('detail',{})]
 for mm in masks:
  assert mm['maskBasis'] in ('LOCAL_A_EPHEMERIS','CATALOG_EPHEMERIS')
  for key,number in [('periodBits','periodDays'),('epochBits','epochBtjd'),('durationHoursBits','durationHours')]:assert int(mm['maskBits'][key])==struct.unpack('>Q',struct.pack('>d',mm['mask'][number]))[0]
 grids=[{'pass':g['pass'],'band':g['band'],'periods':g['completedGridPoints'],'cadences':g['discoveryCadences'],'sde':g['uncensoredBlsSde'],'finite_windows':g['windowCountCheckpointEvidence']['finiteInformationWindows'],'mask_count':g['gridExecutionScope']['appliedMaskCount'],'mask_digest':g['gridExecutionScope']['appliedMaskSequenceSha256']} for g in x['completedGrids']]
 assert result['decision']==orig['workerScientificDecision']==x['workerScientificDecision']
 out['cases'][t]={'manifest_entries':len(seen),'manifest_bytes':total,'fits_verified':fits,'source_artifact_sha256':h,'input_manifest_sha256':H(cur.read(f'public-fixture/{t}/input-manifest.json')),'raw_file_parity':parity,'review_equal_after_writer_and_verified_hash_rebinding':len(refs),'review_count':len(rv),'review_ref_rebindings':refs,'review_unresolved':unresolved,'candidate_delta':candidate_delta,'progress_envelope_verified':True,'grid_rows':grids,'lane_count':len(x['analysisLaneTrace']['lanes']),'residual_mask_basis':masks,'campaign':x['campaign'],'decision':x['workerScientificDecision'],'candidate_count_before_history':x['workerCandidateCountBeforeHistory'],'alert_eligible_before_history':x['preHistoryOperationalAlertEligibleCount'],'operational_endpoint_status':x['operationalBinaryEndpoint']['status'],'operational_endpoint_reasons':x['operationalBinaryEndpoint']['reasons'],'scientific_terminal_status':x['terminalFamilyEndpoint']['status'],'scientific_terminal_reasons':x['terminalFamilyEndpoint']['reasons'],'complete_family_maximum':m['completeFamilyMaximum'],'fap':None,'calibration_eligible':False}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
