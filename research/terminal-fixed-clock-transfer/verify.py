from pathlib import Path
import ast,hashlib,json,math,struct,collections,zipfile
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes());receipt=json.loads((p/'INPUT_RECEIPT.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
raw=read(p/'INPUT.bin',receipt['input_sha256'])
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'}),('audit_sap_depth.py','0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505',{'hdus'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
assert raw[:4]==b'CT1A' and struct.unpack_from('>i',raw,4)[0]==4;i=8;data={}
for _ in range(4):
 di,n=struct.unpack_from('>ii',raw,i);i+=8;rows=[];gg=[]
 for j in range(n):
  t,y,s,k=struct.unpack_from('>dddi',raw,i);i+=28
  native=np.frombuffer(raw,'>f8',count=k,offset=i).astype(float);i+=8*k;rows.append((t,y,s));gg.append(native)
 m,=struct.unpack_from('>i',raw,i);i+=4;assert m==3;clocks=[]
 for j in range(m):
  oid,per,e,h=struct.unpack_from('>iddd',raw,i);i+=28;clocks.append((oid,per,e,h))
 data[di]=(*np.array(rows).T,gg,clocks)
assert i==len(raw)
kt={}
for s in (p/'KOTLIN.tsv').read_text().splitlines():
 di,j,a,b,*v=s.split('\t');kt[int(di),int(j),int(a),int(b)]=np.array(list(map(float,v)))
assert len(kt)==36
prior=json.loads(read(base/'terminal-common-b-surface/RESULT.json',plan['pins']['prior_AB']));pri={(x['ordinal'],x['model']):x for x in prior['rows']};out=[];max_error=0.;beta_error=0.
models=[(0,.02),(.0004,.02),(.001,.08)]
for di,(c,y,e,g,clocks) in data.items():
 sec=receipt['datasets'][di-1]['section'];T=np.column_stack([avg_profile(g,per,t,h/24) for oid,per,t,h in clocks]);X=np.column_stack([np.ones(len(c)),c-c[0],y,-T])
 geometry={}
 for a in range(2):
  for b in range(a+1,3):
   a_id,pa,ea,ha=clocks[a];b_id,pb,eb,hb=clocks[b];native=np.concatenate(g);aa=profile(native,pa,ea,ha/24);bb=profile(native,pb,eb,hb/24)
   cycles=np.unique(np.rint((native[aa>0]-ea)/pa).astype(np.int64));ca=ea+cycles*pa;cb=eb+np.rint((ca-eb)/pb)*pb;drift=(cb-ca)*1440
   geometry[a,b]={'a_rows_positive':int((aa>0).sum()),'b_rows_positive':int((bb>0).sum()),'shared_native_rows':int(((aa>0)&(bb>0)).sum()),'a_nominal_centres_with_sampled_profile':len(cycles),'b_clock_minus_a_clock_minutes_range':[float(drift.min()),float(drift.max())]}
 for j,(amp,tau) in enumerate(models):
  U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi);Z=whiten(X,U,dd,w,phi);Q,R=np.linalg.qr(Z[:,:2],mode='reduced');V=Z[:,2:]-Q@(Q.T@Z[:,2:]);Y=V[:,0]
  for a in range(2):
   for b in range(a+1,3):
    ai=clocks[a][0];bi=clocks[b][0];u=V[:,a+1];v=V[:,b+1];uu=float(u@u);vv=float(v@v);uv=float(u@v)
    bu=float(u@Y/uu);bv=float(v@Y/vv);tu=uv/vv;tv=uv/uu;cos=uv/math.sqrt(uu*vv);rv=bv-tu*bu;ru=bu-tv*bv
    # Direct residual component from vector, independently of scalar identity.
    assert math.isclose(rv,float(v@(Y-bu*u)/vv),abs_tol=1e-13)
    assert math.isclose(ru,float(u@(Y-bv*v)/uu),abs_tol=1e-13)
    x=np.array([bu,bv,tu,tv,cos,rv,ru]);k=kt[di,j,ai,bi];assert np.allclose(x,k,atol=2e-10,rtol=1e-9);max_error=max(max_error,float(np.max(abs(x-k))))
    field='A' if sec=='A' else 'B_primary_only';old=[pri[oid,j][field]['depth'] for oid in (ai,bi)];beta_error=max(beta_error,abs(old[0]-bu),abs(old[1]-bv));assert np.allclose(old,[bu,bv],rtol=1e-10,atol=1e-13)
    out.append({'section':sec,'dataset':receipt['datasets'][di-1]['dataset'],'model':j,'a':ai,'b':bi,'beta_a':bu,'beta_b':bv,'a_to_b_transfer':tu,'b_to_a_transfer':tv,'cosine':cos,'b_residual_after_a_projection':rv,'a_residual_after_b_projection':ru,'geometry':geometry[a,b]})
assert len(out)==36
# Reuse original public FITS receipt and exact bytes; read only LC headers.
orig_paths={231717326:('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),259377017:('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
app=base/'exact-app-residual-success.zip';assert H(app.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
headers=[]
for tic,(name,zsha) in orig_paths.items():
 root=f'terminal-output/{tic}/custody/';orig=base/name;assert H(orig.read_bytes())==zsha
 with zipfile.ZipFile(app) as z,zipfile.ZipFile(orig) as o:
  rb=z.read(root+'terminal-receipt.json');r=json.loads(rb);m=json.loads(z.read(root+'manifest.json'));assert H(rb)==m['terminalReceiptSha256']
  for section in ['A','B']:
   pr=next(v for v in r['verifiedProducts'] if v['lane']=='FITS_'+section);b=o.read('terminal-output/custody/fits/'+pr['sha256']+'.fits');assert H(b)==pr['sha256'];hdu=iter(hdus(b));ph,_=next(hdu);h,_=next(hdu);assert ph['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB'
   d={k:h.get(k,ph.get(k)) for k in ['SECTOR','CAMERA','CCD','CROWDSAP','FLFRCSAP','PDCMETHD','DATA_REL','TIMESYS','TSTART','TSTOP']};headers.append({'tic':tic,'section':section,'fits_sha256':pr['sha256'],'metadata':d})
print(json.dumps({'scope':plan['scope'],'input_sha256':H(raw),'pair_model_records':len(out),'max_kotlin_python_absolute_error':max_error,'max_previous_beta_absolute_error':beta_error,'rows':out,'headers':headers,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
