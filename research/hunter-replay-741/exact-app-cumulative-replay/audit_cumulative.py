"""Independently audit the new actual application replay against the pinned historical fixture.
No access to protected samples, new FITS, or provider calls. No calibration conclusion."""
import json,zipfile,hashlib,struct,math,sys,collections,pathlib
H=lambda b:hashlib.sha256(b).hexdigest()
oldpath,newpath,expected_head=map(str,sys.argv[1:4])
assert H(pathlib.Path(oldpath).read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
old=zipfile.ZipFile(oldpath);new=zipfile.ZipFile(newpath)
for z in (old,new):assert z.testzip() is None and len(z.namelist())==len(set(z.namelist()))
pins={'231717326':('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),
      '259377017':('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
expected={'231717326':('hunter1|A_BELOW_THRESHOLD',1,0),'259377017':('hunter1|B_CONTROL_ALERT',0,0)}
root=pathlib.Path(oldpath).parent
def read(z,n):return json.loads(z.read(n))
def double(x):return None if x is None else struct.unpack('>d',struct.pack('>q',int(x)))[0]
def eq(a,b):
 if a is None or b is None:return a is b
 if math.isnan(a) or math.isnan(b):return math.isnan(a) and math.isnan(b)
 return struct.pack('>d',a)==struct.pack('>d',b)
def f(x,k):return double(x[k+'Bits'])
def morph(v):
 assert v['calibrationEligible'] is False
 if v['status']!='PARTITION_AND_ESTIMATES_RETURNED':
  assert all(v[k+'Bits'] is None for k in ('oddDepthPpm','evenDepthPpm','oddEvenSigmaDiff','secondaryDepthPpm','secondarySnr','secondaryErrorPpm'))
  assert v['vetoPass'] is False
  return
 base,ref,var=f(v,'baseline'),f(v,'reference'),f(v,'variance')
 assert eq(ref,1+base) and var>=0
 rho=max(0.,min(.9,f(v,'cross')/f(v,'power'))) if f(v,'power')>0.0 else 0.
 assert eq(rho,f(v,'rho')) and eq((1+rho)/(1-rho),f(v,'inflation'))
 def group(k):
  q=v[k];assert q['rows']-q['eligibleRows']==q['groups']-q['eligibleEvents']
  if q['eligibleEvents']<2:
   assert not q['estimable'] and q['error2Bits'] is None
   return None
  avg,scatter,prop=f(q,'average'),f(q,'scatter'),f(q,'propagated')
  drop=base-avg;err=max(scatter,prop)
  assert eq(drop,f(q,'drop')) and eq(err,f(q,'error2'))
  valid=math.isfinite(avg) and math.isfinite(err) and err>0
  assert q['estimable']==valid
  return (drop,err) if valid else None
 o,e,s=map(group,['odd','even','secondary'])
 assert sum(v[k]['rows'] for k in ['odd','even'])==v['primaryRows']
 assert v['secondary']['rows']==v['secondaryRows']
 assert sum(v[k] for k in ['primaryRows','secondaryRows','outsideRows'])==v['orderedRows']
 def ppm(q):
  if q is None:return None
  x=max(q[0],0.0)/ref*1e6
  return x if math.isfinite(x)and x<1e6 else None
 od,ed,sd=map(ppm,[o,e,s]);oe=abs(o[0]-e[0])/math.sqrt(o[1]+e[1]) if o is not None and e is not None and od is not None and ed is not None else None
 sn=se=None
 if s is not None and sd is not None:
  den=math.sqrt(s[1]+f(v,'outsideMeanVariance'));sn=max(0.,s[0])/den;se=den/ref*1e6
  if not math.isfinite(se) or se<=0:se=None
 for k,x in zip(['oddDepthPpm','evenDepthPpm','oddEvenSigmaDiff','secondaryDepthPpm','secondarySnr','secondaryErrorPpm'],[od,ed,oe,sd,sn,se]):assert eq(f(v,k),x),k
 assert v['vetoPass']==(oe is not None and math.isfinite(oe) and 0<=oe<=3 and sn is not None and math.isfinite(sn)and sn<3)
def walk(x):
 if isinstance(x,list):
  for it in x:yield from walk(it)
 elif isinstance(x,dict):
  yield x
  for k,v in x.items():
   if k=='candidateRawJson' and isinstance(v,str):
    assert H(v.encode())==x['candidateBytesSha256'];yield from walk(json.loads(v))
   else:yield from walk(v)
results={}
for t,(rawname,expectedsha) in pins.items():
 rawpath=root/rawname;assert H(rawpath.read_bytes())==expectedsha;raw=zipfile.ZipFile(rawpath)
 prefix=f'terminal-output/{t}/custody/'
 zold,znew=(read(z,prefix+'terminal-receipt.json') for z in (old,new))
 mold,mnew=(read(z,prefix+'manifest.json') for z in (old,new))
 before,after=(read(z,f'terminal-output/{t}/result.json') for z in (old,new))
 assert after['result']=='COMPLETE' and after['actualGradleAppBytecode'] and after['resumedWithoutAdditionalSourceCalls'] and after['exactWriterCommit']==expected_head
 assert after['fullWorkerRunnerExecuted'] and not after['actualWorkManagerDeviceExecuted'] and not after['calibrationEligible']
 assert (after['decision'],after['candidateCountBeforeHistory'],after['preHistoryAlertEligibleCount'])==expected[t]
 assert znew['receiptWriterBuild']['source_exact_git_commit']==expected_head
 assert H(new.read(prefix+'terminal-receipt.json'))==mnew['terminalReceiptSha256']==after['terminalReceiptSha256']
 assert H(new.read(prefix+'manifest.json'))==after['manifestSha256']
 assert not mnew['calibrationEligible'] and mnew['completeFamilyMaximum'] is None
 assert mnew['fitsByFilename']==mold['fitsByFilename']
 assert zold['verifiedProducts']==znew['verifiedProducts']
 for n in ('input-manifest.json','source-receipt.json'):
  assert old.read(f'public-fixture/{t}/{n}')==new.read(f'public-fixture/{t}/{n}')
 seen=set()
 for row in mnew['files']:
  rel=row['path'];assert rel not in seen;seen.add(rel)
  data=raw.read('terminal-output/custody/'+rel) if rel.startswith('fits/') else new.read(prefix+rel)
  assert H(data)==row['sha256'] and len(data)==row['bytes']
  if rel.startswith('reviews/'):assert pathlib.Path(rel).stem==H(data)
 binary_kinds=['ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1']
 binary_count={}
 for k in binary_kinds:
  a={n for n in old.namelist() if n.startswith(prefix+k+'/') and not n.endswith('/')}
  b={n for n in new.namelist() if n.startswith(prefix+k+'/') and not n.endswith('/')}
  assert a==b,(t,k,len(a),len(b))
  assert all(old.read(n)==new.read(n) for n in a),(t,k,'bytes')
  binary_count[k]=len(a)
 # Same exact science decisions and grid values, not comparisons of new receipt fields.
 grid_keys=['band','pass','minimumDays','maximumDays','requestedGridPoints','completedGridPoints','uncensoredBlsSde','maximumBlsSignalResidue','detectionStatus','winnerPeriodDays','winnerEpochBtjd','winnerDurationHours','winnerDepthPpm','spectrumIdentitySha256','gridExecutionScopeSha256']
 assert [{k:g.get(k) for k in grid_keys} for g in zold['completedGrids']]==[{k:g.get(k) for k in grid_keys} for g in znew['completedGrids']]
 assert set(before['sourceCalls'])==set(after['sourceCalls'])
 counts=collections.Counter();routes=set()
 values=[znew]
 for n in new.namelist():
  if n.startswith(prefix+'reviews/') and n.endswith('.json'):values.append(read(new,n))
 for val in values:
  for v in walk(val):
   scope=v.get('scope')
   if scope=='ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP':
    morph(v);counts['morphologyReceiptOccurrences']+=1;routes.add(v['route'])
   elif scope in ('ACTUAL_FIXED_A_GATE_OPERANDS_NOT_FAP','ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP'):
    assert not v['calibrationEligible'] and len(v['phases'])==4;counts['fixedGateReceiptOccurrences']+=1
   elif scope=='ACTUAL_REVIEW_GATE_VISITS_NOT_FAP':counts['splitOrThirdAliasReviewOccurrences']+=1
   elif scope=='GAIA_G_POSITIONAL_PROXY_NOT_CALIBRATION':
    assert not v['calibrationEligible'];counts['gaiaReceiptOccurrences']+=1
    if 'rows' not in v:
     assert v['status'].startswith('UNAVAILABLE_');counts['unavailableGaiaOccurrences']+=1
   elif scope=='ACTUAL_RESIDUAL_TRANSITION_NOT_FAP':
    counts['residualTransitions']+=1
    if t=='231717326':
     exact=read_expected= json.loads((pathlib.Path(__file__).parent.parent/'terminal-residual-capture'/'ARCHIVED_MASK_RECEIPT.json').read_text())
     assert v==exact
 assert counts['morphologyReceiptOccurrences']>2 and counts['fixedGateReceiptOccurrences']>0
 assert counts['residualTransitions']==(1 if t=='231717326' else 0)
 results[t]={'scientificDecision':after['decision'],'gridCount':len(znew['completedGrids']),'unchangedRawArchives':binary_count,
  'resumedWithoutAdditionalSourceCalls':after['resumedWithoutAdditionalSourceCalls'],'receiptOccurrences':dict(counts),'morphologyRoutes':sorted(routes),
  'terminalReceiptSha256':after['terminalReceiptSha256'],'manifestSha256':after['manifestSha256'],'verifiedFiles':len(seen)}
print(json.dumps({'scope':'ACTUAL_CUMULATIVE_WORKER_REGRESSION_NOT_CALIBRATION','oldArtifactSha256':H(pathlib.Path(oldpath).read_bytes()),
 'newArtifactSha256':H(pathlib.Path(newpath).read_bytes()),'exactHead':expected_head,'results':results,'protectedAccess':False,'independentNullsCertified':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
