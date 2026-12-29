"""Fixed B-only evaluation of the two pre-frozen alternate A clocks.
Same old three conditional reference noise models and exposure operators.
"""
import ast,hashlib,json,math,struct,sys,zipfile
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-objective-b-pair'
raw=(d/'PLAN.json').read_bytes();assert H(raw)=='2c5f10a082bfd5228bdf9028868c68fc11e14826fff380b97adb6d66f96d9360';plan=json.loads(raw);exp=120/86400
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505',
'upstream_residual_raw.py':'dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d',
'upstream_physical.py':'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c',
'upstream_verify_fixed_b.py':'46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',
'audit_grouped_b_covariance.py':'f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd'}
for name,funcs in [('audit_sap_depth.py',{'hdus'}),('upstream_residual_raw.py',{'grouped'}),('upstream_physical.py',{'flatten','prepared','identity','sector'}),('upstream_verify_fixed_b.py',{'profile'}),('audit_grouped_b_covariance.py',{'factors','factor_ldl','whiten','avg_profile','fit'})]:
 b=(p/name).read_bytes();assert H(b)==pins[name]
 f=[x for x in ast.parse(b.decode()).body if isinstance(x,ast.FunctionDef) and x.name in funcs];assert len(f)==len(funcs);exec(compile(ast.Module(body=f,type_ignores=[]),name,'exec'))
ledger=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(ledger)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
L=json.loads(ledger);app=p/'exact-app-residual-success.zip';assert H(app.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
orig_paths={231717326:('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),259377017:('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
buf=bytearray(b'GBK1');buf+=struct.pack('>i',2);rows=[];cells=[]
for di,q in enumerate(plan['pairs'],1):
 tic=q['tic'];root=f'terminal-output/{tic}/custody/';name,zsha=orig_paths[tic];orig=p/name;assert H(orig.read_bytes())==zsha
 old=next(x for x in L['rows'] if x['tic']==tic and x['pass']==q['pass'] and x['lane']=='NATIVE' and x['rank']==q['rank']);assert old['A_seal_sha256']==q['old_seal_sha256'] and old['B_fits_sha256']==q['B_fits_sha256']
 with zipfile.ZipFile(app) as z,zipfile.ZipFile(orig) as o:
  r=json.loads(z.read(root+'terminal-receipt.json'));m=json.loads(z.read(root+'manifest.json'));assert H(z.read(root+'terminal-receipt.json'))==m['terminalReceiptSha256']
  prod=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');assert prod['sha256']==q['B_fits_sha256'];data=o.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(data)==prod['sha256']
  hh=list(hdus(data));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
  t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));ok=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);t,f,s=t[ok],f[ok],s[ok];assert len(t)==prod['rawCadences']
  if prod['photometricProvenance']['samplingPolicy']=='LEGACY_TIME_GROUPED':
   c,y,e=grouped((t,f,s));stride=max(2,math.ceil(len(t)/3600));edges=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)];gsl=[slice(i,min(i+stride,b)) for a,b in zip(edges,edges[1:]) for i in range(a,b,stride)];mid=np.array([np.add.accumulate(t[g])[-1]/(g.stop-g.start) for g in gsl]);ii=np.searchsorted(mid,c);assert np.array_equal(mid[ii],c);groups=[t[gsl[i]] for i in ii]
  else:
   assert prod['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS'
   c,y,e=flatten((t,f,s),None);groups=[np.array([v]) for v in c]
  assert len(c)==prod['retainedCadences'];assert sum(map(len,groups))==len(t)
  # Reconfirm only the prior integer B checks for these two original clocks,
  # without repeating old continuous fits; this is a B-input identity check.
  body=z.read(root+'reviews/'+old['review_sha256'][:2]+'/'+old['review_sha256']+'.json');assert H(body)==old['review_sha256'];rev=json.loads(body)['diagnostic']
  if 'candidateRawJson' in rev:assert H(rev['candidateRawJson'].encode())==rev['candidateBytesSha256'];rev=json.loads(rev['candidateRawJson'])
  a=next(x for x in rev['astropyBls']['trialOutcomes'] if x['rank']==q['rank']);box=a['box'];assert a['aSealSha256']==q['old_seal_sha256']
  def checks(clock,depth):
   pp,epoch,hours=clock;geo={'periodDays':pp,'epochBtjd':epoch,'durationHours':hours,'depthPpm':depth*1e6}
   return [sector((c,y,e),geo,phase) for phase in (0,.25,.5,.75)]
  previous_counts=checks(q['old_clock'],q['old_depth_relative'])
  assert previous_counts[0]==(box['coveredB'],box['supportedB']) and previous_counts[1:]==[(v['covered'],v['hits']) for v in box['B_phaseControls']]
  new_counts=checks(q['new_clock'],q['new_depth_relative'])
  P,E,h=q['new_clock'];dur=h/24;assert 0<dur<P/4
  T=np.column_stack([avg_profile(groups,P,E+phase*P,dur) for phase in plan['phase_order']]);assert np.isfinite(T).all() and (T>=0).all() and (T<=1).all()
  X=np.column_stack([np.ones(len(c)),c-c[0],-T]);combined=np.column_stack([X,y]);res=[]
  for i,(amp,tau) in enumerate(plan['covariance_models']):
   ncol=7;U,V,D,phi=factors(groups,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi);counts=[int((T[:,j]>0).sum()) for j in range(5)]
   if any(x==0 or x==len(c) for x in counts):
    res.append({'model':i,'status':'NO_ESTIMABLE_JOINT_FIT','template_rows':counts});continue
   S=whiten(combined,U,dd,w,phi);est=fit(S[:,:-1],S[:,-1]);assert est is not None
   beta,cov=est;depth=beta[2:];sd=np.sqrt(np.diag(cov)[2:]);diff=depth[0]-depth[1:];cs=np.sqrt(cov[2,2]+np.diag(cov)[3:]-2*cov[2,3:]);assert (cs>0).all()
   res.append({'model':i,'status':'CONDITIONAL_JOINT_FIT_RETURNED','template_rows':counts,'phase_depth':depth.tolist(),'conditional_error':sd.tolist(),'signed_z':(depth/sd).tolist(),'primary_minus_control_depth':diff.tolist(),'difference_conditional_error':cs.tolist(),'primary_minus_control_z':(diff/cs).tolist()})
  rows.append({'dataset':di,'tic':tic,'old_seal_sha256':q['old_seal_sha256'],'B_fits_sha256':prod['sha256'],'B_prepared_sha256':identity((c,y,e)),'B_rows':len(c),'original_B_integer_checks':[list(x) for x in previous_counts],'alternative_B_integer_checks':[list(x) for x in new_counts],'old_models':old['B_models'],'new_models':res})
  buf+=struct.pack('>ii',di,len(c))
  for ci,yi,ei,g in zip(c,y,e,groups,strict=True):buf+=struct.pack('>dddi',ci,yi,ei,len(g))+g.astype('>f8').tobytes()
  cells.append((di,0,q['rank'],P,E,h))
buf+=struct.pack('>i',len(cells))
for q in cells:buf+=struct.pack('>iiiddd',*q)
assert len(rows)==2;(d/'KOTLIN_INPUT.bin').write_bytes(buf)
print(json.dumps({'scope':'A_ONLY_PRE_FROZEN_B_CONDITIONAL_PAIR_NO_CALIBRATION','plan_sha256':H(raw),'input_sha256':H(buf),'source_sha256':pins,'rows':rows,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,allow_nan=False,indent=2))
