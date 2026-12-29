import json,hashlib,struct,sys,math
from pathlib import Path
import numpy as np
from scipy.stats import rankdata
D=Path(__file__).resolve().parent;ROOT=D.parent.parent;H=lambda b:hashlib.sha256(b).hexdigest();pr=(D/'PLAN.json').read_bytes();assert H(pr)=='64e727a764ea06ddf4b00318cec62f5801897289f7493379aeb3c2a152db04e6';p=json.loads(pr)
sys.path.insert(0,str(D.parent/'cbv-conditional-pilot'));from check_cbv_predictive import hdus,table,cf_checks
from verify_cbv_alignment import verify
allprods={};receipts=[]
for inp in p['inputs']:
 tic,sec=inp['tic'],inp['sector'];path=ROOT/inp['root']/'terminal-output/custody/fits'/(inp['digest']+'.fits');raw,hh=hdus(path,inp['digest']);h=hh[1][0];primary=hh[0][0];assert primary['TICID']==str(tic) and primary['SECTOR']==str(sec) and primary['SIMDATA']=='F' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h.get('BJDREFF','0'))==0
 tab=table(raw,h,hh[1][1]);spec=[]
 for col in p['columns']:
  j=next(j for j in range(1,int(h['TFIELDS'])+1) if h['TTYPE'+str(j)]==col);ct,typ={'D':(82,np.float64),'E':(42,np.float32),'J':(31,np.int32)}[h['TFORM'+str(j)]];spec.append((j,col,ct,typ))
 counts=verify(path,tab,spec);cf=cf_checks(path);assert hh[0][3] and hh[1][3] and [None if x[1]==0 else x[1]==1 for x in cf]==[x[3] for x in hh]
 mask=(tab['QUALITY']==0)&np.isfinite(tab['TIME'])&np.isfinite(tab['PDCSAP_FLUX'])&np.isfinite(tab['PDCSAP_FLUX_ERR'])&(tab['PDCSAP_FLUX_ERR']>0);a=tab[mask];b=(D.parent/'mono-screen-lane'/inp['filename']).read_bytes();assert H(b)==inp['input_sha256'];n=struct.unpack('>i',b[:4])[0];v=np.frombuffer(b,dtype='>f8',offset=4).reshape(n,3);assert np.array_equal(v,np.column_stack([a['TIME'],a['PDCSAP_FLUX'],a['PDCSAP_FLUX_ERR']])) and np.all(np.diff(a['CADENCENO'])>0)
 allprods[tic,sec]=a;receipts.append({'tic':tic,'sector':sec,'camera':int(primary['CAMERA']),'ccd':int(primary['CCD']),'hash':inp['digest'],'rows':len(a),'CFITSIO_verified_fields':counts})
def corr(a,b):
 if len(a)<3 or np.ptp(a)==0 or np.ptp(b)==0:return None
 val=float(np.corrcoef(a,b)[0,1]);direct=float((a-a.mean())@(b-b.mean())/np.sqrt(((a-a.mean())@(a-a.mean()))*((b-b.mean())@(b-b.mean()))));assert abs(val-direct)<1e-12;return val
features=['PDCSAP_FLUX','SAP_FLUX','SAP_BKG','POS_CORR1','POS_CORR2'];pair_rows=[];blockrows={};one=[]
for sec in (97,98):
 targets=[231717326,259377017];left,right=[allprods[tic,sec] for tic in targets];ids,li,ri=np.intersect1d(left['CADENCENO'],right['CADENCENO'],assume_unique=True,return_indices=True);a,b=left[li],right[ri];assert np.array_equal(a['CADENCENO'],b['CADENCENO']);tt=[z['TIME'].astype(float)-z['TIMECORR'].astype(float) for z in (a,b)];delta=(tt[0]-tt[1])*86400;assert np.max(abs(delta))<=12
 # Independently join exact integral cadence IDs with dictionary, no rounded flux/times.
 inv={int(x):j for j,x in enumerate(right['CADENCENO'])};assert [(i,inv[int(x)]) for i,x in enumerate(left['CADENCENO']) if int(x) in inv]==list(zip(li.tolist(),ri.tolist()))
 # Masks use ORIGINAL separate barycentric time bases and A-only ephemerides.
 exclude=np.zeros(len(ids),bool)
 for tic,z in zip(targets,(a,b)):
  P,E,d=p['A_only_ephemerides'][str(tic)];t=z['TIME'].astype(float);exclude|=abs(t-(E+np.floor((t-E)/P+.5)*P))<d/48
 cut=np.r_[0,np.flatnonzero((np.diff(ids)!=1)|(np.diff(tt[0])>180/86400)|(np.diff(tt[1])>180/86400))+1,len(ids)];segments=list(zip(cut[:-1],cut[1:]));det=[(r['camera'],r['ccd']) for r in receipts if r['sector']==sec];assert len(det)==2
 pair_rows.append({'sector':sec,'detectors':det,'same_detector':det[0]==det[1],'joined':len(ids),'max_spacecraft_time_difference_seconds':float(np.max(abs(delta))),'n_segments':len(segments),'transit_center_masked':int(exclude.sum()),'a_only_coverage_exclusion_not_null':True})
 for N in p['durations']:
  starts=[i for l,r in segments for i in range(l,r-3*N+1,3*N)];starts2=[i for i in starts if not exclude[i:i+3*N].any()];vals={};valid=[]
  for i in starts2:
   blocks=[]
   for z in (a,b):
    g=[]
    for col in features:
     x=z[col][i:i+3*N].astype(float);assert len(x)==3*N
     if not np.isfinite(x).all():v=None
     else:
      fl=(x[:N].mean()+x[2*N:].mean())/2; mid=x[N:2*N].mean()
      if col in ('PDCSAP_FLUX','SAP_FLUX'):
       v=float((mid/fl-1)*1e6) if fl>0 and mid>0 else None
       if v is not None:assert math.isclose(v,float((mid-fl)/fl*1e6),abs_tol=1e-8,rel_tol=1e-10)
      else:v=float(mid-fl)
     g.append(v)
    blocks.append(g)
   if all(v is not None for z in blocks for v in z):valid.append((int(ids[i]),blocks))
  n=len(valid);arr=np.array([v[1] for v in valid],float).reshape(n,2,len(features));assert n>2
  blockrows[sec,N]=arr
  row={'sector':sec,'durationCadences':N,'all_nonoverlapping_triplets':len(starts),'excluded_fixed_transit_overlap':len(starts)-len(starts2),'excluded_invalid_telemetry_or_flux':len(starts2)-n,'paired_blocks':n,'correlations':{col:{'pearson':corr(arr[:,0,j],arr[:,1,j]),'spearman':corr(rankdata(arr[:,0,j]),rankdata(arr[:,1,j]))} for j,col in enumerate(features)},'actual_blocks':[{'cadenceStart':i,'contrasts':z} for i,z in valid]};one.append(row)
transfer=[]
for N in p['durations']:
 for col in ('PDCSAP_FLUX','SAP_FLUX'):
  j=features.index(col);A=blockrows[97,N][:,:,j];B=blockrows[98,N][:,:,j]
  for i in (0,1):
   X=np.column_stack([np.ones(len(A)),A[:,1-i]]);beta=np.linalg.lstsq(X,A[:,i],rcond=None)[0];pred=beta[0]+beta[1]*B[:,1-i];baseline=B[:,i]-A[:,i].mean();after=B[:,i]-pred;before_rms=float(np.sqrt(np.mean(baseline**2)));after_rms=float(np.sqrt(np.mean(after**2)));transfer.append({'durationCadences':N,'column':col,'predictTic':[231717326,259377017][i],'trainingBlocks':len(A),'testBlocks':len(B),'intercept':float(beta[0]),'slope':float(beta[1]),'heldoutBaselineRmsPpm':before_rms,'heldoutPeerRmsPpm':after_rms,'fractionalRmsImprovement':1-after_rms/before_rms})
result={'scope':p['scope'],'planSHA':H(pr),'products':receipts,'alignment':pair_rows,'blocks':one,'A97_to_B98_transfer':transfer,'protectedAccess':False,'calibrationEligible':False,'fap':None}
raw=(json.dumps(result,indent=2,sort_keys=True,allow_nan=False)+'\n').encode();out=D/'RESULT.json';assert not out.exists() or out.read_bytes()==raw;out.write_bytes(raw)
print('original fields',sum(sum(x['CFITSIO_verified_fields'].values()) for x in receipts),'SHA',H(raw)); print(json.dumps(pair_rows));
for r in one:print(r['sector'],r['durationCadences'],r['paired_blocks'],[(k,round(v['pearson'],4) if v['pearson'] is not None else None) for k,v in r['correlations'].items()])
for r in transfer:print(r['durationCadences'],r['column'],r['predictTic'],round(r['fractionalRmsImprovement']*100,3))
