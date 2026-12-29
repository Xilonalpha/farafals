import os,sys,runpy,hashlib,numpy as np, pathlib,json,concurrent.futures
root=pathlib.Path('/tmp/sint-weak-study')
u=root/'exovetter/exovetter'
cov=runpy.run_path(str(u/'transit_coverage.py'))['calc_coverage']
leo=runpy.run_path(str(u/'leo.py'))
sweet=runpy.run_path('/workspace/scratch/a1e1e1b875ba/repo/repair_audit/planet_hunter/priority-hunter-20261222/sweet/replay.py')
def one(item):
 tic,side,rf,p,e,d,full=item
 _,_,sector,fn,sha,*_=rf.split('\t')
 raw=(root/'fits'/fn).read_bytes(); assert hashlib.sha256(raw).hexdigest()==sha
 _,t,f=sweet['parse'](raw)
 import re
 h,off=sweet['header'](raw,0); ext,off=sweet['header'](raw,off)
 n=int(ext['NAXIS2']); size=int(ext['NAXIS1']); pos=0; a={}
 for i in range(1,int(ext['TFIELDS'])+1):
  cnt,fmt=re.fullmatch(r'(\d*)([A-Z])',ext[f'TFORM{i}']).groups()
  if ext[f'TTYPE{i}'] in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY'):
   a[ext[f'TTYPE{i}']]=np.ndarray(n,dtype={'D':'>f8','E':'>f4','J':'>i4','K':'>i8'}[fmt],buffer=raw,offset=off+pos,strides=(size,)).astype(float)
  pos+= {'D':8,'E':4,'J':4,'I':2,'K':8,'B':1,'L':1,'A':1}[fmt]*int(cnt or '1')
 t,f,df,q=[a[x] for x in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY')]
 m=np.isfinite(t)&np.isfinite(f)&np.isfinite(df)&(df>0)&(q==0)
 t,f,df=t[m],f[m],df[m]
 en=e+np.floor((min(t)-e)/p)*p
 args=(t,p,en,d/24,f,df)
 c,h,b=cov(t,p,e,d); cc,hh,bb=cov(t,p,en,d)
 n=len(t)
 vals={}
 if full:
  sm=leo['ses_mes'](*args)
  r=leo['chases_rubble'](*args,sm,.7,.1)
  vals={k:(v.tolist() if hasattr(v,'tolist') else v) for k,v in r.items()}
  vals['MES']=float(sm['MES'])
 print(json.dumps(dict(tic=tic,side=side,n=n,fn=fn,sha=sha,p=p,e=e,en=float(en),d=d,raw=float(c),equivalent=float(cc),h=h.tolist(),hh=hh.tolist(),**vals)),flush=True)
rows=[]
for nom in (root/'nominees.tsv').read_text().splitlines():
 v=nom.split('\t'); tic,count=v[:2]
 if count!='1' or v[8]=='null': continue
 for side in 'AB':
  rf=next(r for r in (root/f'{side}-receipts.tsv').read_text().splitlines() if r.startswith(tic+'\t'))
  rows.append((tic,side,rf,*map(float,v[8:11]),tic in ['153742549','278683641','27914389','229400092']))
with concurrent.futures.ThreadPoolExecutor(4) as pool:list(pool.map(one,rows))
