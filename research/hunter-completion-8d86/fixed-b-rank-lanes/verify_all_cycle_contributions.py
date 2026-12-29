#!/usr/bin/env python3
"""Independent per-partition GLS score/variance and leave-one-block replay.
Uses retained exact B input and A seals; not an independent trial population."""
from verify_fixed_b_rank_evidence import HERE,PLAN,INPUT,H,p,k,data,models,phases,exp,profile,trans
import numpy as np
import math,json
if not __debug__:raise RuntimeError('Assertions required')
expected={(target['tic'],q['pass'],q['lane'],q['rank']):q for target in p['targets'] if target['native_cadence_eligible'] for q in target['ranks']}
err={};count=0;leave_count=0;null_left=0;conditional_count=0;null_error=0;null_removed_template=0;null_rank_deficient=0

def close(label,a,b,atol=2e-8,rtol=2e-6):
    assert np.isfinite(a) and np.isfinite(b),(label,a,b)
    err[label]=max(err.get(label,0),abs(a-b));assert np.isclose(a,b,rtol=rtol,atol=atol),(label,a,b)

for row in k['rows']:
    key=(row['tic'],row['pass'],row['lane'],row['rank']);q=expected.pop(key);assert row['seal_sha256']==q['seal_sha256'];t,y,s=data[key[0]]
    period,epoch,duration=q['periodDays'],q['epochBtjd'],q['durationHours']/24
    T=np.column_stack([profile(t,period,epoch+phase*period,duration)for phase in phases]);x=np.column_stack([np.ones(len(t)),t-t[0],-T]);cycle=np.rint((t-epoch)/period).astype(np.int64)
    ids,starts,block_sizes=np.unique(cycle,return_index=True,return_counts=True)
    assert np.all(np.diff(cycle)>=0);ncol=x.shape[1]
    for j,m in enumerate(row['models']):
      assert m['status']=='CONDITIONAL_JOINT_FIT_RETURNED' and m['model']==j
      amp,tau=models[j];pars=(amp,tau,0.);Z=np.column_stack([trans(t,s,x[:,i],pars)[0]for i in range(ncol)]);z=trans(t,s,y,pars)[0]
      beta,_,rank,_=np.linalg.lstsq(Z,z,rcond=None);assert rank==ncol
      G=Z.T@Z;C=np.linalg.inv(G);variance=C[2,2];I=1/variance;norm=math.sqrt(I);w=C[:,2]/variance;g=Z@w;residual=z-Z@beta
      cy=m['fit']['cycleConsistency'];assert cy is not None and len(cy['cycles'])==len(ids)
      close('primary_information',I,cy['primaryInformation'],atol=1e-4);close('primary_score',beta[2]*norm,cy['conditionalPrimaryScore'])
      # Form each block's normal matrix independently and sum surviving blocks,
      # avoiding the Kotlin subtraction of a block from its full matrix.
      Gs=[];rs=[]
      for start,size in zip(starts,block_sizes,strict=True):
        sl=slice(start,start+size);ZB=Z[sl];Gs.append(ZB.T@ZB);rs.append(ZB.T@z[sl])
      Gs=np.array(Gs);rs=np.array(rs);prefixG=np.concatenate([np.zeros((1,ncol,ncol)),np.cumsum(Gs,axis=0)]);suffixG=np.concatenate([np.cumsum(Gs[::-1],axis=0)[::-1],np.zeros((1,ncol,ncol))]);prefixR=np.concatenate([np.zeros((1,ncol)),np.cumsum(rs,axis=0)]);suffixR=np.concatenate([np.cumsum(rs[::-1],axis=0)[::-1],np.zeros((1,ncol))])
      for i,(ident,start,size,f) in enumerate(zip(ids,starts,block_sizes,cy['cycles'],strict=True)):
        count+=1;assert f['cycle']==ident and f['rows']==size;sl=slice(start,start+size);assert f['primaryTemplateRows']==int((T[sl,0]>0).sum())
        gg=g[sl];rawI=gg@gg;h=Z[sl].T@gg;cost=h@C@h;R=gg@residual[sl]/norm;E=rawI*beta[2]/norm;V=(rawI-cost)/I
        close('information_fraction',rawI/I,f['informationFraction']);close('observed_score',E+R,f['observedScore']);close('expected_score',E,f['expectedScore']);close('consistency_residual',R,f['consistencyResidual'])
        if f['conditionalResidualError'] is None:
          assert abs(V)<1e-10,(key,j,ident,V);null_error+=1
        else:
          # Compare variances to avoid unstable sqrt of roundoff at nearly deterministic blocks.
          assert V>=-1e-10;close('conditional_residual_variance',max(V,0),f['conditionalResidualError']**2,atol=1e-9);conditional_count+=1
        Grem=prefixG[i]+suffixG[i+1];rrem=prefixR[i]+suffixR[i+1]
        if f['leaveOneBlockDepth'] is None or f['leaveOneBlockConditionalError'] is None:
          assert f['leaveOneBlockDepth'] is None and f['leaveOneBlockConditionalError'] is None
          # Exact original rank guard after standardized G, on actual remaining rows.
          remain=len(t)-size;diagonal=np.diag(Grem)
          leftover=np.concatenate([T[:start],T[start+size:]],axis=0)
          # If all directly observed rows of a phase were removed, OU innovation
          # tails may retain a nonzero but astronomically tiny column. This
          # does not restore physical template coverage. A standardized Gram
          # alone would hide the vanishing column norm (e.g. 8.3e-155).
          if np.any(np.sum(leftover>0,axis=0)==0):
            null_removed_template+=1
          else:
            if remain>ncol and (diagonal>0).all():
              v=np.sqrt(diagonal);N=Grem/np.outer(v,v)
              try:L=np.linalg.cholesky(N);assert np.min(np.diag(L)**2)<=64*np.spacing(1.)+1e-11,(key,j,ident,np.min(np.diag(L)**2))
              except np.linalg.LinAlgError:pass
            null_rank_deficient+=1
          null_left+=1
        else:
          # A finite reduced fit must also retain at least one directly sampled
          # row for every template; this holds for all observed finite rows.
          assert np.all(np.sum(T>0,axis=0)-np.sum(T[sl]>0,axis=0)>0),(key,j,ident)
          B=np.linalg.solve(Grem,rrem);CC=np.linalg.inv(Grem);assert CC[2,2]>0
          close('leave_one_block_depth',B[2],f['leaveOneBlockDepth'],atol=2e-10);close('leave_one_block_error',math.sqrt(CC[2,2]),f['leaveOneBlockConditionalError'],atol=2e-10);leave_count+=1
assert not expected and count==8124
out={'scope':'INDEPENDENT_CHECK_OF_ALL_KOTLIN_NEAREST_CYCLE_PARTITION_VALUES_NOT_INDEPENDENT_EVENTS_NOT_FAP','plan_sha256':PLAN,'prepared_inputs_sha256':INPUT,'original_Kotlin_json_sha256':H((HERE/'KOTLIN_B_RANKS.json').read_bytes()),'all_partitions':count,'conditional_variance_verified':conditional_count,'conditional_variance_unavailable_consistent':null_error,'leave_one_block_fit_verified':leave_count,'finite_leave_one_block_all_templates_directly_sampled':leave_count,'leave_one_block_unavailable_consistent':null_left,'leave_one_block_missing_direct_template':null_removed_template,'leave_one_block_other_rank_deficiency':null_rank_deficient,'maximum_absolute_differences':err,'fap':None}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
