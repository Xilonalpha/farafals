#!/usr/bin/env python3
"""Independent integrated-trapezoid GLS numerical check on all recorded rank fits.
No FAP, no promotion thresholds, no discovery/refit of timing on B."""
from pathlib import Path
import hashlib,json,math,struct,sys
import numpy as np
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from audit_ou_null_feasibility import trans
H=lambda b:hashlib.sha256(b).hexdigest()
PLAN='d5ec97f0c2883e122f128c47aa118cc56f24eb16ac696aea09fb57635a1f782a';INPUT='4969cfffc612c1c6c5f13265b59e2c388fc45f25064e95d90cc19bccf742a606'
if not __debug__:raise RuntimeError('Assertions required')
planraw=(HERE/'B_RANK_PLAN.json').read_bytes();inpraw=(HERE/'B_INPUTS.json').read_bytes();assert H(planraw)==PLAN and H(inpraw)==INPUT
p=json.loads(planraw);m=json.loads(inpraw);kr=(HERE/'KOTLIN_B_RANKS.json').read_bytes();k=json.loads(kr);assert k['plan_sha256']==PLAN and k['input_sha256']==INPUT and not k['calibrationEligible'] and k['FAP'] is None
exp=p['exposure_days'];phases=p['phase_order'];models=p['models'];data={}
for q in m['inputs']:
 raw=(HERE/q['file']).read_bytes();assert H(raw)==q['B_prepared_sha256'];n=struct.unpack('>i',raw[:4])[0];assert n==q['rows'];data[q['tic']]=np.frombuffer(raw,dtype='>f8',offset=4).reshape(n,3).astype(float).T


def profile(t,period,epoch,duration):
 # Independent analytic antiderivative of piecewise-linear trapezoid;
 # Kotlin uses per-piece clipped midpoint integration rather than antiderivative subtraction.
 x=(t-epoch)-np.rint((t-epoch)/period)*period;r=.15*duration;outer=duration/2;inner=outer-r
 def inte(z):
  out=np.zeros_like(z);m=(z>=-outer)&(z<-inner);out[m]=(z[m]+outer)**2/(2*r);m=(z>=-inner)&(z<=inner);out[m]=r/2+z[m]+inner;m=(z>inner)&(z<outer);out[m]=duration-r-(outer-z[m])**2/(2*r);out[z>=outer]=duration-r
  return out
 return np.clip((inte(x+exp/2)-inte(x-exp/2))/exp,0,1)


def algebra(t,y,s,q,reference):
 period,epoch,duration=q['periodDays'],q['epochBtjd'],q['durationHours']/24
 if duration>=period/4:return 'OUTSIDE_ORIGINAL_JOINT_DURATION_DOMAIN',None
 T=np.column_stack([profile(t,period,epoch+phase*period,duration)for phase in phases]);x=np.column_stack([np.ones(len(t)),t-t[0],-T]);covpars=(reference[0],reference[1],0.)
 # Whitening reproduces exact same stationary OU but separate C innovations implementation;
 # solve by NumPy QR/lstsq rather than Kotlin standardized normal-equation Cholesky.
 if any(not (T[:,i]>0).any() or (T[:,i]>0).all() for i in range(len(phases))):return 'NO_ESTIMABLE_JOINT_FIT',None
 Z=np.column_stack([trans(t,s,x[:,i],covpars)[0]for i in range(x.shape[1])]);z=trans(t,s,y,covpars)[0];beta,_,rank,_=np.linalg.lstsq(Z,z,rcond=None)
 if rank!=x.shape[1]:return 'NO_ESTIMABLE_JOINT_FIT',None
 G=Z.T@Z;C=np.linalg.inv(G);cond=np.linalg.cond(Z);return 'CONDITIONAL_JOINT_FIT_RETURNED',(beta,C,T,cond)


def summary():
 expected={(target['tic'],q['pass'],q['lane'],q['rank']):q for target in p['targets'] if target['native_cadence_eligible'] for q in target['ranks']};assert len(expected)==101
 maxerr={'depth':0.,'error':0.,'contrast':0.,'contrastError':0.,'cycleScore':0.};rows=[];counts={};actual_count=0;coverage_unavailable=0
 for row in k['rows']:
  key=(row['tic'],row['pass'],row['lane'],row['rank']);q=expected.pop(key);assert row['seal_sha256']==q['seal_sha256'];t,y,s=data[key[0]];result=[];assert len(row['models'])==3
  for j,model in enumerate(row['models']):
   assert model['model']==j
   status,est=algebra(t,y,s,q,models[j]);assert model['status']==status,(key,j,model['status'],status)
   counts[status]=counts.get(status,0)+1
   if est is None:assert model['fit'] is None;result.append({'model':j,'status':status});continue
   actual_count+=1;fit=model['fit'];beta,C,T,cond=est;assert fit['rows']==len(t) and len(fit['phases'])==5
   zs=[];contr=[];pcounts=[]
   for h,(phase,f) in enumerate(zip(phases,fit['phases'],strict=True)):
    assert f['phase']==phase
    depth=beta[h+2];err=math.sqrt(C[h+2,h+2]);maxerr['depth']=max(maxerr['depth'],abs(depth-f['signedDepth']));maxerr['error']=max(maxerr['error'],abs(err-f['conditionalError']));assert np.isclose(depth,f['signedDepth'],atol=2e-10,rtol=2e-6) and np.isclose(err,f['conditionalError'],atol=2e-10,rtol=2e-6),(key,j,h,depth,f)
    zs.append(f['signedDepth']/f['conditionalError']);pts=T[:,h]>0
    # exact contact integration numerical boundary; counts checked against original profile
    count=int(pts.sum());assert count==f['templateRows'],(key,j,h,count,f['templateRows'])
    cy=np.rint((t[pts]-(q['epochBtjd']+phase*q['periodDays']))/q['periodDays']).astype(np.int64);_,nums=np.unique(cy,return_counts=True);covered=int((nums>=2).sum());assert covered==f['coveredWindows'],(key,j,h,covered,f['coveredWindows']);pcounts.append(covered)
    if h:
     delta=beta[2]-depth;sd=math.sqrt(C[2,2]+C[h+2,h+2]-2*C[2,h+2]);assert np.isclose(delta,f['primaryMinusControlDepth'],atol=2e-10,rtol=2e-6) and np.isclose(sd,f['differenceConditionalError'],atol=2e-10,rtol=2e-6)
     maxerr['contrast']=max(maxerr['contrast'],abs(delta-f['primaryMinusControlDepth']));maxerr['contrastError']=max(maxerr['contrastError'],abs(sd-f['differenceConditionalError']));contr.append(f['primaryMinusControlDepth']/f['differenceConditionalError'])
   cy=fit['cycleConsistency'];cycle_count=None
   if cy is not None:
    maxerr['cycleScore']=max(maxerr['cycleScore'],abs(cy['conditionalPrimaryScore']-zs[0]),abs(cy['sumObservedScore']-zs[0]));assert np.isclose(cy['sumObservedScore'],zs[0],rtol=1e-8,atol=1e-8)
    assert np.isclose(sum(c['informationFraction'] for c in cy['cycles']),1,rtol=1e-8,atol=1e-8)
    cycle_count=len(cy['cycles'])
   result.append({'model':j,'status':status,'z_by_phase':zs,'primary_minus_control_z':contr,'covered_windows_by_phase':pcounts,'primary_exceeds_every_control_depth':all(x>0 for x in contr),'conditional_primary_z_exceeds_all_control_z':zs[0]>max(zs[1:]),'cycle_partitions':cycle_count,'condition':float(cond)})
  rows.append({'tic':key[0],'pass':key[1],'lane':key[2],'rank':key[3],'seal_sha256':q['seal_sha256'],'models':result})
 assert not expected and sum(counts.values())==303 and actual_count==k['finite'] and k['tested']==303
 # Marginal descriptive summaries only, no thresholds chosen or candidate reranking.
 groups=[]
 for tic in [15363900,259377017]:
  for lane in ['NATIVE','KOTLIN_ALTERNATE']:
   for j in range(3):
    sub=[r['models'][j]for r in rows if r['tic']==tic and r['lane']==lane];finite=[r for r in sub if r['status']=='CONDITIONAL_JOINT_FIT_RETURNED'];groups.append({'tic':tic,'lane':lane,'model':j,'requested':len(sub),'finite':len(finite),'primary_z_range':[min(r['z_by_phase'][0]for r in finite),max(r['z_by_phase'][0]for r in finite)] if finite else None,'max_control_z':max(max(r['z_by_phase'][1:]) for r in finite) if finite else None,'primary_exceeds_all_control_depths':sum(r['primary_exceeds_every_control_depth'] for r in finite),'cycle_consistency_available':sum(r['cycle_partitions'] is not None for r in finite)})
 return {'scope':'ALL_ADMITTED_SEALED_A_RANKS_FIXED_B_NUMERICAL_CUSTODY_NOT_FAP','plan_sha256':PLAN,'kotlin_result_sha256':H(kr),'counts':counts,'maximum_absolute_error':maxerr,'rows':rows,'groups':groups,'excluded_grouped_legacy_ranks':27,'certified_independent_nulls':0,'FAP':None}
if __name__=='__main__':
 out=summary();(HERE/'FIXED_B_RANK_RESULT.json').write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n');print(json.dumps({k:v for k,v in out.items() if k!='rows'},indent=2))
