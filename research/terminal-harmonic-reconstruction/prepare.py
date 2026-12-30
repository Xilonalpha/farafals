import ast,hashlib,zipfile,json,pathlib,struct,collections,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'public-terminal-259377017-52355857752.zip':'4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675','exact-app-cumulative-replay/new.zip':'723c99ba0769ed1339a648472335999b550783b6f26a593fff28cb3c057d0d18','exact-app-residual-success.zip':'44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'}
receipts={'public-terminal-259377017-52355857752.zip':'e02819dc2a97a3b777375b6842043be6a10f2c2e416cd8c6040046de44948fc5','exact-app-cumulative-replay/new.zip':'a6a09d246c470095f50d2938fc2a02b1ba2e6c5f8249a5928e29681d2157d2cd','exact-app-residual-success.zip':'bc0db68480932b646fc59e17576a32fa2a4c9e5114933dcf441e4acb1f3e0918'}
got=[]
for a,h in pins.items():
 assert H((R/a).read_bytes())==h
 with zipfile.ZipFile(R/a)as z:
  matches=[z.read(n)for n in z.namelist()if n.endswith('.json')and H(z.read(n))==receipts[a]];assert len(matches)==1
  j=json.loads(matches[0]);d=j['diagnostic'];got.append((d['dominantTrial'],d['transitWindowEvidence']['fixedBoxHarmonicReview'],j['receiptWriterBuild']))
clock,review,_=got[0];assert all(c==clock and v==review for c,v,_ in got)
assert review['method']=='ASTROPY_8_0_3_BLS_COMPUTE_STATS_HARMONIC' and all(len(review[s])==1 for s in('A','B'))
p,e,d=[clock[k]for k in('trialPeriodDays','epochBtjd','durationHours')];d/=24
# Exact verified preexisting public FITS binary reader.
source=(R/'audit_sap_depth.py').read_bytes();assert H(source)=='0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'
fns=[n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef)and n.name=='hdus'];assert len(fns)==1;exec(compile(ast.Module(body=fns,type_ignores=[]),'pinned-fits-reader','exec'),globals())
rows=[];payload=bytearray(struct.pack('>i',2));summ=[]
with zipfile.ZipFile(R/next(iter(pins)))as z:
 for side in 'AB':
  rec=review[side][0];sha=rec['fitsSha256'];fit=rec['fit'];name=next(n for n in z.namelist()if n.endswith('/'+sha+'.fits'));raw=z.read(name);assert H(raw)==sha
  hh=list(hdus(raw));h=hh[1][0];assert h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]])for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
  a=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,s=(a[k].astype(float)for k in('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'))
  ok=(a['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
  t,f,s=t[ok],f[ok],s[ok];ix=np.argsort(t,kind='stable');t,f,s=t[ix],f[ix],s[ix];assert np.all(np.diff(t)>0) and len(t)==fit['rows'],(side,len(t),fit['rows'])
  triples=np.column_stack((t,f,s)).astype('>f8').tobytes();payload.extend(struct.pack('>ci3d',side.encode(),len(t),p,e,d));payload.extend(triples)
  med=np.median(f);y=f/med-1;err=s/med;w=1/err**2;inside=abs(((t-t[0])-(e-t[0])+p/2)%p-p/2)<d/2;assert int(inside.sum())==fit['inTransitRows']
  angle=(2*np.pi/p)*(t-t[0]);design=np.column_stack((np.sin(angle),np.cos(angle),np.ones(len(t))));coef,resid,rank,sv=np.linalg.lstsq(design/err[:,None],y/err,rcond=None);assert rank==3
  wi=w[inside].sum();wo=w[~inside].sum();mi=np.dot(w[inside],y[inside])/wi;mo=np.dot(w[~inside],y[~inside])/wo
  bres=(y-np.where(inside,mi,mo))/err;sres=(y-design@coef)/err;bsse=np.dot(bres,bres);ssse=np.dot(sres,sres)
  calc={'boxDepthPpm':(mo-mi)*1e6,'boxConditionalWhiteErrorPpm':np.sqrt(1/wi+1/wo)*1e6,'harmonicAmplitudePpm':np.hypot(*coef[:2])*1e6,'harmonicMinusBoxWhiteLogLikelihood':(bsse-ssse)/2}
  assert all(abs(calc[k]-fit[k])<1e-7*max(1,abs(fit[k]))for k in calc)
  summ.append({'side':side,'fits_sha256':sha,'rows':len(t),'inTransitRows':int(inside.sum()),'series_words_sha256':H(triples),'archived':fit,'independent':{k:float(v)for k,v in calc.items()},'box_sse':float(bsse),'harmonic_sse':float(ssse),'weighted_design_rank':int(rank)})
(P/'LOCAL_INPUT.bin').write_bytes(payload)
(P/'LOCAL_INDEPENDENT.json').write_text(json.dumps({'clock':clock,'rows':summ,'review_receipt_digests':receipts,'writer_builds':[b for _,_,b in got],'source_pins':pins,'input_sha256':H(payload),'group_review':review['status']},sort_keys=True,indent=2)+'\n')
print('RAW_INPUTS_AND_INDEPENDENT_LSTSQ_MATCH',sum(r['rows']for r in summ))
