"""Verify actual fixed-A rank and direct gate contrast receipts on exact public FITS."""
import ast,collections as C,hashlib,json,math,pathlib,struct,zipfile
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'B_ACTUAL_PLAN.json').read_bytes());p=P/'public-terminal-worker-52846231023.zip';old=P/'public-terminal-worker-52842120499.zip';assert H(p.read_bytes())==plan['new_artifact_sha256'] and H(old.read_bytes())==plan['old_artifact_sha256']
s=(R/'source-restore/audit_raw.py').read_bytes();assert H(s)==plan['prior_raw_source_sha256'];fns=[n for n in ast.parse(s).body if isinstance(n,ast.FunctionDef)]
# Load the previously verified parser and exact preprocessing, not its execution.
import bisect
exec(compile(ast.Module(body=fns,type_ignores=[]),'prior_verified_raw_fits_functions','exec'),globals())
rawplan=json.loads((R/'source-restore/PLAN.json').read_bytes())
def sb(x):return struct.unpack('>d',struct.pack('>q',int(x)))[0]
def bits(x):return str(struct.unpack('>q',struct.pack('>d',x))[0])
def utf(s):
 b=s.encode('ascii');return struct.pack('>H',len(b))+b
def identity(domain,passn,minp,maxp,grid,rows):
 head=utf('hunter-bls-prefix-v1')+utf(domain)+struct.pack('>iddii',passn,minp,maxp,grid,len(rows))
 return H(head+b''.join(struct.pack('>dd?d',t,y,True,e)for t,y,e in rows))
def canonical(v):return json.dumps(v,sort_keys=True,separators=(',',':'),ensure_ascii=False)
def stripcontrast(v):return {k:x for k,x in v.items()if k!='researchDiagonalContrast'}
def walk(v,gates,ranks):
 if isinstance(v,list):
  for x in v:walk(x,gates,ranks)
 elif isinstance(v,dict):
  if v.get('scope') in ('ACTUAL_FIXED_A_GATE_OPERANDS_NOT_FAP','ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP'):gates.append(v)
  if isinstance(v.get('box'),dict)and v.get('aSealSha256') and 'B_gateWindowEvidence'in v['box']:
   key=v['aSealSha256'];assert H(v['aSealPayload'].encode())==key
   if key in ranks:assert ranks[key]['box']==v['box']
   ranks[key]=v
  for k,x in v.items():walk(json.loads(x)if k=='candidateRawJson'and isinstance(x,str)else x,gates,ranks)
def collect(z,tic):
 pre=f'terminal-output/{tic}/custody/';gates=[];ranks={}
 for n in z.namelist():
  if n==pre+'terminal-receipt.json' or n.startswith(pre+'reviews/'):
   b=z.read(n)
   if '/reviews/'in n:assert H(b)==pathlib.Path(n).stem
   walk(json.loads(b),gates,ranks)
 return gates,ranks
def close(a,b):
 assert math.isfinite(a)and math.isfinite(b);err=abs(a-b)
 assert err<=max(1e-12,plan['relative_numeric_tolerance']*max(abs(a),abs(b))), (a,b,err)
 return err
def check_phases(c,arr):
 assert c['scope']=='FIXED_CLOCK_DIAGONAL_CONTRAST_RESEARCH_V1' and not c['calibrationEligible'] and not c['geometryRefitted'] and c['wholeFamilyMaximum'] is None
 assert c['rows']==len(arr) and c['status']=='FIXED_CLOCK_PHASE_CONTRASTS_RECORDED'
 t,y,e=arr.T;w=1/(e*e);period=sb(c['periodBits']);epoch=sb(c['epochBits']);hours=sb(c['durationHoursBits']);half=hours/(48*period)
 assert [x['percent']for x in c['phases']]==[0,25,50,75]
 out=[]
 for r in c['phases']:
  cyc=(t-(epoch+r['percent']/100*period))/period;frac=cyc-np.floor(cyc+.5);mask=(frac>=-half)&(frac<half);n=int(mask.sum());assert r['insideRows']==n and r['outsideRows']==len(t)-n
  if n==0 or n==len(t):assert r['status']=='UNAVAILABLE_EMPTY_PARTITION';out.append(None);continue
  assert r['status']=='FINITE_CONDITIONAL_CONTRAST';wi=math.fsum(w[mask]);wo=math.fsum(w[~mask]);dep=math.fsum((w*y)[~mask])/wo-math.fsum((w*y)[mask])/wi;var=1/wi+1/wo;q=dep*dep/var
  out.append({f:close(r[f],v)for f,v in [('insideWeight',wi),('outsideWeight',wo),('signedDepth',dep),('conditionalVariance',var),('diagonalContrastQ',q)]})
 return out
out=[];raw_counts=C.Counter();manifest_count=0;raw_words=0
with zipfile.ZipFile(p)as z,zipfile.ZipFile(old)as a:
 assert z.testzip() is None and len(z.namelist())==82
 for aid,sha in rawplan['original_public_artifacts'].items():
  ap=R/'source-restore'/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  tic='231717326'if aid=='18071918422'else '259377017';prefix=f'terminal-output/{tic}/custody/'
  n=prefix+'terminal-receipt.json';rr=z.read(n);tr=json.loads(rr);pr=json.loads(a.read(n))
  assert tr['receiptWriterBuild']['source_exact_git_commit']==plan['new_commit']
  mf=json.loads(z.read(prefix+'manifest.json'));assert H(rr)==mf['terminalReceiptSha256'] and not mf['calibrationEligible']
  sr=json.loads(z.read(f'terminal-output/{tic}/result.json'));assert sr['actualGradleAppBytecode'] and sr['fullWorkerRunnerExecuted'] and not sr['actualWorkManagerDeviceExecuted'] and sr['resumedWithoutAdditionalSourceCalls'] and sr['result']=='COMPLETE' and not sr['calibrationEligible'] and sr['fap'] is None
  inputs={}
  with zipfile.ZipFile(ap)as orig:
   for item in mf['files']:
    fn=item['path'];bb=orig.read('terminal-output/custody/'+fn) if fn.startswith('fits/') else z.read(prefix+fn);assert H(bb)==item['sha256'] and len(bb)==item['bytes'];manifest_count+=1
   for product in tr['verifiedProducts']:
    bb=orig.read('terminal-output/custody/fits/'+product['sha256']+'.fits');assert H(bb)==product['sha256']
    ph,h,pts=read_a(bb);assert ph['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
    rows=flatten(pts,product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS');assert len(rows)==product['retainedCadences'];inputs[(product['lane'],1)]=rows
  assert tr['verifiedProducts']==pr['verifiedProducts'] and tr['completedGrids']==pr['completedGrids']
  for field in ('workerScientificDecision','cursorDisposition','workerCandidateCountBeforeHistory','savedAfterHistoryCount','catalogAlertEligibleAfterHistoryCount','preHistoryOperationalAlertEligibleCount','calibrationEndpointStatus','nullAdjudication','fapStatus','fppStatus','nfppStatus'):
   assert tr[field]==pr[field],field
  for field in ('terminalFamilyEndpoint','operationalBinaryEndpoint'):
   assert tr[field]['status']==pr[field]['status'] and tr[field]['reasons']==pr[field]['reasons'] and tr[field]['calibrationEligible'] is False
  for n in z.namelist():
   if n.startswith(prefix)and any('/'+x+'/'in n for x in ('ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1')):
    assert n in a.namelist()and z.read(n)==a.read(n);raw_counts[n.split('/')[3]]+=1
  for n in a.namelist():
   if n.startswith(prefix)and any('/'+x+'/'in n for x in ('ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1')):assert n in z.namelist()
  for fn in ('input-manifest.json','source-receipt.json','replay-receipt.json'):assert z.read(f'public-fixture/{tic}/{fn}')==a.read(f'public-fixture/{tic}/{fn}')
  masks=[x['detail']['maskResearchEvidence']['maskSequence']for x in tr['analysisLaneTrace']['lanes']if 'maskResearchEvidence'in x.get('detail',{})]
  if masks:
   for lane in ('FITS_A','FITS_B'):inputs[(lane,2)]=mask_rows(inputs[lane,1],masks[0])
  arrays={k:np.asarray(v)for k,v in inputs.items()}
  for g in tr['completedGrids']:
   raw_words+=g['requestedGridPoints']
   if g['band']!='STANDARD':continue
   sc=g['gridExecutionScope'];d=identity('HUNTER_FIXED_RANK_B_V1:'+g['spectrumIdentitySha256'],g['pass'],sb(sc['minimumPeriodBits']),sb(sc['maximumPeriodBits']),sc['requestedGridPoints'],inputs['FITS_B',g['pass']]);assert H(bytes.fromhex(d))==sc['validationSeriesIdentitySha256']
  gates,ranks=collect(z,tic);og,orr=collect(a,tic);assert len(ranks)==len(orr)==(27 if tic=='231717326'else 65);assert C.Counter(canonical(stripcontrast(x))for x in gates)==C.Counter(canonical(x)for x in og)
  errors=C.Counter();counts=C.Counter()
  for seal,x in ranks.items():
   oldx=orr[seal];v=x['box'];q=oldx['box'];assert {**v,'B_gateWindowEvidence':stripcontrast(v['B_gateWindowEvidence'])}==q
   c=v['B_gateWindowEvidence']['researchDiagonalContrast'];g=json.loads(x['aSealPayload'])['row']['geometry'];assert c['periodBits']==bits(g['periodDays'])and c['epochBits']==bits(g['epochBtjd'])and c['durationHoursBits']==bits(g['durationHours'])
   options=[key for key,arr in arrays.items()if key[0]=='FITS_B'and len(arr)==c['rows']];assert len(options)==1
   vals=check_phases(c,arrays[options[0]])
   for m in vals:
    if m is None:counts['rank_empty_phase']+=1
    else:
     counts['rank_finite_phase']+=1
     for k,e in m.items():errors[k]=max(errors[k],e)
  unique_direct={canonical(stripcontrast(g)):g for g in gates if 'route'in g}
  for g in unique_direct.values():
   c=g['researchDiagonalContrast'];route=g['route'];domain=f"HUNTER_FIXED_GATE_RESEARCH_V1:{route}:{g['epochBits']}:{g['durationHoursBits']}:{g['relativeDepthBits']}";pp=sb(g['periodBits']);matches=[]
   for (lane,passn),rows in inputs.items():
    if len(rows)!=g['inputRows']:continue
    for p0 in (1,2):
     if identity(domain,p0,pp,pp,1,rows)==g['inputSeriesSha256']:matches.append((lane,passn,p0))
   if len(matches)==1:
    lane,passn,p0=matches[0];vals=check_phases(c,arrays[lane,passn]);counts['direct_exact_input']+=1
    for m in vals:
     if m is None:counts['direct_empty_phase']+=1
     else:
      counts['direct_finite_phase']+=1
      for k,e in m.items():errors[k]=max(errors[k],e)
   else:counts['direct_unbound_or_nonunique_input']+=1
  out.append({'campaign':tr['campaign'],'rank_count':len(ranks),'gate_occurrences':len(gates),'unique_direct_gates':len(unique_direct),'counts':dict(counts),'max_absolute_differences':dict(errors),'unchanged_decision':tr['workerScientificDecision'],'endpoint_status':tr['terminalFamilyEndpoint']['status'],'actual_resume_verified':True})
assert raw_counts=={'ordered-grid-v1':6,'ordered-window-counts-v1':6,'native-rank-status-v2':36,'coherent-original-grid-v1':1}and raw_words==29162
print(json.dumps({'plan_sha256':H((P/'B_ACTUAL_PLAN.json').read_bytes()),'actual_artifact_sha256':H(p.read_bytes()),'manifest_records_verified':manifest_count,'raw_byte_identical_counts':dict(raw_counts),'raw_grid_words_unchanged':raw_words,'records':out,'FAP':None,'FPP':None,'NFPP':None,'active_production_changes':False,'protected_access':False},indent=2,sort_keys=True))
