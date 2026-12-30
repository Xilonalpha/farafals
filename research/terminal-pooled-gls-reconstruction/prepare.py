import ast,collections,hashlib,zipfile,json,pathlib,struct,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
m=ast.parse((R/'terminal-history-binding/verify.py').read_text());pins=ast.literal_eval(next(x.value for x in m.body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in x.targets)))
seen=set();cases={};occ=collections.Counter();unavailable=set()
def walk(data,anc=()):
 if isinstance(data,dict):
  for k,v in data.items():
   if k=='pooledConditionalEvidence':
    if v is None:occ['null']+=1
    elif isinstance(v,dict)and v.get('status')=='UNAVAILABLE_GROUPED_EXPOSURE':
     occ['grouped_unavailable']+=1;unavailable.add(json.dumps(v,sort_keys=True))
    else:
     assert isinstance(v,dict)and 'A'in v and 'B'in v;occ['observed']+=1
     q=next((x for x in reversed(anc+(data,))if isinstance(x.get('dominantTrial'),dict)),None)
     assert q is not None
     c=q['dominantTrial'];clock=[c[z]for z in ('trialPeriodDays','epochBtjd','durationHours')];pn=q['pass'];assert pn==1
     tic=next(int(x['tic'])for x in anc+(data,)if 'tic'in x)
     key=(tic,*clock);case=cases.setdefault(key,{'value':v,'occurrences':0,'archive_sources':set()})
     assert v==case['value'];case['occurrences']+=1;case['archive_sources'].add(a)
   if k=='candidateRawJson'and isinstance(v,str):
    assert H(v.encode())==data['candidateBytesSha256'];walk(json.loads(v),anc+(data,))
   else:walk(v,anc+(data,))
 elif isinstance(data,list):
  for v in data:walk(v,anc)
for a,h in pins.items():
 assert H((R/a).read_bytes())==h
 with zipfile.ZipFile(R/a)as z:
  for f in z.namelist():
   if not f.endswith('.json'):continue
   b=z.read(f);hh=H(b)
   if hh in seen:continue
   seen.add(hh)
   try:walk(json.loads(b))
   except(ValueError,TypeError):pass
assert len(cases)==6 and occ=={'observed':25,'grouped_unavailable':6,'null':3} and len(unavailable)==1
# Exact verified independent FITS and flatten readers.
for f,names,sha in [('audit_sap_depth.py',{'hdus'},'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'),('upstream_physical.py',{'flatten'},'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c')]:
 b=(R/f).read_bytes();assert H(b)==sha
 fns=[n for n in ast.parse(b).body if isinstance(n,ast.FunctionDef)and n.name in names];assert len(fns)==len(names);exec(compile(ast.Module(body=fns,type_ignores=[]),f,'exec'),globals())
raw_archives={15363900:'terminal-white-information/public-terminal-15363900-52339825259.zip',259377017:'public-terminal-259377017-52355857752.zip'}
data={};sources={};payload=bytearray(struct.pack('>i',2))
for di,(tic,name)in enumerate(raw_archives.items()):
 prefix='terminal-output/custody/'if tic==15363900 else f'terminal-output/{tic}/custody/'
 path='actual-app-success.zip'if tic==15363900 else 'exact-app-cumulative-replay/new.zip'
 payload.extend(struct.pack('>i',di))
 with zipfile.ZipFile(R/path)as z,zipfile.ZipFile(R/name)as orig:
  terminal=z.read(prefix+'terminal-receipt.json');r=json.loads(terminal);manifest=json.loads(z.read(prefix+'manifest.json'));assert H(terminal)==manifest['terminalReceiptSha256']
  for side in 'AB':
   prod=next(x for x in r['verifiedProducts']if x['lane']=='FITS_'+side);raw=orig.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256']
   hh=list(hdus(raw));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic)and h['TIMESYS']=='TDB'and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
   dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]])for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
   a=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,s=(a[k].astype(float)for k in('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));ok=(a['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);assert int(ok.sum())==prod['rawCadences']
   t,y,e=flatten((t[ok],f[ok],s[ok]),None);assert len(t)==prod['retainedCadences'];assert np.all(np.diff(t)>0)
   raw=np.column_stack((t,y,e)).astype('>f8').tobytes();data[tic,side]=(t,y,e);sources[tic,side]={'fitsSha256':prod['sha256'],'sector':prod['sector'],'rows':len(t),'words_sha256':H(raw)}
   payload.extend(struct.pack('>ci',side.encode(),len(t)));payload.extend(raw)
payload.extend(struct.pack('>i',len(cases)));out=[]
for i,((tic,p,e,h),case)in enumerate(sorted(cases.items())):
 di=list(raw_archives).index(tic);payload.extend(struct.pack('>ii3d',i,di,p,e,h))
 for side in 'AB':
  x=case['value'][side];assert len(x)==1 and x[0]['sector']==sources[tic,side]['sector']and x[0]['nominalRectangularExposureSeconds']==120 and x[0]['modelParametersEstimated'] is False
  assert len(x[0]['phaseFits'])==12 and all(q['usedRows']==len(data[tic,side][0]) for q in x[0]['phaseFits'])
 out.append({'clock_index':i,'dataset':di,'clock':[p,e,h],'occurrences':case['occurrences'],'archive_sources':sorted(case['archive_sources']),'expected':case['value']})
(P/'LOCAL_INPUT.bin').write_bytes(payload);(P/'LOCAL_EXPECTED.json').write_text(json.dumps({'cases':out,'input_sha256':H(payload),'raw_source_hashes':{str(k):v for k,v in sources.items()},'occurrence_counts':dict(occ)},sort_keys=True,indent=2)+'\n')
print('ACTUAL_NATIVE_FITS_PREPARED',len(cases),sum(len(v[0])for v in data.values()))
