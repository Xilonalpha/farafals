import ast,collections,hashlib,zipfile,json,pathlib,struct,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
m=ast.parse((R/'terminal-history-binding/verify.py').read_text());pins=ast.literal_eval(next(x.value for x in m.body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in x.targets)))
seen=set();cases={};occ=0
def walk(data,anc=()):
 global occ
 if isinstance(data,dict):
  for k,v in data.items():
   if k=='transitCoverageReview' and isinstance(v,dict):
    q=next((x for x in reversed(anc+(data,))if isinstance(x.get('dominantTrial'),dict)),None)
    cq=next((x for x in reversed(anc+(data,))if all(z in x for z in ('period','epoch','duration','searchPass'))),None)
    if q is not None:
     clock=[q['dominantTrial'][z]for z in ('trialPeriodDays','epochBtjd','durationHours')];pn=q['pass']
    else:
     assert cq is not None;clock=[cq[z]for z in ('period','epoch','duration')];pn=cq['searchPass']
    tic=next(int(x['tic'])for x in anc+(data,)if 'tic'in x)
    key=(tic,int(pn),*clock);case=cases.setdefault(key,{'value':v,'receipt_occurrences':0,'archive_sources':set()})
    assert case['value']==v
    case['receipt_occurrences']+=1;case['archive_sources'].add(a);occ+=1
   if k=='candidateRawJson' and isinstance(v,str):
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
   except (ValueError,TypeError):pass
assert len(cases)==4 and occ==14
# Exact borrowed independent FITS and preparation readers only.
for f,names,sha in [('audit_sap_depth.py',{'hdus'},'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'),('upstream_residual_raw.py',{'grouped'},'dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d'),('upstream_physical.py',{'flatten','mask'},'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c')]:
 b=(R/f).read_bytes();assert H(b)==sha
 fns=[n for n in ast.parse(b).body if isinstance(n,ast.FunctionDef)and n.name in names];assert len(fns)==len(names);exec(compile(ast.Module(body=fns,type_ignores=[]),f,'exec'),globals())
raw_archives={15363900:'terminal-white-information/public-terminal-15363900-52339825259.zip',231717326:'public-terminal-231717326-52347294161.zip',259377017:'public-terminal-259377017-52355857752.zip'}
data={};source_digests={}
for tic,name in raw_archives.items():
 prefix='terminal-output/custody/' if tic==15363900 else f'terminal-output/{tic}/custody/'
 path='actual-app-success.zip' if tic==15363900 else 'exact-app-cumulative-replay/new.zip'
 with zipfile.ZipFile(R/path)as z,zipfile.ZipFile(R/name)as orig:
  terminal=z.read(prefix+'terminal-receipt.json');r=json.loads(terminal);manifest=json.loads(z.read(prefix+'manifest.json'));assert H(terminal)==manifest['terminalReceiptSha256']
  for prod in r['verifiedProducts']:
   side=prod['lane'][-1];assert side in 'AB';raw=orig.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256']
   hh=list(hdus(raw));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
   dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]])for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
   a=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,s=(a[k].astype(float)for k in('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));ok=(a['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);assert int(ok.sum())==prod['rawCadences']
   series=grouped((t[ok],f[ok],s[ok]))if tic==231717326 else flatten((t[ok],f[ok],s[ok]),None)
   assert len(series[0])==prod['retainedCadences'];data[tic,1,side]=series;source_digests[tic,side]=prod['sha256']
  if tic==231717326:
   q=next(v['detail']['mask']for v in r['analysisLaneTrace']['lanes']if v['pass']==1 and v['lane']=='RESIDUAL_CONTINUATION')
   for side in 'AB':data[tic,2,side]=mask(data[tic,1,side],q['periodDays'],q['epochBtjd'],q['durationHours'])
# Independent vectorized bin and group arithmetic. B uses the same fixed A clock.
def independent(t,p,e,h):
 dur=h/24;off=dur/p;low=.5-off;high=.5+off;width=(high-low)/10
 assert np.all(np.diff(t)>0)
 anchor=e+math.floor((float(t[0])-e)/p)*p;x=t-anchor;fold=x/p;phase=np.fmod(x+.5*p,p)/p
 keep=(phase>low)&(phase<=high);q=phase[keep];bins=np.floor((q-low)/(high-low)*10).astype(int).clip(0,9)
 # Independently ensure exact bin inequalities with original floating point boundary arithmetic.
 bins=np.where((bins>0)&(q<low+bins*width),bins-1,bins);bins=np.where((bins<9)&(q>=low+(bins+1)*width),bins+1,bins)
 counts=np.bincount(bins,minlength=10)
 centered=np.fmod(x,p)/p;centered=np.where(centered<0,centered+1,centered);centered=np.where(centered>.5,centered-1,centered)
 nearest=np.rint(fold).astype(np.int64);rubble=[]
 for k in sorted(set(nearest[np.abs(centered)<.5*off])):
  seq=t[(nearest==k)&(np.abs(centered)<2*off)];gaps=np.diff(seq)
  ratio=float(len(seq)/(4*dur/np.median(gaps)))if len(gaps)else None
  rubble.append({'centerBtjd':anchor+p*int(k),'sampledCadenceCentersWithinTwoDurations':len(seq),'observedToExpectedCadenceRatio':ratio})
 return {'cadences':len(t),'equivalentEpochBtjd':anchor,'phaseCoverage':float((counts>0).sum()/10),'phaseBinCounts':counts.tolist(),'sampledEventsRubble':rubble}
payload=bytearray(struct.pack('>i',len(cases)*2));rows=[]
for i,((tic,pn,p,e,h),case)in enumerate(sorted(cases.items())):
 for side in 'AB':
  t=data[tic,pn,side][0];expected=case['value'][side+'_used'];assert len(t)==expected['cadences']
  got=independent(t,p,e,h)
  assert got==expected,(i,side,got,expected)
  ts=np.ascontiguousarray(t,dtype='>f8').tobytes();payload.extend(struct.pack('>ic3di',i,side.encode(),p,e,h,len(t)));payload.extend(ts)
  rows.append({'case':i,'side':side,'pass':pn,'receipt_occurrences':case['receipt_occurrences'],'archive_sources':sorted(case['archive_sources']),'fits_sha256':source_digests[tic,side],'time_words_sha256':H(ts),'expected':expected})
(P/'LOCAL_INPUT.bin').write_bytes(payload);(P/'LOCAL_EXPECTED.json').write_text(json.dumps({'rows':rows,'input_sha256':H(payload),'unique_cases':len(cases),'receipt_occurrences':occ,'physical_pairs':len(raw_archives)},sort_keys=True,indent=2)+'\n')
print('INDEPENDENT_COVERAGE_ALL_FIELDS_EXACT',len(rows),sum(x['expected']['cadences'] for x in rows))
