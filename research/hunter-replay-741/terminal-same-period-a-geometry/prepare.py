"""Rebind exact A photometry to every predeclared identical-period A clock."""
import ast,hashlib,json,math,struct,sys,zipfile
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1]);here=Path(__file__).parent
def read(p,sha):
 b=p.read_bytes();assert H(b)==sha,p;return b
read(here/'PLAN.json','c21c79bbc8dbadab71dc1fe74f3d08f5936146a14b6073c771b1283fbae3bbff')
pairs=read(base/'terminal-same-period-gate-contrast/PAIR_CLOCKS.tsv','0b043a2b0a75e214a9d09d33412fc2bac137c8af901a6e916a540137310535d1').decode().splitlines();assert len(pairs)==4
prior=json.loads(read(base/'terminal-white-information/RESULT.json','c6243d857e3986cd9874625e2332e6c4227ef7b13c85b5ea143cfbc26e13a1b4'))
for name,sha,names in [('audit_sap_depth.py','0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505',{'hdus'}),('upstream_residual_raw.py','dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d',{'grouped'}),('upstream_physical.py','f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c',{'flatten','mask','prepared','identity'})]:
 b=read(base/name,sha);nodes=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(nodes)==len(names);exec(compile(ast.Module(body=nodes,type_ignores=[]),name,'exec'))
cases={15363900:('terminal-white-information/public-terminal-15363900-52339825259.zip','ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322','actual-app-success.zip','b7f964e89a220db0db220a22074fbc90fb9bee8978fc4dbda71a700210a3b551','terminal-output/custody/'),231717326:('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32','exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/231717326/custody/'),259377017:('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675','exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/259377017/custody/')}
sets={}
for tic,(on,os,an,ash,prefix) in cases.items():
 read(base/on,os);read(base/an,ash)
 with zipfile.ZipFile(base/on) as z,zipfile.ZipFile(base/an) as a:
  r=json.loads(a.read(prefix+'terminal-receipt.json'));m=json.loads(a.read(prefix+'manifest.json'));assert H(a.read(prefix+'terminal-receipt.json'))==m['terminalReceiptSha256']
  prod=next(p for p in r['verifiedProducts'] if p['lane']=='FITS_A');raw=z.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256']
  hh=list(hdus(raw));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']))
  t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));ok=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);t,f,s=t[ok],f[ok],s[ok];assert len(t)==prod['rawCadences']
  if tic==231717326:
   c,y,e=grouped((t,f,s));stride=max(2,math.ceil(len(t)/3600));edges=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)];gsl=[slice(i,min(i+stride,b)) for a0,b in zip(edges,edges[1:]) for i in range(a0,b,stride)];mid=np.array([np.add.accumulate(t[g])[-1]/(g.stop-g.start) for g in gsl]);ii=np.searchsorted(mid,c);assert np.array_equal(mid[ii],c);groups=[t[gsl[i]] for i in ii]
  else:
   c,y,e=flatten((t,f,s),None);assert np.array_equal(c,t);groups=[np.array([v]) for v in c]
  assert len(c)==prod['retainedCadences'];sets[tic,1]=(c,y,e,groups,prod['sha256'])
  if tic==231717326:
   mr=next(v['detail'] for v in r['analysisLaneTrace']['lanes'] if v['pass']==1 and v['lane']=='RESIDUAL_CONTINUATION');assert mr['maskBasis']=='LOCAL_A_EPHEMERIS';q=mr['mask'];mm=mask((c,y,e),q['periodDays'],q['epochBtjd'],q['durationHours']);keep=np.searchsorted(c,mm[0]);assert np.array_equal(c[keep],mm[0]) and len(keep)==mr['remainingA'];sets[tic,2]=(*mm,[groups[i] for i in keep],prod['sha256'])
for (tic,pn),(c,y,e,gg,sha) in sets.items():
 q=next(x for x in prior['prepared_inputs'] if x['tic']==tic and x['pass']==pn);assert q['fits_sha256']==sha and q['rows']==len(c) and identity((c,y,e))==q['input_prepared_sha256']
buf=bytearray(b'GBK1'+struct.pack('>i',len(sets)));rank=[];meta=[]
for di,line in enumerate(pairs,1):
 s=line.split('\t');tic,pn=map(int,s[:2]);c,y,e,gg,sha=sets[tic,pn]
 buf+=struct.pack('>ii',di,len(c))
 for ci,yi,ei,x in zip(c,y,e,gg,strict=True):buf+=struct.pack('>dddi',ci,yi,ei,len(x))+x.astype('>f8').tobytes()
 ss=tuple(map(float,s[2:5]));nn=tuple(map(float,s[6:9]));assert struct.pack('>d',ss[0])==struct.pack('>d',nn[0])
 same=struct.pack('>ddd',*ss)==struct.pack('>ddd',*nn)
 rank.append((di,0,1,*ss))
 if not same:rank.append((di,1,1,*nn))
 meta.append({'dataset':di,'tic':tic,'pass':pn,'A_rows':len(c),'A_fits_sha256':sha,'A_prepared_sha256':identity((c,y,e)),'native_exact_geometry_alias':same,'prior_B_counts_standard':list(map(int,s[10:13])),'prior_B_counts_native':list(map(int,s[13:16]))})
assert len(rank)==7
buf+=struct.pack('>i',len(rank))
for s in rank:buf+=struct.pack('>iiiddd',*s)
(here/'A_INPUT.bin').write_bytes(buf)
(here/'A_PREPARED.json').write_text(json.dumps({'scope':'A_ONLY_FIXED_CLOCKS','input_sha256':H(buf),'datasets':meta},sort_keys=True,indent=2)+'\n')
print(H(buf))
