import ast,zipfile,hashlib,json,pathlib,numpy as np,types,math,tempfile,pandas as pd
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'config.py':'1d57d5740c9569b072e4bcd2b5fb052ea547a3ec01f120eaa8b80feb74e35a53','scripts/00_build_tic_list.py':'a64b0619173928522876b008c287455b342cec9b2684c08377144838f3f84676','scripts/02_generate_trials.py':'992c676c61e5e0d670bc7401841fba4397773d558a87a1db2ba97f3c1a462212','scripts/09_null_analysis.py':'7b84bfe11baa0f14c9fffcb92f46996242b308722504a0d6071d84f65fa17dfb','scripts/03_run_pipeline.py':'af0bbab94e2267747ad942f30cc7c273083e13520a0e36da36cf581762568961','scripts/01_download_lightcurves.py':'556dd31c2583687e9b5985f57b66af513d800e4d46c8552028f73e28173f580b'}
for f,h in pins.items():assert H((P/f).read_bytes())==h
C=types.SimpleNamespace();C.__dict__['__file__']=str(P/'config.py');exec(compile((P/'config.py').read_bytes(),'config','exec'),C.__dict__)
assert C.N_STARS==30 and C.DISPOSITIONS==('CP','KP') and C.TRIALS_PER_CELL==20
src=(P/'scripts/02_generate_trials.py').read_bytes();names={'robust_sigma','load_star_csv','ou_red_noise','apply_gap_blocks','make_one_trial'}
fns=[x for x in ast.parse(src).body if isinstance(x,ast.FunctionDef)and x.name in names];assert len(fns)==5
Path=pathlib.Path;LimbDarkOccultationTable=object
exec(compile(ast.Module(body=fns,type_ignores=[]),'exact_external_null_generator','exec'),globals())
sap=(R/'audit_sap_depth.py').read_bytes();assert H(sap)=='0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'
fn=next(x for x in ast.parse(sap).body if isinstance(x,ast.FunctionDef)and x.name=='hdus');exec(compile(ast.Module(body=[fn],type_ignores=[]),'external_fits_reader','exec'),globals())
known=(R/'terminal-joint-catalog-condition/KNOWN.tsv').read_bytes();assert H(known)=='d3a77634d06ebe66ec3078c63a43f333188bc1ecc90101033c612ef5197332b1'
clocks={231717326:[],259377017:[]}
for line in known.decode().splitlines():
 g,i,p,t,d=line.split();tic=231717326 if g=='2' else (259377017 if g=='4' else None)
 if tic:clocks[tic].append((int(i),float(p),float(t),float(d)/24))
assert [len(x)for x in clocks.values()]==[1,3]
archives=[('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32',231717326),('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675',259377017)]
def stats(x):return {'n':len(x),'positive':sum(v>0 for v in x),'median_ppm':float(np.median(x)),'min_ppm':min(x),'max_ppm':max(x)}
def depth(t,y,p,e,d):
 phase=abs((t-e+p/2)%p-p/2);ins=phase<=d/2;outs=(phase>d/2)&(phase<=d)
 assert ins.any() and outs.any()
 v=float((np.mean(y[outs])-np.mean(y[ins]))*1e6)
 w=(math.fsum(y[outs])/sum(outs)-math.fsum(y[ins])/sum(ins))*1e6
 assert abs(v-w)<1e-8
 return v,int(ins.sum()),int(outs.sum())
result=[]
for name,hash_,tic in archives:
 path=R/name;assert H(path.read_bytes())==hash_
 with zipfile.ZipFile(path) as z:
  for f in z.namelist():
   if not f.endswith('.fits'):continue
   b=z.read(f);assert H(b)==pathlib.Path(f).stem;hh=list(hdus(b));ph,h=hh[0][0],hh[1][0];sec=int(ph['SECTOR']);assert ph['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and int(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and sec in (97,98)
   dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
   t=x['TIME'].astype(float);y=x['PDCSAP_FLUX'].astype(float);err=x['PDCSAP_FLUX_ERR'].astype(float);m=np.isfinite(t)&np.isfinite(y)&np.isfinite(err)&(err>0)&(x['QUALITY']==0)
   with tempfile.TemporaryDirectory() as td:
    csv=Path(td)/'star.csv';pd.DataFrame({'time':t[m],'flux':y[m]}).to_csv(csv,index=False);tt,yy,off=load_star_csv(csv)
   assert np.all(np.diff(tt)>0)
   records={i:{'baseline':[],'noisy':[],'difference':[],'rows_in':[]}for i,_,_,_ in clocks[tic]};n=0
   for ni,noise in enumerate(C.NOISE_LEVELS):
    for gi,gap in enumerate(C.GAP_LEVELS):
     for k in range(C.TRIALS_PER_CELL):
      seed=(C.BASE_SEED*1000003+tic+500000+10000*(ni+1)+1000*(gi+1)+k)&0xffffffff
      tr,yr,meta=make_one_trial(tt,yy,np.random.default_rng(seed),noise,gap,None,null=True);assert meta['is_null']==1 and math.isnan(meta['period_true']) and math.isnan(meta['depth_true'])
      ix=np.searchsorted(tt,tr);assert np.array_equal(tt[ix],tr)
      for i,p,e,d in clocks[tic]:
       v,ni_,no_=depth(tr+off,yy[ix],p,e,d);w,ni2,no2=depth(tr+off,yr,p,e,d);assert (ni_,no_)==(ni2,no2)
       rec=records[i];rec['baseline'].append(v);rec['noisy'].append(w);rec['difference'].append(w-v);rec['rows_in'].append(ni_)
      n+=1
   assert n==80
   r=[]
   for i,p,e,d in clocks[tic]:
    rec=records[i];r.append({'clock':i,'original_depth_ppm':depth(tt+off,yy,p,e,d)[0],'same_retained_base':stats(rec['baseline']),'perturbed':stats(rec['noisy']),'noise_difference':stats(rec['difference']),'central_rows_min':min(rec['rows_in']),'central_rows_max':max(rec['rows_in'])})
   result.append({'public_tic':tic,'sector':sec,'fits_sha256':H(b),'quality0_rows':int(m.sum()),'after_exact_clip':len(tt),'trials':n,'fixed_clocks':r})
assert len(result)==4
print(json.dumps({'scope':'INJECTION_FREE_NULL_GENERATOR_ADAPTER_FIXED_A_KNOWN_CLOCK_NOT_FULL_PIPELINE_NOT_FAP','source_commit':'40aa0b75bf23f14bed13b66c8f3fcba7be1b9ace','source_pins':pins,'results':sorted(result,key=lambda r:(r['public_tic'],r['sector'])),'generator_replicates':320,'distinct_real_products':4,'distinct_hosts':2,'fixed_clock_measurements':640,'external_design_max_distinct_hosts':30,'external_trials_per_host':80,'external_injection_depth_min_ppm':C.DEPTH_MIN*1e6,'external_injection_depth_max_ppm':C.DEPTH_MAX*1e6,'external_hypothetical_iid_zero_exceedance_30_upper_97_5':1-.025**(1/30),'qualified_hunter_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True))
