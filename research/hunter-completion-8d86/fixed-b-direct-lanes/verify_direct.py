#!/usr/bin/env python3
"""Independent numerical readback of all actual direct A nominations on native B timelines."""
from pathlib import Path
import hashlib,json,math,sys
import numpy as np
D=Path(__file__).resolve().parent;sys.path.insert(0,str(D.parent/'fixed-b-rank-lanes'));from verify_fixed_b_rank_evidence import algebra,data,models,phases,trans,profile
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(D/'DIRECT_PLAN.json').read_bytes();assert H(raw)=='733077dfe352c131fb325c62f9b72b3fb13c4f4c2afe8c0f9c0d2f250f7a93ba';p=json.loads(raw);kr=(D/'KOTLIN_DIRECT_B.json').read_bytes();k=json.loads(kr);assert k['plan_sha256']==H(raw) and k['fap'] is None
lookup={(q['tic'],q['lane']):q for q in p['rows']};out=[];err={};ncy=0;left=0;missing=0

def close(m,a,b,atol=2e-8,rtol=2e-6):
 assert np.isfinite(a) and np.isfinite(b);err[m]=max(err.get(m,0.),abs(a-b));assert np.isclose(a,b,rtol=rtol,atol=atol),(m,a,b)

for r in k['rows']:
 q=lookup.pop((r['tic'],r['lane']));assert r['geometry_provenance_sha256']==q['geometry_provenance_sha256'];t,y,s=data[r['tic']];rr=[]
 P,E,d=q['periodDays'],q['epochBtjd'],q['durationHours']/24;cyid=np.rint((t-E)/P).astype(np.int64);ids,starts,sizes=np.unique(cyid,return_index=True,return_counts=True)
 for j,m in enumerate(r['models']):
  status,fit=algebra(t,y,s,q,models[j]);assert status==m['status'] and fit is not None
  beta,C,T,condition=fit;f=m['fit'];Z=np.column_stack([np.ones(len(t)),t-t[0],-T]);pars=(*models[j],0.)
  Z=np.column_stack([trans(t,s,Z[:,i],pars)[0]for i in range(Z.shape[1])]);z=trans(t,s,y,pars)[0];g=Z@(C[:,2]/C[2,2]);res=z-Z@beta;I=1/C[2,2];norm=math.sqrt(I)
  scores=[];contr=[]
  for i,phase in enumerate(f['phases']):
   assert phase['phase']==phases[i];close('depth',beta[i+2],phase['signedDepth'],atol=2e-10);close('error',math.sqrt(C[i+2,i+2]),phase['conditionalError'],atol=2e-10);scores.append(phase['signedDepth']/phase['conditionalError'])
   Tobs=T[:,i]>0;assert int(Tobs.sum())==phase['templateRows'];_,num=np.unique(np.rint((t[Tobs]-E-phases[i]*P)/P),return_counts=True);assert int((num>=2).sum())==phase['coveredWindows']
   if i:
    close('contrast',beta[2]-beta[i+2],phase['primaryMinusControlDepth'],atol=2e-10);close('contrastError',math.sqrt(C[2,2]+C[i+2,i+2]-2*C[2,i+2]),phase['differenceConditionalError'],atol=2e-10);contr.append(phase['primaryMinusControlDepth']/phase['differenceConditionalError'])
  cyc=f['cycleConsistency'];assert cyc and len(cyc['cycles'])==len(ids);close('sum_score',scores[0],cyc['sumObservedScore']);ncol=len(beta)
  Gs=[];rs=[]
  for start,size in zip(starts,sizes,strict=True):
   B=Z[start:start+size];Gs.append(B.T@B);rs.append(B.T@z[start:start+size])
  Gs=np.array(Gs);rs=np.array(rs);prefixG=np.concatenate([np.zeros((1,ncol,ncol)),np.cumsum(Gs,axis=0)]);suffixG=np.concatenate([np.cumsum(Gs[::-1],axis=0)[::-1],np.zeros((1,ncol,ncol))]);prefixR=np.concatenate([np.zeros((1,ncol)),np.cumsum(rs,axis=0)]);suffixR=np.concatenate([np.cumsum(rs[::-1],axis=0)[::-1],np.zeros((1,ncol))])
  for i,(ident,start,size,c)in enumerate(zip(ids,starts,sizes,cyc['cycles'],strict=True)):
   assert c['cycle']==ident and c['rows']==size;sl=slice(start,start+size);assert c['primaryTemplateRows']==int((T[sl,0]>0).sum());ncy+=1
   gB=g[sl];h=Z[sl].T@gB;info=gB@gB;R=gB@res[sl]/norm;E0=info*beta[2]/norm;V=(info-h@C@h)/I
   close('cycle_information',info/I,c['informationFraction']);close('cycle_observed',E0+R,c['observedScore']);close('cycle_expected',E0,c['expectedScore']);close('cycle_residual',R,c['consistencyResidual']);assert c['conditionalResidualError'] is not None;close('conditional_variance',max(V,0),c['conditionalResidualError']**2,atol=1e-9)
   counts=np.sum(T>0,axis=0)-np.sum(T[sl]>0,axis=0)
   if c['leaveOneBlockDepth'] is None:
    assert c['leaveOneBlockConditionalError'] is None and (counts==0).any();missing+=1
   else:
    assert (counts>0).all();G=prefixG[i]+suffixG[i+1];b=prefixR[i]+suffixR[i+1];reduced=np.linalg.solve(G,b);V2=np.linalg.inv(G);close('leave_depth',reduced[2],c['leaveOneBlockDepth'],atol=2e-10);close('leave_error',math.sqrt(V2[2,2]),c['leaveOneBlockConditionalError'],atol=2e-10);left+=1
  rr.append({'model':j,'z_by_phase':scores,'primary_minus_control_z':contr,'cycle_partitions':len(ids),'all_primary_depth_contrasts_positive':all(x>0 for x in contr)})
 out.append({'tic':r['tic'],'lane':r['lane'],'models':rr})
assert not lookup and len(out)==10 and k['finite']==30
final={'scope':'ALL_VISITED_NATIVE_DIRECT_A_CLOCKS_B_JOINT_CONDITIONAL_SCORES_NOT_FAP','plan_sha256':H(raw),'kotlin_raw_sha256':H(kr),'direct_clocks':10,'finite_joint_fits':30,'phase_scores':150,'cycle_partitions_verified_individually':ncy,'leave_one_block_verified':left,'leave_one_block_missing_template':missing,'maximum_absolute_differences':err,'rows':out,'FAP':None}
print(json.dumps(final,sort_keys=True,indent=2,allow_nan=False))
