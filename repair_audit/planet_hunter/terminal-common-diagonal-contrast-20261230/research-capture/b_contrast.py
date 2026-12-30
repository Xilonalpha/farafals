"""Fixed-A, independent diagonal B contrast from authenticated original B bytes."""
import collections as C,hashlib,json,math,pathlib,struct,zipfile
import numpy as np
P=pathlib.Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'B_CONTRAST_PLAN.json').read_bytes());tp=P/'public-terminal-worker-52842120499.zip';assert H(tp.read_bytes())==plan['artifact_sha256']
# Reuse exact prior FITS parser/preprocessing and mask helper, without running old audit.
source=P.parent/'source-restore'/'audit_raw.py';ns={'__file__':str(source)}
exec(source.read_text().split('\nout=[]\n')[0],ns);read_a=ns['read_a'];flatten=ns['flatten'];mask_rows=ns['mask_rows'];fb=ns['fb'];orig=ns['plan']['original_public_artifacts']
def utf(s):
 b=s.encode('ascii');return struct.pack('>H',len(b))+b
def identity(grid,rows):
 domain='HUNTER_FIXED_RANK_B_V1:'+grid['spectrumIdentitySha256'];scope=grid['gridExecutionScope']
 head=utf('hunter-bls-prefix-v1')+utf(domain)+struct.pack('>iddi',grid['pass'],fb(scope['minimumPeriodBits']),fb(scope['maximumPeriodBits']),scope['requestedGridPoints'])+struct.pack('>i',len(rows))
 return H(bytes.fromhex(H(head+b''.join(struct.pack('>dd?d',t,y,True,e)for t,y,e in rows))))
def measure(a,period,epoch,hours,phase):
 t,y,e=a.T;w=1/(e*e);cycle=(t-(epoch+phase*period))/period;frac=cycle-np.floor(cycle+.5);half=hours/(48*period);mask=(frac>=-half)&(frac<half)
 win=math.fsum(w[mask]);wout=math.fsum(w[~mask])
 if win<=0 or wout<=0:return None
 depth=math.fsum(y[~mask]*w[~mask])/wout-math.fsum(y[mask]*w[mask])/win;var=1/win+1/wout;Q=depth*depth/var
 # Compare independent equivalent projected score, tolerance accounts for cancellation.
 overall=math.fsum(y*w)/(win+wout);rhs=math.fsum((overall-y[mask])*w[mask]);Q2=rhs*rhs*(win+wout)/(win*wout)
 assert abs(Q-Q2)<=max(1e-8,1e-9*Q)
 return depth,Q,int(mask.sum())
out=[];total=C.Counter()
with zipfile.ZipFile(tp)as z:
 for aid,sha in orig.items():
  ap=P.parent/'source-restore'/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  tic='231717326' if aid=='18071918422' else '259377017';pre=f'terminal-output/{tic}/custody/';tr=json.loads(z.read(pre+'terminal-receipt.json'));product=next(x for x in tr['verifiedProducts']if x['lane']=='FITS_B')
  with zipfile.ZipFile(ap)as q:b=q.read('terminal-output/custody/fits/'+product['sha256']+'.fits')
  assert H(b)==product['sha256'];ph,h,pts=read_a(b);assert ph['TICID']==h['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
  rows=flatten(pts,product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS');assert len(rows)==product['retainedCadences']
  grids={g['pass']:g for g in tr['completedGrids'] if g['band']=='STANDARD'};masks=[x['detail']['maskResearchEvidence']['maskSequence']for x in tr['analysisLaneTrace']['lanes']if 'maskResearchEvidence'in x.get('detail',{})]
  arrays={}
  for k,g in grids.items():
   res=rows if k==1 else mask_rows(rows,masks[0]);assert len(res)==g['gridExecutionScope']['residualValidationCadences']
   dig=identity(g,res);assert dig==g['gridExecutionScope']['validationSeriesIdentitySha256'],(tic,k,dig,g['gridExecutionScope']['validationSeriesIdentitySha256'])
   arrays[k]=np.asarray(res)
  for n in z.namelist():
   if not n.startswith(pre+'reviews/'):continue
   b=z.read(n);assert H(b)==pathlib.Path(n).stem;r=json.loads(b);d=r['diagnostic']
   if 'candidateRawJson'in d:
    raw=d['candidateRawJson'];assert H(raw.encode())==d['candidateBytesSha256'];d=json.loads(raw);k=1
   else:k=d.get('pass')
   for lane,rs in [('NATIVE',d.get('astropyBls',{}).get('trialOutcomes',[])),('ALTERNATE',d.get('alternateRankOutcomes',[]))]:
    if not rs:continue
    ev=d['astropyBls']['discoveryScoreEvidence']if lane=='NATIVE'else d['alternateDiscoveryScoreEvidence'];assert ev['validationSeriesIdentitySha256']==grids[k]['gridExecutionScope']['validationSeriesIdentitySha256']
    cnt=C.Counter();qs=[];ordered=[]
    for i,x in enumerate(rs,1):
     raw=x['aSealPayload'];assert H(raw.encode())==x['aSealSha256'];s=json.loads(raw);g=s['row']['geometry'];assert s['row']['usesHoldoutFlux']is False and s['rank']==i;ordered.append(s['periodBits'])
     vals=[measure(arrays[k],g['periodDays'],g['epochBtjd'],g['durationHours'],p)for p in (0,.25,.5,.75)];v=vals[0];assert v is not None
     status=x['box'].get('fixedBStatus',x['box'].get('holdoutStatus'));cnt['primary_positive']+=int(v[0]>0);cnt['primary_negative_or_zero']+=int(v[0]<=0)
     cnt['all_three_controls_estimable']+=int(all(v is not None for v in vals[1:]))
     c=max([q[1] for q in vals[1:] if q is not None and q[0]>0],default=0);cnt['some_positive_control_Q_exceeds_positive_primary_Q']+=int(c>(v[1] if v[0]>0 else 0))
     cnt['positive_primary_but_CONTROL_ALERT']+=int(v[0]>0 and status=='CONTROL_ALERT')
     cnt['primary_Q_positive_and_REPEATED']+=int(v[0]>0 and status=='REPEATED');qs.append(v[1] if v[0]>0 else 0)
    assert H('\n'.join(ordered).encode())==ev['orderedRequestedPeriodBitsSha256']
    out.append({'campaign':tr['campaign'],'pass':k,'lane':lane,'actual_B_series_identity_verified':True,'B_rows':len(arrays[k]),'ranks':len(rs),'counts':dict(cnt),'observed_primary_positive_part_Q_max':max(qs)});total.update(cnt)
assert sum(x['ranks']for x in out)==92
print(json.dumps({'plan_sha256':H((P/'B_CONTRAST_PLAN.json').read_bytes()),'actual_B_preparations_exact':3,'fixed_A_rank_boxes':92,'records':out,'aggregate_descriptive_counts':dict(total),'FAP':None,'FPP':None,'NFPP':None,'independent_samples':False,'protected_access':False,'new_provider_requests':0},sort_keys=True,indent=2))
