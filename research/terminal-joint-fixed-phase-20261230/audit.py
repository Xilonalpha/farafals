import ast,collections as C,hashlib,json,math,pathlib,struct,zipfile,bisect
import numpy as np
P=pathlib.Path(__file__).resolve().parent;Q=P.parent;R=Q.parent
H=lambda b:hashlib.sha256(b).hexdigest()
prior=(Q/'verify_b_actual.py').read_bytes()
# Reuse only source-authenticated decoding and identity helpers, without executing previous audit.
assert H(prior)=='0b6fd98de472f2c1b68901033c30cfce4cc34f354cdedc5ca80072c84e690962'
rawsrc=(R/'source-restore/audit_raw.py').read_bytes()
oldplan=json.loads((Q/'B_ACTUAL_PLAN.json').read_bytes());assert H(rawsrc)==oldplan['prior_raw_source_sha256']
exec(compile(ast.Module(body=[x for x in ast.parse(rawsrc).body if isinstance(x,ast.FunctionDef)],type_ignores=[]),'raw_functions','exec'),globals())
exec(compile(ast.Module(body=[x for x in ast.parse(prior).body if isinstance(x,ast.FunctionDef) and x.name in ('sb','bits','utf','identity','canonical','stripcontrast','walk','collect')],type_ignores=[]),'receipt_functions','exec'),globals())
rawplan=json.loads((R/'source-restore/PLAN.json').read_bytes());archive=Q/'public-terminal-worker-52846231023.zip';assert H(archive.read_bytes())==oldplan['new_artifact_sha256']
def eval_one(c,a):
 t,y,e=a.T; w=1/(e*e);p=sb(c['periodBits']);ep=sb(c['epochBits']);h=sb(c['durationHoursBits'])/(48*p)
 phase=np.array([(t-(ep+r/100*p))/p for r in (0,25,50,75)]); frac=phase-np.floor(phase+.5); m=((frac>=-h)&(frac<h)).T
 assert [int(x) for x in m.sum(0)]==[x['insideRows'] for x in c['phases']]
 active=np.flatnonzero((m.sum(0)>0)&(m.sum(0)<len(t))); mask=m[:,active]
 if 0 not in active:return {'status':'PRIMARY_UNAVAILABLE'}
 W=math.fsum(w);win=np.array([math.fsum(w[mm]) for mm in mask.T]); mu=win/W
 centered=mask-mu; gram=centered.T@(centered*w[:,None]); sd=np.sqrt(np.diag(gram)); corr=gram/np.outer(sd,sd)
 # Covariance of marginal dip scores equals Gram normalized, not independent.
 corr_values=corr[np.triu_indices(len(active),1)]
 depm=np.array([c['phases'][int(j)]['signedDepth'] for j in active])
 y0=y-math.fsum(w*y)/W
 rhs=-centered.T@(w*y0)
 assert np.allclose(rhs/np.diag(gram),depm,atol=2e-15,rtol=3e-11)
 # Cell sufficient statistics (no loss of normal equations). Independently compare direct weighted LS.
 code=m@np.array([1,2,4,8]); cells=[]
 for z in range(16):
  idx=code==z
  if idx.any():
   ww=math.fsum(w[idx]);yy=math.fsum((w*y)[idx])/ww
   cells.append((ww,yy,[-float(bool(z&(1<<int(j)))) for j in active]))
 X=np.array([[1]+v[2] for v in cells]);sw=np.sqrt([v[0] for v in cells]);yy=np.array([v[1] for v in cells]);Xw=X*sw[:,None]
 coef,_,rank,sing=np.linalg.lstsq(Xw,yy*sw,rcond=None)
 direct=np.column_stack([np.ones(len(t)),-mask.astype(float)])*np.sqrt(w)[:,None]
 cc,_,rank2,s2=np.linalg.lstsq(direct,y*np.sqrt(w),rcond=None)
 assert rank==rank2
 if rank!=len(active)+1:return {'status':'JOINT_RANK_DEFICIENT','active_phases':len(active),'rank':int(rank)}
 err=float(np.max(np.abs(coef-cc)));assert err<2e-12
 cov=np.linalg.inv(gram); var=1/np.diag(gram);jvar=np.diag(cov)
 pj=float(coef[1]);pm=float(depm[0]);jz=pj/math.sqrt(jvar[0]);mz=pm/math.sqrt(var[0])
 # A profile against three other shifts, not a significance or FAP.
 assert np.max(mask.sum(1))<=1
 # Exact disjoint-group profile: common background excludes all fixed phase boxes.
 bg=~mask.any(1);wb=math.fsum(w[bg]);yb=math.fsum((w*y)[bg])/wb
 dc=np.array([yb-math.fsum((w*y)[mm])/math.fsum(w[mm]) for mm in mask.T]); vc=1/win+1/wb
 assert np.allclose(dc,coef[1:],rtol=0,atol=2e-15) and np.allclose(vc,jvar,rtol=2e-13,atol=0)
 cclosed=-np.sqrt(np.outer(mu,mu)/np.outer(1-mu,1-mu)); np.fill_diagonal(cclosed,1)
 assert np.max(np.abs(cclosed-corr))<3e-14
 res={'closed_form_profile_max_depth_abs_difference':float(np.max(np.abs(dc-coef[1:]))),'closed_form_score_correlation_max_abs_difference':float(np.max(np.abs(cclosed-corr))),'closed_form_variance_max_relative_difference':float(np.max(np.abs(vc-jvar)/vc)),'status':'COMPLETE_FOUR_PHASE' if len(active)==4 else 'PARTIAL_PHASE_COVERAGE',
 'active_phases':len(active),'weighted_overlap_pairs':int((mask.astype(int).T@mask.astype(int))[np.triu_indices(len(active),1)].astype(bool).sum()),
 'score_corr_min':float(corr_values.min()) if corr_values.size else None,'score_corr_max':float(corr_values.max()) if corr_values.size else None,
 'condition_number':float(sing[0]/sing[-1]),'primary_info_ratio':float(var[0]/jvar[0]),'primary_marginal_depth_ppm':pm*1e6,'primary_joint_depth_ppm':pj*1e6,'primary_marginal_z_diagonal':mz,'primary_joint_z_diagonal':jz,'depth_shift_ppm':(pj-pm)*1e6,'max_direct_cell_coef_abs_difference':err,
 'primary_sign_change':bool(pm*pj<0),'marginal_strongest_positive_control':bool(any(depm[1:]/np.sqrt(var[1:])>max(mz,0))),
 'joint_strongest_positive_control':bool(any(coef[2:]/np.sqrt(jvar[1:])>max(jz,0)))}
 return res
out=[]
with zipfile.ZipFile(archive) as z:
 for aid,sha in rawplan['original_public_artifacts'].items():
  ap=R/'source-restore'/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  tic='231717326'if aid=='18071918422'else '259377017';prefix=f'terminal-output/{tic}/custody/'
  tr=json.loads(z.read(prefix+'terminal-receipt.json')); inputs={}
  with zipfile.ZipFile(ap)as orig:
   for product in tr['verifiedProducts']:
    bb=orig.read('terminal-output/custody/fits/'+product['sha256']+'.fits');assert H(bb)==product['sha256']
    ph,h,pts=read_a(bb);assert ph['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
    rows=flatten(pts,product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS');assert len(rows)==product['retainedCadences'];inputs[product['lane'],1]=rows
  masks=[x['detail']['maskResearchEvidence']['maskSequence']for x in tr['analysisLaneTrace']['lanes']if 'maskResearchEvidence'in x.get('detail',{})]
  if masks:
   for lane in ('FITS_A','FITS_B'):inputs[lane,2]=mask_rows(inputs[lane,1],masks[0])
  arrays={k:np.asarray(v) for k,v in inputs.items()}
  for g in tr['completedGrids']:
   if g['band']!='STANDARD':continue
   sc=g['gridExecutionScope'];d=identity('HUNTER_FIXED_RANK_B_V1:'+g['spectrumIdentitySha256'],g['pass'],sb(sc['minimumPeriodBits']),sb(sc['maximumPeriodBits']),sc['requestedGridPoints'],inputs['FITS_B',g['pass']]);assert H(bytes.fromhex(d))==sc['validationSeriesIdentitySha256']
  gates,ranks=collect(z,tic)
  for seal,x in sorted(ranks.items()):
   c=x['box']['B_gateWindowEvidence']['researchDiagonalContrast'];g=json.loads(x['aSealPayload'])['row']['geometry'];assert c['periodBits']==bits(g['periodDays']) and c['epochBits']==bits(g['epochBtjd']) and c['durationHoursBits']==bits(g['durationHours'])
   opts=[k for k,a in arrays.items() if k[0]=='FITS_B' and len(a)==c['rows']];assert len(opts)==1
   out.append({'campaign':tr['campaign'],'kind':'sealed_B_rank','gate_status':x['box']['B_gateWindowEvidence'].get('gateStatus','NOT_DECLARED'),**eval_one(c,arrays[opts[0]])})
  direct={canonical(stripcontrast(g)):g for g in gates if 'route'in g}
  for _,g in sorted(direct.items()):
   r=g['route'];domain=f"HUNTER_FIXED_GATE_RESEARCH_V1:{r}:{g['epochBits']}:{g['durationHoursBits']}:{g['relativeDepthBits']}";pp=sb(g['periodBits'])
   matches=[(lane,n) for (lane,n),rows in inputs.items() if len(rows)==g['inputRows'] for p0 in (1,2) if identity(domain,p0,pp,pp,1,rows)==g['inputSeriesSha256']]
   assert len(matches)==1
   out.append({'campaign':tr['campaign'],'kind':'direct_'+matches[0][0], 'gate_status':g.get('gateStatus'),**eval_one(g['researchDiagonalContrast'],arrays[matches[0]])})
assert len(out)==103
finite=[r for r in out if 'primary_info_ratio'in r]
summary={}
for group,rs in [('all',finite),('sealed_B_rank',[r for r in finite if r['kind']=='sealed_B_rank']),('direct',[r for r in finite if r['kind'].startswith('direct')])]:
 shifts=np.array([r['depth_shift_ppm'] for r in rs]); info=np.array([r['primary_info_ratio'] for r in rs])
 summary[group]={'n':len(rs),'overlapping_template_rows_pairs':sum(r['weighted_overlap_pairs'] for r in rs),'conditional_information_min':float(info.min()),'conditional_information_median':float(np.median(info)),'abs_depth_shift_median_ppm':float(np.median(abs(shifts))),'abs_depth_shift_max_ppm':float(max(abs(shifts))),'primary_sign_changes':sum(r['primary_sign_change'] for r in rs),'control_stronger_marginal':sum(r['marginal_strongest_positive_control']for r in rs),'control_stronger_joint':sum(r['joint_strongest_positive_control']for r in rs),'control_order_changed':sum(r['marginal_strongest_positive_control']!=r['joint_strongest_positive_control']for r in rs),'score_corr_min':min(r['score_corr_min'] for r in rs if r['score_corr_min'] is not None),'score_corr_max':max(r['score_corr_max'] for r in rs if r['score_corr_max'] is not None),'maximum_independent_direct_cell_coef_discrepancy':max(r['max_direct_cell_coef_abs_difference']for r in rs),'closed_form_profile_max_depth_abs_difference':max(r['closed_form_profile_max_depth_abs_difference']for r in rs),'closed_form_score_correlation_max_abs_difference':max(r['closed_form_score_correlation_max_abs_difference']for r in rs),'closed_form_variance_max_relative_difference':max(r['closed_form_variance_max_relative_difference']for r in rs)}
print(json.dumps({'scope':'fixed-clock diagnostic only, two original public hosts','plan_sha256':H((P/'PLAN.json').read_bytes()),'artifact_sha256':H(archive.read_bytes()),'priors_sha256':H(prior),'status_counts':dict(C.Counter(r['status'] for r in out)),'summary':summary,'no_probability':True,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
