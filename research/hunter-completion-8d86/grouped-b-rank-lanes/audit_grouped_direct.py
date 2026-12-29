"""One previously unscored direct grouped B route; exact prior alias not recalculated."""
from pathlib import Path
import sys,hashlib
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();src=p/'audit_grouped_b_covariance.py';assert H(src.read_bytes())=='f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd';s=src.read_text();exec(s[:s.index('# Synthetic algebra checks')]);exec(s[s.index("app=p/'exact-app-residual-success.zip'"):s.index("result={'scope':'GROUPED_EXPOSURE")]);dp=p/'GROUPED_DIRECT_PLAN.json';assert H(dp.read_bytes())=='fe18a5ae7d1d454c357cc5404506a86800a04b1c9caa224212aa01854980bc8c';dplan=json.loads(dp.read_text());assert len(dplan['rows'])==2 and dplan['source_receipt_sha256']==plan['source_receipt_sha256'];priorraw=(p/'GROUPED_B_RESULT.json').read_bytes();assert H(priorraw)=='57c8d0c2c00c3dee5ed0ad0d3a91443b05215b09303cc34ed7d1782e292b1642';prior=json.loads(priorraw);rows=[];inputs=[]
for q in dplan['rows']:
 pn=q['pass'];a,b,err,groups=pdata[pn]
 if q['exact_previous_geometry_aliases']:
  assert len(q['exact_previous_geometry_aliases'])==1;x=q['exact_previous_geometry_aliases'][0];old=next(v for v in prior['rows'] if (v['pass'],v['lane'],v['rank'])==(x['pass'],x['lane'],x['rank']));assert all(q[k]==x[k] for k in ('periodDays','epochBtjd','durationHours'));rows.append({'pass':pn,'lane':'STANDARD_DIRECT','status':'EXACT_PRIOR_A_CLOCK_AND_B_INPUT_ALIAS_NOT_REEVALUATED','alias':x,'models':old['models']});continue
 period,epoch,duration=q['periodDays'],q['epochBtjd'],q['durationHours']/24;assert 0<duration<period/4;T=np.column_stack([avg_profile(groups,period,epoch+ph*period,duration) for ph in phases]);assert all((T[:,j]>0).any() and not (T[:,j]>0).all() for j in range(5));X=np.column_stack([np.ones(len(a)),a-a[0],-T]);combined=np.column_stack([X,b]);row={'pass':pn,'lane':'STANDARD_DIRECT','status':'NEW_FIXED_A_GROUPED_B_CLOCK','exact_template_rows_by_phase':[int((T[:,j]>0).sum()) for j in range(5)],'models':[]}
 for i,(amp,tau) in enumerate(models):
  (U,dd,w,phi,L),check=check_cov(groups,a,err,amp,tau);S=whiten(combined,U,dd,w,phi);S0=solve_triangular(L,combined,lower=True);f=fit(S[:,:-1],S[:,-1]);f0=fit(S0[:,:-1],S0[:,-1]);assert f is not None and f0 is not None and np.allclose(f[0],f0[0],rtol=1e-8,atol=2e-11) and np.allclose(f[1],f0[1],rtol=1e-8,atol=2e-14);row['models'].append({'model':i,**record(f,T,a,q),'dense_coefficient_max_error':float(np.max(abs(f[0]-f0[0]))),'dense_covariance_max_error':float(np.max(abs(f[1]-f0[1])))})
 rows.append(row);inputs.append(q)
assert len(inputs)==1 and rows[0]['pass']==1 and rows[1]['pass']==2
# Exact same validated Kotlin adapter layout, only one new rank, no duplicate computations.
buf=bytearray(b'GBK1');buf+=struct.pack('>i',len(pdata))
for pn,(c,y,e,g) in pdata.items():
 buf+=struct.pack('>ii',pn,len(c))
 for ci,yi,ei,x in zip(c,y,e,g,strict=True):buf+=struct.pack('>dddi',ci,yi,ei,len(x))+x.astype('>f8').tobytes()
buf+=struct.pack('>i',1);q=inputs[0];buf+=struct.pack('>iiiddd',q['pass'],2,q['rank'],q['periodDays'],q['epochBtjd'],q['durationHours']);(p/'GROUPED_DIRECT_KOTLIN_INPUT.bin').write_bytes(buf)
print(json.dumps({'scope':'GROUPED_DIRECT_B_SCOPE_COMPLETE_FOR_ARCHIVED_INDEX_ROSTER_ATTEMPT_NOT_FULL_FAMILY','plan_sha256':H(dp.read_bytes()),'previous_grouped_result_sha256':H(priorraw),'new_direct_geometries':1,'exact_aliases_reused':1,'kotlin_input_sha256':H(buf),'rows':rows,'protected_access':False,'FAP':None},sort_keys=True,indent=2,allow_nan=False))
