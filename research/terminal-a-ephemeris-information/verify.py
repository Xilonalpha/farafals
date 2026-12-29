from pathlib import Path
import ast,hashlib,json,math,struct
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes());receipt=json.loads((p/'INPUT_RECEIPT.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
raw=read(p/'INPUT.bin',receipt['input_sha256'])
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
assert raw[:4]==b'FIS1' and struct.unpack_from('>i',raw,4)[0]==2;i=8;data={}
for _ in range(2):
 di,n=struct.unpack_from('>ii',raw,i);i+=8;rows=[];gg=[]
 for j in range(n):
  t,s,k=struct.unpack_from('>ddi',raw,i);i+=20
  native=np.frombuffer(raw,'>f8',count=k,offset=i).astype(float);i+=8*k;rows.append((t,s));gg.append(native)
 nb,=struct.unpack_from('>i',raw,i);i+=4;bt=np.frombuffer(raw,'>f8',count=nb,offset=i).astype(float);i+=nb*8
 m,=struct.unpack_from('>i',raw,i);i+=4;assert m==3;clocks=[]
 for j in range(m):
  oid,per,e,h,d0,d1,d2=struct.unpack_from('>idddddd',raw,i);i+=52;clocks.append((oid,per,e,h/24,[d0,d1,d2]))
 data[di]=(*np.array(rows).T,gg,bt,clocks)
assert i==len(raw)
kt={}
for s in (p/'KOTLIN.tsv').read_text().splitlines():
 di,oid,step,m,pc,n,lo,hi,*v=s.split('\t');kt[int(di),int(oid),int(step),int(m)]=((int(pc),int(n),int(lo),int(hi)),np.array(list(map(float,v))))
assert len(kt)==36
models=[(0,.02),(.0004,.02),(.001,.08)];out=[];max_cov_rel=0.;max_timing_abs=0.
for di,(c,e,g,bt,clocks) in data.items():
 native=np.concatenate(g);fs=[]
 for amp,tau in models:
  U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi);fs.append((U,dd,w,phi))
 for oid,per,origin,h,depths in clocks:
  pc=int(np.rint(((native[0]+native[-1])/2-origin)/per));pivot=origin+pc*per;scale=max(1.,float(np.max(abs(np.rint((native-pivot)/per)))))
  grid=np.unique(np.rint((bt[profile(bt,per,pivot,h)>0]-pivot)/per).astype(np.int64));assert len(grid)
  T=-avg_profile(g,per,pivot,h);a0=np.column_stack([np.ones(len(c)),c-c[0],T])
  for step in (0,1):
   f0=exp/(16*(1<<step));ss=np.array([f0/scale,f0,f0]);x=np.array([per,pivot,h]);der=[]
   for j in range(3):
    xp=x.copy();xm=x.copy();xp[j]+=ss[j];xm[j]-=ss[j]
    der.append((avg_profile(g,*xm)-avg_profile(g,*xp))/2)
   for model,(U,dd,w,phi) in enumerate(fs):
    X=np.column_stack([a0,depths[model]*np.column_stack(der)]);Z=whiten(X,U,dd,w,phi);Q,_=np.linalg.qr(Z[:,:3],mode='reduced');J=Z[:,3:]-Q@(Q.T@Z[:,3:])
    _,s,Vh=np.linalg.svd(J,full_matrices=False);assert s[-1]>np.finfo(float).eps*s[0]*max(J.shape)
    cov=(Vh.T*(1/s**2))@Vh;cov=cov*ss[:,None]*ss[None,:]
    variance=cov[1,1]+2*grid*cov[0,1]+grid**2*cov[0,0];assert np.all(variance>0);sig=1440*np.sqrt(variance)
    iv=[cov[0,0],cov[0,1],cov[0,2],cov[1,1],cov[1,2],cov[2,2]];v=np.array([float(sig.min()),float(sig.max()),*iv]);c0,k=kt[di,oid,step,model];assert c0==(pc,len(grid),int(grid[0]),int(grid[-1]));assert np.allclose(v,k,rtol=2e-6,atol=2e-11)
    max_timing_abs=max(max_timing_abs,float(np.max(abs(v[:2]-k[:2]))));max_cov_rel=max(max_cov_rel,float(np.max(abs(v[2:]-k[2:])/np.maximum(abs(v[2:]),1e-30))))
    out.append({'dataset':di,'ordinal':oid,'step':step,'model':model,'pivot_cycle':pc,'pivot_btjd':pivot,'sampled_B_nominal_cycles':len(grid),'period_sd_seconds':math.sqrt(cov[0,0])*86400,'pivot_epoch_sd_minutes':math.sqrt(cov[1,1])*1440,'duration_sd_minutes':math.sqrt(cov[2,2])*1440,'covariance_days2':cov.tolist(),'B_predicted_center_sd_minutes_range':[float(sig.min()),float(sig.max())],'B_cycle_range':[int(grid[0]),int(grid[-1])],'period_epoch_correlation':float(cov[0,1]/math.sqrt(cov[0,0]*cov[1,1]))})
assert len(out)==36
coarse={(x['ordinal'],x['model']):x for x in out if x['step']==0};fine={(x['ordinal'],x['model']):x for x in out if x['step']==1}
conv=[]
for k,x in sorted(fine.items()):
 y=coarse[k];conv.append({'ordinal':k[0],'model':k[1],'max_B_sigma_relative_step_change':abs(x['B_predicted_center_sd_minutes_range'][1]/y['B_predicted_center_sd_minutes_range'][1]-1),'period_sd_relative_step_change':abs(x['period_sd_seconds']/y['period_sd_seconds']-1)})
print(json.dumps({'scope':plan['scope'],'input_sha256':H(raw),'fits':len(out),'max_kotlin_python_timing_sd_absolute_minutes':max_timing_abs,'max_covariance_relative_error':max_cov_rel,'rows':out,'derivative_step_comparison':conv,'FAP':None,'FPP':None,'NFPP':None,'B_flux_in_input':False,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
