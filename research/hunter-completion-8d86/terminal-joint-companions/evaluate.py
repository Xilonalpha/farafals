"""Fixed A-only planetary companion templates, original B; posthoc development only."""
import ast,hashlib,itertools,json,math,struct,sys,zipfile
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-joint-companions'
raw=(d/'PLAN.json').read_bytes();assert H(raw)=='58b1ace329ff8d9c9ac6d78702f98f297df1c1a39668dd0d0b9b6dfcfe505b0e';plan=json.loads(raw);exp=120/86400
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505','upstream_physical.py':'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c','upstream_verify_fixed_b.py':'46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67','audit_grouped_b_covariance.py':'f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd'}
for name,funcs in [('audit_sap_depth.py',{'hdus'}),('upstream_physical.py',{'flatten','prepared','identity'}),('upstream_verify_fixed_b.py',{'profile'}),('audit_grouped_b_covariance.py',{'factors','factor_ldl','whiten','fit'})]:
 b=(p/name).read_bytes();assert H(b)==pins[name]
 f=[x for x in ast.parse(b.decode()).body if isinstance(x,ast.FunctionDef) and x.name in funcs];assert len(f)==len(funcs);exec(compile(ast.Module(body=f,type_ignores=[]),name,'exec'))
orig=p/'public-terminal-259377017-52355857752.zip';assert H(orig.read_bytes())=='4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675'
with zipfile.ZipFile(orig) as z:
 data=z.read('terminal-output/custody/fits/'+plan['B_fits_sha256']+'.fits');assert H(data)==plan['B_fits_sha256'];hh=list(hdus(data));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']=='259377017' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
 dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
 t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));valid=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
 t,y,e=flatten((t[valid],f[valid],s[valid]),None);assert len(t)==28918 and identity((t,y,e))==plan['B_prepared_sha256']
P,E,H0,_=plan['local_A_clock'];ics=plan['heldout_window'];u=(t-(E+ics['phase']*P))/P;j=np.floor(u+.5);omit=(j==ics['cycle'])&(u-j>=-H0/(48*P))&(u-j<H0/(48*P));assert int(omit.sum())==ics['retained_rows']==47
base=[(P,E+phase*P,H0/24)for phase in plan['phase_order']]
ev={x['tce']:x['fit'] for x in plan['A_official_events']}
def clock(i,sign=(0,0,0)):
 f=ev[i];k=['orbitalPeriodDays','transitEpochBtjd','transitDurationHours'];a=[f[x]['value']+sg*f[x]['uncertainty']for x,sg in zip(k,sign)];return (a[0],a[1],a[2]/24)
t2,t3=clock(2),clock(3)
cases=[('BASELINE',base,False),('PLUS_TCE2',base+[t2],False),('PLUS_TCE3',base+[t3],False),('PLUS_BOTH',base+[t2,t3],False)]
cases.extend(('BOTH_TCE3_CORNER_'+''.join('P' if v>0 else 'M' for v in sign),base+[t2,clock(3,sign)],False) for sign in itertools.product((-1,1),repeat=3))
cases.append(('PLUS_BOTH_OMIT_CONTROL',base+[t2,t3],True));assert len(cases)==13
refs={};groups={};ix={False:np.arange(len(t)),True:np.flatnonzero(~omit)}
for om,I in ix.items():
 tt=t[I];ss=e[I];groups[om]=(tt,ss)
 for mi,(amp,tau) in enumerate(plan['covariance_models']):
  # Exact previously validated singleton-group OU factorization, use all
  # retained original rows except the fixed explicitly held-out window.
  U,V,D,phi=factors([np.array([v]) for v in tt],tt,ss,amp,tau);dd,w=factor_ldl(U,V,D,phi);refs[(om,mi)]=(U,dd,w,phi)
ledger=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(ledger)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
previous=next(r for r in json.loads(ledger)['rows'] if r['tic']==259377017 and r['lane']=='STANDARD_DIRECT')
out=[];buf=bytearray(b'JCP1');buf+=struct.pack('>i',len(t))+np.column_stack([t,y,e]).astype('>f8').tobytes()+struct.pack('>i',len(cases))
for ci,(name,clocks,om) in enumerate(cases):
 I=ix[om];tt=t[I];yy=y[I];T=np.column_stack([profile(t,p0,e0,h0) for p0,e0,h0 in clocks]);assert np.isfinite(T).all() and (T>=0).all() and (T<=1).all()
 counts=[int((T[I,k]>0).sum()) for k in range(len(clocks))];assert all(0<n<len(I) for n in counts)
 X=np.column_stack([np.ones(len(I)),tt-tt[0],-T[I]]);combined=np.column_stack([X,yy]);res=[]
 for mi in range(3):
  U,dd,w,phi=refs[(om,mi)];S=whiten(combined,U,dd,w,phi);q=fit(S[:,:-1],S[:,-1]);assert q is not None
  beta,C=q;error=np.sqrt(np.diag(C)[2:]);dep=beta[2:];contrast=dep[0]-dep[1:5];cs=np.sqrt(C[2,2]+np.diag(C)[3:7]-2*C[2,3:7]);assert (cs>0).all() and (error>0).all()
  delta=contrast/cs;after=S[:,-1]-S[:,:-1]@beta;loss=math.fsum(after*after)
  old=None
  if name=='BASELINE':
   old=previous['B_models'][mi];assert old['status']=='CONDITIONAL_JOINT_FIT_RETURNED' and old['template_rows']==counts
   assert np.allclose(old['signed_z'],dep/error,rtol=1e-8,atol=1e-8) and np.allclose(old['primary_minus_control_z'],delta,rtol=1e-8,atol=1e-8)
  rec={'covariance_model':mi,'used_rows':len(I),'coefficients':dep.tolist(),'conditional_errors':error.tolist(),'signed_z':(dep/error).tolist(),'primary_minus_control_depth':contrast.tolist(),'primary_minus_control_error':cs.tolist(),'primary_minus_control_z':delta.tolist(),'conditional_weighted_residual_sum_squares':loss,'baseline_covariance':C[:2,:2].tolist()}
  if om:
   # The fit didn't see these raw original control rows. Predict their
   # companion contribution; do not apply a new repeat gate to residuals.
   mask=omit;integrals=T[mask,5:].sum(axis=0);nuis=dep[5:];nuisCov=C[7:,7:];pred=float(integrals@nuis);pe=float(math.sqrt(integrals@nuisCov@integrals))
   B=np.column_stack([np.ones(mask.sum()),t[mask]-tt[0],-T[mask]]);with_=B@beta;without=B[:,:7]@beta[:7]
   rec['omitted_control_prediction']={'rows':int(mask.sum()),'TCE2_profile_integral':float(integrals[0]),'TCE3_profile_integral':float(integrals[1]),'TCE2_predicted_sum':float(integrals[0]*nuis[0]),'TCE3_predicted_sum':float(integrals[1]*nuis[1]),'both_predicted_sum':pred,'conditional_amplitude_prediction_error':pe,'original_gate_drop_sum':ics['original_drop_sum'],'predicted_to_original_gate_drop_ratio':pred/ics['original_drop_sum'],'observed_minus_model_sum_without_companions':float(np.sum(y[mask]-without)),'observed_minus_model_sum_with_companions':float(np.sum(y[mask]-with_))}
  res.append(rec)
 out.append({'case':name,'case_ordinal':ci,'omitted_original_control':om,'template_clocks':[list(a)for a in clocks],'template_rows':counts,'models':res})
 buf+=struct.pack('>ii?',ci,len(clocks),om)+np.asarray(clocks,dtype='>f8').tobytes()
buf+=struct.pack('>didi',P,ics['cycle'],E+ics['phase']*P,47)+struct.pack('>d',H0)
(d/'KOTLIN_INPUT.bin').write_bytes(buf)
print(json.dumps({'scope':'POSTHOC_DEVELOPMENT_JOINT_A_FIXED_COMPANION_B_NO_GATE_CHANGE','plan_sha256':H(raw),'input_sha256':H(buf),'source_sha256':pins,'cases':out,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,allow_nan=False,indent=2))
