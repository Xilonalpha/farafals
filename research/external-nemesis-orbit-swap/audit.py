"""Audit the released two-orbit swap on scalar LC columns; NOT pixel-level NEMESIS reproduction."""
import ast,zipfile,hashlib,json,pathlib,numpy as np,struct,types,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'pipeline.py').read_bytes();assert H(raw)=='932628d258be5966ed9547194887fc60b7cd980f834fdffe00ef3456b8ac3857'
tree=(P/'TREE.json').read_bytes();assert H(tree)=='ae1768db702128b46febb3b861ca65e6ad2eae901403a831c19a1d78c958dda5'
tr=json.loads(tree);assert not tr['truncated'] and tr['sha']=='bc7312ecd6785fc98c53fc7351dc2da20df99205' and len(tr['tree'])==51
assert next(x['sha']for x in tr['tree']if x['path']=='src/nemesis_tess/pipeline.py')=='19781ad890e61a8233b9cb540b171665e27b5a02'
names={'scramble_hdu_orbits','TESS_Sector_observation_check'}
fs=[x for x in ast.parse(raw).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(fs)==2;exec(compile(ast.Module(body=fs,type_ignores=[]),'exact_public_orbit_swap','exec'),globals())
sap=(R/'audit_sap_depth.py').read_bytes();assert H(sap)=='0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505';fn=next(x for x in ast.parse(sap).body if isinstance(x,ast.FunctionDef)and x.name=='hdus');exec(compile(ast.Module(body=[fn],type_ignores=[]),'exact_public_fits_reader','exec'),globals())
ledger=(R/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(ledger)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
clocks=[]
for row in json.loads(ledger)['rows']:
 if row['tic']==15363900 and row['lane'] in ('STANDARD_DIRECT','SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY','DENSE_PHASE_DIRECT','COHERENT_DIRECT'):
  clocks.append((row['lane'],*map(lambda x:struct.unpack('>d',bytes.fromhex(x))[0],row['clock_binary64'])))
assert len(clocks)==5
archive=R/'terminal-white-information/public-terminal-15363900-52339825259.zip';assert H(archive.read_bytes())=='ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322'
out=[];lagsets={}
with zipfile.ZipFile(archive)as z:
 for f in z.namelist():
  if not f.endswith('.fits'):continue
  b=z.read(f);assert H(b)==pathlib.Path(f).stem;hh=list(hdus(b));ph,h=hh[0][0],hh[1][0];sec=int(ph['SECTOR']);assert ph['TICID']==h['TICID']=='15363900' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and sec in (10,11)
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
  times=x['TIME'].astype(float);quality=x['QUALITY'].astype(int);q=quality==0;bounds=TESS_Sector_observation_check(SectorNum=sec);mid=(bounds[1]+bounds[2])/2
  a=np.flatnonzero(times<=mid);bb=np.flatnonzero(times>mid);n=min(len(a),len(bb));assert n>0
  perm=np.full(len(times),-1,dtype=int);perm[a[:n]]=bb[:n];perm[bb[:n]]=a[:n];paired=perm>=0;pdst=np.flatnonzero(paired);src=perm[pdst];assert np.array_equal(perm[src],pdst)
  # This is scalar LC data in a one-pixel-shaped memory adapter, not actual TPF/FFI.
  # The exact swap function uses no pixel geometry with verbose=False.
  perflux=[]
  for flux,error in [('SAP_FLUX','SAP_FLUX_ERR'),('PDCSAP_FLUX','PDCSAP_FLUX_ERR')]:
   v=x[flux].astype(np.float32);e=x[error].astype(np.float32);adapter=types.SimpleNamespace(data={'TIME':times.copy(),'QUALITY':quality.copy(),'FLUX':v[:,None,None].copy(),'FLUX_ERR':e[:,None,None].copy()})
   scramble_hdu_orbits([None,adapter],sec,False)
   av=adapter.data['FLUX'][:,0,0];ae=adapter.data['FLUX_ERR'][:,0,0]
   assert np.array_equal(av[pdst],v[src],equal_nan=True) and np.array_equal(ae[pdst],e[src],equal_nan=True)
   assert np.array_equal(adapter.data['TIME'],times,equal_nan=True) and np.array_equal(adapter.data['QUALITY'],quality)
   assert np.isnan(av[~paired & np.isfinite(times)]).all()
   goodv=np.isfinite(v)&np.isfinite(e)&(e>0)&np.isfinite(times)
   adm=goodv&q;newadm=np.isfinite(av)&np.isfinite(ae)&(ae>0)&np.isfinite(times)&q
   perflux.append(dict(flux=flux,original_quality0_finite=int(adm.sum()),new_quality0_finite=int(newadm.sum()),destination_quality0_source_nonzero_finite=int(np.sum(newadm[pdst]&~q[src])),source_quality0_destination_nonzero_finite=int(np.sum(goodv[src]&q[src]&~q[pdst]))))
  # purely timing, no synthetic transit photometry or detector threshold evaluation
  timelag=times[pdst]-times[src];lagsets[sec]=np.abs(timelag);g=[]
  for label,p,epoch,hours in clocks:
   dur=hours/24;oldphase=(times[src]-epoch)/p;newphase=(times[pdst]-epoch)/p
   before=abs(oldphase-np.rint(oldphase))<dur/2/p;after=abs(newphase-np.rint(newphase))<dur/2/p
   both=before&after
   # Compare exact same A-frozen phase window, not a phase-optimized B search.
   g.append(dict(lane=label,source_in_window=int(before.sum()),destination_in_same_window=int(after.sum()),source_window_retained=int(both.sum()),source_window_retained_fraction=float(both.sum()/before.sum())if before.any()else None))
  out.append(dict(sector=sec,rows=len(times),finite_time_rows=int(np.isfinite(times).sum()),first_orbit_rows=len(a),second_orbit_rows=len(bb),paired_rows=len(pdst),finite_unswapped_nan_filled=int(np.sum(~paired&np.isfinite(times))),quality_word_differences=int(np.sum(quality[pdst]!=quality[src])),quality0_discordance=int(np.sum(q[pdst]!=q[src])),lag_abs_days_range=[float(np.min(abs(timelag))),float(np.max(abs(timelag)))],flux=perflux,fixed_clock_geometry=g,fits_sha256=H(b)))
assert len(out)==2
# Geometry-only counterexample at commensurate periods, no sampled flux or tuning.
# With an exact constant shift L, P=L/m exactly preserves phase under either swap.
# Evaluate the actual lag ranges and use only the external 0.5–10 d reported search domain.
candidates=[]
for sec,lag in sorted(lagsets.items()):
 L=float(np.median(lag));periods=[]
 for m in range(math.ceil(L/10),math.floor(L/.6)+1):
  p=L/m;delta=np.abs(lag-np.rint(lag/p)*p)
  periods.append(dict(integer=m,period_days=p,maximum_shift_error_seconds=float(delta.max()*86400)))
 candidates.append(dict(sector=sec,median_abs_lag_days=L,periods=periods,all_within_one_native_120s_cadence=all(x["maximum_shift_error_seconds"]<120 for x in periods)))
# Across two actual sector geometries, enumerate integer ratios in fixed period domain;
# this is NOT a nominated orbital period or a new decision rule.
L1,L2=[x['median_abs_lag_days']for x in candidates];joint=[]
for m in range(math.ceil(L1/10),math.floor(L1/.6)+1):
 for n in range(math.ceil(L2/10),math.floor(L2/.6)+1):
  p=(L1/m+L2/n)/2
  if not .6<=p<=10:continue
  # absolute remainder extrema are checked without relying on midpoint estimate.
  err=[float(np.max(np.abs(lagsets[sec]-np.rint(lagsets[sec]/p)*p))*86400) for sec in (10,11)]
  joint.append((max(err),m,n,p,err))
best=min(joint);geometric=dict(enumerated_pairs=len(joint),minimum_worst_phase_error_seconds=best[0],commensurability_integers=[best[1],best[2]],illustrative_period_days=best[3],per_sector_max_error_seconds=best[4],within_external_30_minute_cadence=best[0]<1800,within_hunter_120_second_cadence=best[0]<120)
print(json.dumps(dict(scope='ACTUAL_NEMESIS_SOURCE_ORBIT_SWAP_ON_PUBLIC_SCALAR_LC_ADAPTER_NOT_PIXEL_PIPELINE_NOT_NULL',source_commit=tr['sha'],source_sha256=H(raw),tree_sha256=H(tree),source_repository_files=51,completed_null_roster_in_tree=False,cases=sorted(out,key=lambda x:x['sector']),single_sector_commensurability=candidates,joint_geometry_counterexample=geometric,protected_access=False,qualified_Hunter_nulls=0,FAP=None),indent=2,sort_keys=True))
