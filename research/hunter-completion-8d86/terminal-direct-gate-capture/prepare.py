"""Rebind 12 already observed direct clocks to their actual, archived B inputs."""
from pathlib import Path
import ast,hashlib,io,json,math,struct,zipfile,sys
import numpy as np
p=Path(sys.argv[1]);here=Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505','upstream_physical.py':'f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c','upstream_residual_raw.py':'dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d'}
for name,funcs in [('audit_sap_depth.py',{'hdus'}),('upstream_physical.py',{'flatten','mask','prepared','identity'}),('upstream_residual_raw.py',{'grouped'})]:
 b=(p/name).read_bytes();assert H(b)==pins[name]
 f=[x for x in ast.parse(b.decode()).body if isinstance(x,ast.FunctionDef) and x.name in funcs];assert len(f)==len(funcs);exec(compile(ast.Module(body=f,type_ignores=[]),name,'exec'))
ledger=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(ledger)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
routes=[x for x in json.loads(ledger)['rows'] if x['rank'] is None];assert len(routes)==12
cases={15363900:('actual-app-success.zip','b7f964e89a220db0db220a22074fbc90fb9bee8978fc4dbda71a700210a3b551','terminal-output/custody/','terminal-white-information/public-terminal-15363900-52339825259.zip','ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322'),231717326:('exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/231717326/custody/','public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),259377017:('exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/259377017/custody/','public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
bits=lambda v:struct.pack('>d',v).hex()
sets=[];spec=[];summary=[]
for tic,(app,ash,root,orig,osh) in cases.items():
 assert H((p/app).read_bytes())==ash and H((p/orig).read_bytes())==osh
 with zipfile.ZipFile(p/app) as z,zipfile.ZipFile(p/orig) as o:
  rb=z.read(root+'terminal-receipt.json');r=json.loads(rb);m=json.loads(z.read(root+'manifest.json'));assert H(rb)==m['terminalReceiptSha256'] and tic==r['tic']
  prod=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');data=o.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(data)==prod['sha256'];hh=list(hdus(data));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
  t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));valid=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
  t,f,s=t[valid],f[valid],s[valid];assert len(t)==prod['rawCadences']
  series=grouped((t,f,s)) if tic==231717326 else flatten((t,f,s),None);assert len(series[0])==prod['retainedCadences']
  pp={1:series}
  if tic==231717326:
   mr=next(x['detail'] for x in r['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='RESIDUAL_CONTINUATION');assert mr['maskBasis']=='LOCAL_A_EPHEMERIS';q=mr['mask'];pp[2]=mask(series,q['periodDays'],q['epochBtjd'],q['durationHours']);assert len(pp[2][0])==mr['remainingB']
  idx={}
  for pn,(tt,yy,ee) in pp.items():
   idx[pn]=len(sets)
   if tic==231717326: rr=np.column_stack([tt,yy,ee,yy,ee]) # raw placeholders unused for grouped ineligible branch
   else:
    assert np.array_equal(tt,t);rr=np.column_stack([tt,yy,ee,f,s])
   sets.append((tic,pn,rr))
  rv={}
  for hh in r['unpromotedEvidenceSha256']:
   body=z.read(next(n for n in z.namelist() if n.startswith(root) and n.endswith('/'+hh+'.json')));assert H(body)==hh;rv[hh]=json.loads(body)
  for v in [x for x in routes if x['tic']==tic]:
   lane=v['lane'];pn=v['pass'];a=rv[v['review_sha256']]['diagnostic'];assert v['B_fits_sha256']==prod['sha256']
   if lane=='COHERENT_DIRECT':
    box=rv[v['A_grid_or_nomination_identity']]['diagnostic'];g=[box[k] for k in ('periodDays','epochBtjd','durationHours','depthPpm')];b=a['heldout']['baseline'];eligible=True;mode=1
   else:
    band={'SHORT_REVIEW_ONLY':'SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY':'ULTRA_REVIEW_ONLY','DENSE_PHASE_DIRECT':'DENSE_PHASE_REVIEW_ONLY','STANDARD_DIRECT':'STANDARD'}[lane]
    box=next(j for j in r['completedGrids'] if j['pass']==pn and j['band']==band);g=[box[k] for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours','winnerDepthPpm')]
    if lane in ('SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY'):b=a['maskedHoldoutEvidence']['baseline'];eligible=True;mode=1
    elif lane=='DENSE_PHASE_DIRECT':b=a;eligible=False;mode=0
    else:
     tr=next((x['detail'] for x in r['analysisLaneTrace']['lanes'] if x['pass']==pn and x['lane']=='STANDARD_FIXED_B_AND_MORPHOLOGY' and x['status']=='NUMERICAL_GATE_RETURNED'),None)
     b=tr if tr is not None else a['dominantFixedBReview'];mode=1 if tr is not None else 0;eligible=tic!=231717326 and pn==1 and mode==1
   assert [bits(x) for x in g[:3]]==v['clock_binary64'],(tic,lane)
   status=b.get('B_status',b.get('status'));covered=b.get('B_covered',b.get('covered'));supported=b.get('B_supported',b.get('supported'));control=b.get('B_controlHits',b.get('control'))
   assert isinstance(covered,int) and isinstance(supported,int) and isinstance(control,int)
   spec.append((idx[pn],mode,eligible,g,status,covered,supported,control))
   summary.append({'tic':tic,'pass':pn,'lane':lane,'B_prepared_sha256':identity(pp[pn]),'mode':'MASKED_BASELINE_REVIEW' if mode else 'DIRECT','expected':[status,covered,supported,control]})
assert len(sets)==4 and len(spec)==12
def utf(s):b=s.encode('ascii');return struct.pack('>H',len(b))+b
out=bytearray(b'DGC1'+struct.pack('>i',len(sets)))
for tic,pn,rr in sets:out+=struct.pack('>qii',tic,pn,len(rr))+rr.astype('>f8').tobytes()
out+=struct.pack('>i',len(spec))
for idx,mode,eligible,g,status,c,s,k in spec:out+=struct.pack('>ii?4d',idx,mode,eligible,*g)+utf(status)+struct.pack('>iii',c,s,k)
(here/'ACTUAL_DIRECT.bin').write_bytes(out);(here/'PREPARED.json').write_text(json.dumps({'scope':'ORIGINAL_12_DIRECT_FIXED_A_CLOCKS','input_sha256':H(out),'datasets':len(sets),'routes':summary},sort_keys=True,indent=2)+'\n');print('12 clocks, input SHA',H(out))
