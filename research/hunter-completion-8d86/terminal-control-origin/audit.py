"""Actual per-window attribution of archived hit decisions. No new detection, no change to gate."""
import ast,hashlib,json,math,sys,zipfile,collections,struct
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-control-origin'
raw=(d/'PLAN.json').read_bytes();assert H(raw)=='2b60a318aaf32fab39a276fa5cf76b3d73fbf0b9d879a52ad409e867f85f1f72';plan=json.loads(raw)
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505','upstream_physical.py':'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c','upstream_residual_raw.py':'dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d'}
for name,funcs in [('audit_sap_depth.py',{'hdus'}),('upstream_physical.py',{'flatten','mask','sector','prepared','identity'}),('upstream_residual_raw.py',{'grouped'})]:
 b=(p/name).read_bytes();assert H(b)==pins[name]
 f=[x for x in ast.parse(b.decode()).body if isinstance(x,ast.FunctionDef) and x.name in funcs];assert len(f)==len(funcs);exec(compile(ast.Module(body=f,type_ignores=[]),name,'exec'))
# Copy original sector function and add read-only receipt rows, not a new test.
b=(p/'upstream_physical.py').read_text();f=next(x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name=='sector')
s='\n'.join(b.splitlines()[f.lineno-1:f.end_lineno])+'\n'
s=s.replace('def sector(b,box,phase):','def sector_receipt(b,box,phase):').replace('return 0,0','return 0,0,[]').replace('    hits=0\n','    hits=0;details=[]\n')
a='        hits+=int((drop>=threshold).sum()>=2 and drop.sum()>=3*np.sqrt(variance*corr))\n';assert a in s
s=s.replace(a,'''        hit=int((drop>=threshold).sum()>=2 and drop.sum()>=3*np.sqrt(variance*corr))
        hits+=hit
        details.append((int(j),selected,int(m),hit,float(drop.sum()),float(3*np.sqrt(variance*corr))))
''').replace('return int((n>=2).sum()),hits','return int((n>=2).sum()),hits,details')
exec(compile(s,'exact_sector_plus_event_receipts','exec'))
app=p/'exact-app-residual-success.zip';assert H(app.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
orig_paths={231717326:('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),259377017:('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
def edges(times):
 gap=np.flatnonzero(np.diff(times)>.25)
 return np.concatenate([times[gap],times[gap+1]])
def distance(t,edges):return float(np.min(abs(edges-t))) if len(edges) else None
out=[]
for tic,(name,zsha) in orig_paths.items():
 orig=p/name;assert H(orig.read_bytes())==zsha
 root=f'terminal-output/{tic}/custody/'
 with zipfile.ZipFile(app) as z,zipfile.ZipFile(orig) as o:
  r=json.loads(z.read(root+'terminal-receipt.json'));m=json.loads(z.read(root+'manifest.json'));assert H(z.read(root+'terminal-receipt.json'))==m['terminalReceiptSha256']
  P=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');data=o.read('terminal-output/custody/fits/'+P['sha256']+'.fits');assert H(data)==P['sha256'];hh=list(hdus(data));h=hh[1][0]
  assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
  t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));valid=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
  a=(t[valid],f[valid],s[valid]);assert len(a[0])==P['rawCadences']
  series=grouped(a) if tic==231717326 else flatten(a,None)
  assert len(series[0])==P['retainedCadences'];pp={1:series}
  if tic==231717326:
   mr=next(x['detail'] for x in r['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='RESIDUAL_CONTINUATION');assert mr['maskBasis']=='LOCAL_A_EPHEMERIS';q=mr['mask'];pp[2]=mask(series,q['periodDays'],q['epochBtjd'],q['durationHours']);assert len(pp[2][0])==mr['remainingB']
  finite_t=t[np.isfinite(t)];assert (np.diff(finite_t)>0).all() and (np.diff(a[0])>0).all()
  raw_edges=edges(finite_t);admit_edges=edges(a[0])
  for row in [v for v in plan['rows'] if v['tic']==tic]:
   assert row['B_fits_sha256']==P['sha256'];q=row['clock_P_E_H_depthPpm'];box=dict(zip(('periodDays','epochBtjd','durationHours','depthPpm'),q));p0,E,h0,_=q;B=pp[row['pass']];btime=B[0];phases=[];counts=[];maxcontrol=0
   # Compare against exact nominal catalog event windows in this same B sector,
   # never assume that the catalogue is a null label or causal explanation.
   known=[]
   for ev in row['official_event_clocks']:
    f0=ev['fit'];per=f0['orbitalPeriodDays']['value'];epoch=f0['transitEpochBtjd']['value'];D=f0['transitDurationHours']['value']/48
    dv=btime-epoch;known.append((ev['tce'],abs(dv-per*np.rint(dv/per))<=D))
   for phase in (0,.25,.5,.75):
    covered,hits,events=sector_receipt(B,box,phase);assert (covered,hits)==sector(B,box,phase) and len(events)==covered and sum(x[3] for x in events)==hits
    counts.append([covered,hits]);results=[]
    if phase:maxcontrol=max(maxcontrol,hits)
    for cycle,sel,n,hit,drop,required in events:
     center=E+(phase+cycle)*p0
     # Count all originally recorded finite-time rows in the nominal window,
     # including flags filtered by the photometric engine. CADENCENO and
     # barycentric time are not conflated; all times belong to same star.
     rawsel=np.isfinite(t)&(abs(t-center)<=h0/48)
     rawq=x['QUALITY'][rawsel].astype(np.int64)
     kc=[{'tce':idx,'overlap_retained_rows':int((sel&ks).sum())} for idx,ks in known]
     union=np.logical_or.reduce([ks for _,ks in known])
     hits_known=int((sel&union).sum())
     results.append({'cycle':cycle,'center_btjd':center,'retained_rows':n,'hit':bool(hit),'drop_sum':drop,'required_drop_sum':required,
      'known_union_overlap_rows':hits_known,'known_each_overlap':kc,'raw_window_rows':int(rawsel.sum()),'raw_flagged_rows':int((rawq!=0).sum()),
      'raw_quality_bits':{str(k):int(((rawq&(1<<(k-1)))!=0).sum())for k in (3,4,6,8,13)},
      'nearest_observed_raw_gap_edge_days':distance(center,raw_edges),'nearest_admitted_gap_edge_days':distance(center,admit_edges)})
    phases.append({'phase':phase,'covered':covered,'hits':hits,'events':results})
   assert [counts[0][0],counts[0][1],maxcontrol]==row['expected_primary_and_control_max'],(tic,row['rank'],row['lane'],counts,row['expected_primary_and_control_max'])
   if row['expected_phase_control_counts'] is not None:assert counts[1:]==row['expected_phase_control_counts']
   out.append({k:row[k] for k in ('tic','pass','lane','rank','seal_sha256','review_sha256','B_fits_sha256')}|{'B_rows':len(btime),'B_prepared_sha256':identity(B),'phase_receipts':phases})
assert len(out)==95
summary=[]
for role in ('PRIMARY','CONTROL'):
 e=[x for r in out for phase in r['phase_receipts'] if (phase['phase']==0)==(role=='PRIMARY') for x in phase['events']]
 for hit in (False,True):
  a=[x for x in e if x['hit']==hit]
  summary.append({'role':role,'hit':hit,'event_instances':len(a),'known_overlap_any':sum(x['known_union_overlap_rows']>0 for x in a),'known_overlap_half_or_more':sum(x['known_union_overlap_rows']*2>=x['retained_rows'] for x in a),'raw_gap_edge_within_half_day':sum(x['nearest_observed_raw_gap_edge_days'] is not None and x['nearest_observed_raw_gap_edge_days']<=.5 for x in a),'admitted_gap_edge_within_half_day':sum(x['nearest_admitted_gap_edge_days'] is not None and x['nearest_admitted_gap_edge_days']<=.5 for x in a),'raw_flagged_window_any':sum(x['raw_flagged_rows']>0 for x in a)})
print(json.dumps({'scope':'ACTUAL_ARCHIVED_FIXED_PHASE_HIT_ORIGIN_NOT_CAUSAL_EXCLUSION_OR_CALIBRATION','plan_sha256':H(raw),'source_sha256':pins,'route_instances':len(out),'phase_instances':len(out)*4,'summary':summary,'rows':out,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,allow_nan=False,separators=(',',':')))
