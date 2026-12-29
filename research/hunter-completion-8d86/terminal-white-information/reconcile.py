"""Reconcile already visited A-only scores to conditional white Δchi-square.
Do not infer a shared sampling law or scientific calibration from common units.
"""
import ast,hashlib,math,json,struct,zipfile,sys,collections
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505',
'upstream_residual_raw.py':'dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d',
'upstream_physical.py':'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c'}
for name,funcs in [('audit_sap_depth.py',{'hdus'}),('upstream_residual_raw.py',{'grouped'}),('upstream_physical.py',{'flatten','mask','prepared','identity'})]:
 raw=(p/name).read_bytes();assert H(raw)==pins[name]
 f=[x for x in ast.parse(raw.decode()).body if isinstance(x,ast.FunctionDef) and x.name in funcs];assert len(f)==len(funcs)
 exec(compile(ast.Module(body=f,type_ignores=[]),name,'exec'))
ledger=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(ledger)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
L=json.loads(ledger);app=p/'exact-app-residual-success.zip';assert H(app.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
inputs=[(15363900,'terminal-white-information/public-terminal-15363900-52339825259.zip','ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322'),(231717326,'public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),(259377017,'public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')]
def bits(x):return struct.pack('>d',x).hex()
def unbits(x):return struct.unpack('>d',bytes.fromhex(x))[0]
def kotlin_gain(data,clock,bins,sr):
 t,y,e=data;P,E,D=clock;W=1/(e*e);tw=math.fsum(W);mean=math.fsum(W*y)/tw
 # Reconstruct the actual rounded start and extent of the selected phase box.
 width=round(D/24/P*bins);assert 0<width<bins
 start=round((E-t[0])/P*bins-width/2)%bins
 assert math.isclose((width/bins)*P*24,D,rel_tol=1e-12,abs_tol=1e-12)
 phase=((start+width*.5)/bins)%1
 assert abs(t[0]+phase*P-E)<1e-10
 cycles=(t-t[0])*(1/P);index=np.minimum(bins-1,((cycles-np.floor(cycles))*bins).astype(int))
 sel=((index-start)%bins)<width
 assert sel.any() and (~sel).any()
 wi=math.fsum(W[sel]);wo=math.fsum(W[~sel])
 mi=math.fsum(W[sel]*y[sel])/wi;mo=math.fsum(W[~sel]*y[~sel])/wo
 direct=(mo-mi)**2*wi*wo/tw
 # Separate direct weighted nested residual sum of squares; no fit on B.
 q0=math.fsum(W*(y-mean)**2);q1=math.fsum(W[sel]*(y[sel]-mi)**2)+math.fsum(W[~sel]*(y[~sel]-mo)**2)
 converted=tw*sr**2
 return {'bins':bins,'start_bin':start,'width_bins':width,'in_count':int(sel.sum()),'in_weight_fraction':wi/tw,'signed_depth_absolute_flux':mo-mi,'conditional_delta_chi2':converted,'direct_two_level_delta_chi2':direct,'direct_residual_difference':q0-q1,'relative_delta_error':abs(direct-converted)/max(abs(converted),1e-300),'residual_absolute_error':abs((q0-q1)-converted)}
rows=[];weights=[]
for tic,name,zsha in inputs:
 orig=p/name;assert H(orig.read_bytes())==zsha,(name,H(orig.read_bytes()))
 root='terminal-output/custody/' if tic==15363900 else f'terminal-output/{tic}/custody/'
 actual=app if tic!=15363900 else p/'actual-app-success.zip'
 if tic==15363900:assert H(actual.read_bytes())=='b7f964e89a220db0db220a22074fbc90fb9bee8978fc4dbda71a700210a3b551'
 with zipfile.ZipFile(actual) as z,zipfile.ZipFile(orig) as o:
  r=json.loads(z.read(root+'terminal-receipt.json'));m=json.loads(z.read(root+'manifest.json'));assert H(z.read(root+'terminal-receipt.json'))==m['terminalReceiptSha256']
  prod=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_A');raw=o.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256'];hh=list(hdus(raw))
  h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
  x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,e=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));ok=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(e)&(e>0);a=(t[ok],f[ok],e[ok]);assert len(a[0])==prod['rawCadences']
  series=grouped(a) if tic==231717326 else flatten(a,None)
  assert len(series[0])==prod['retainedCadences'];pp={1:series}
  if tic==231717326:
   maskrow=next(x['detail'] for x in r['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='RESIDUAL_CONTINUATION');assert maskrow['maskBasis']=='LOCAL_A_EPHEMERIS';q=maskrow['mask'];pp[2]=mask(series,q['periodDays'],q['epochBtjd'],q['durationHours']); assert len(pp[2][0])==maskrow['remainingA']
  got={identity(a):pn for pn,a in pp.items()};expected={j['preparedInputSha256'] for j in m['nativeStatusRosters']};assert set(got)==expected,(tic,got,expected)
  for pn,a in pp.items():
   W=math.fsum(1/(a[2]*a[2]));weights.append({'tic':tic,'pass':pn,'rows':len(a[0]),'input_prepared_sha256':identity(a),'fits_sha256':prod['sha256'],'total_inverse_variance':W})
  reviews={}
  for n in z.namelist():
   if n.startswith(root+'reviews/') and n.endswith('.json'):
    b=z.read(n);h=H(b);assert n.endswith('/'+h+'.json');x=json.loads(b);d=x['diagnostic']
    if x.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':
     assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
    reviews[h]=d
  grids={(g['pass'],g['band']):g for g in r['completedGrids']}
  for v in [x for x in L['rows'] if x['tic']==tic]:
   pn=v['pass'];lane=v['lane'];a=pp[pn];W=math.fsum(1/(a[2]*a[2]));raw=v['A_raw_score'];clock=[unbits(k) for k in v['clock_binary64']]
   result={'tic':tic,'pass':pn,'lane':lane,'rank':v['rank'],'clock_binary64':v['clock_binary64'],'A_score_raw':raw,'total_inverse_variance':W}
   if lane=='NATIVE':
    d=reviews[v['review_sha256']];x=next(x for x in d['astropyBls']['trialOutcomes'] if x['rank']==v['rank']);s=x['discoveryScore'];g=s['geometry'];assert H(x['aSealPayload'].encode())==v['A_seal_sha256'] and s==json.loads(x['aSealPayload'])['row'] and bits(g['logLikelihood'])==bits(raw) and [bits(g[k]) for k in ('periodDays','epochBtjd','durationHours')]==v['clock_binary64']
    depth,err,snr=g['relativeDepth'],g['conditionalDepthError'],g['conditionalSnr'];assert depth>0 and err>0 and math.isclose(depth/err,snr,rel_tol=1e-13)
    # Native likelihood includes only the in-box weighted residual from baseline.
    wi=2*raw/depth**2;wo=W-wi;assert 0<wi<W
    expected_err=math.sqrt(1/wi+1/wo);q=snr**2;direct=depth**2*wi*wo/W
    assert math.isclose(err,expected_err,rel_tol=2e-11) and math.isclose(q,direct,rel_tol=4e-11)
    result.update({'status':'NATIVE_TWO_LEVEL_CONDITIONAL_WHITE_GAIN','conditional_delta_chi2':q,'native_twice_raw_likelihood':2*raw,'ratio_twice_likelihood_to_two_level_gain':2*raw/q,'in_weight_fraction':wi/W,'depth_error_relative_error':abs(err-expected_err)/err,'relative_delta_error':abs(direct-q)/q})
   elif lane=='COHERENT_DIRECT':
    # Separate baseline per A split; reported squared whitened contrast already gain.
    result.update({'status':'COHERENT_TWO_SEPARATE_BASELINES_REPORTED_CONDITIONAL_WHITE_GAIN','conditional_delta_chi2':raw,'independent_fixed_clock_fit_not_performed':True})
   else:
    band={'STANDARD_DIRECT':'STANDARD','SHORT_REVIEW_ONLY':'SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY':'ULTRA_REVIEW_ONLY','DENSE_PHASE_DIRECT':'DENSE_PHASE_REVIEW_ONLY'}.get(lane)
    nb=grids[(pn,band)]['phaseBins'] if band else 256
    result.update({'status':'KOTLIN_TWO_LEVEL_CONDITIONAL_WHITE_GAIN',**kotlin_gain(a,clock,nb,raw)})
    assert result['relative_delta_error']<2e-8 and result['residual_absolute_error']<=max(1e-7,1e-8*result['conditional_delta_chi2']),result
   rows.append(result)
assert len(rows)==140,(len(rows),collections.Counter(x['tic'] for x in rows))
prior=(p/'terminal-white-information/RESULT_TWO.json').read_bytes();assert H(prior)=='b5ae320ca97d8ec89e39059258799d279765bfed8e6d397a040180cb284471b3'
assert [x for x in rows if x['tic']!=15363900]==json.loads(prior)['rows']
print(json.dumps({'scope':'CONDITIONAL_WHITE_GAIN_UNITS_NOT_HOMOGENEOUS_SEARCH_LAW','plan_sha256':H((p/'terminal-white-information/PLAN.json').read_bytes()),'extension_plan_sha256':H((p/'terminal-white-information/EXTENSION_PLAN.json').read_bytes()),'source_sha256':pins,'prepared_inputs':weights,'rows':rows,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,allow_nan=False,indent=2))
