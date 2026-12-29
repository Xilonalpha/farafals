from pathlib import Path
import ast,hashlib,json,math,struct,itertools
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes());receipt=json.loads((p/'INPUT_RECEIPT.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
raw=read(p/'INPUT.bin',receipt['input_sha256'])
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
assert raw[:4]==b'GRA1' and struct.unpack_from('>i',raw,4)[0]==6;i=8;data={}
for _ in range(6):
 di,n=struct.unpack_from('>ii',raw,i);i+=8;rows=[];gg=[]
 for j in range(n):
  t,s,k=struct.unpack_from('>ddi',raw,i);i+=20
  native=np.frombuffer(raw,'>f8',count=k,offset=i).astype(float);i+=8*k;rows.append((t,s));gg.append(native)
 m,=struct.unpack_from('>i',raw,i);i+=4;clocks=[]
 for j in range(m):
  gid,per,e,h=struct.unpack_from('>iddd',raw,i);i+=28;clocks.append((gid,per,e,h/24))
 data[di]=(*np.array(rows).T,gg,clocks)
assert i==len(raw)
kt={}
for s in (p/'KOTLIN.tsv').read_text().splitlines():
 di,j,a,b,v=s.split('\t');k=int(di),int(j),int(a),int(b);assert k not in kt;kt[k]=None if v=='UNAVAILABLE' else float(v)
models=[(0,.02),(.0004,.02),(.001,.08)];summary=[];mat={};max_error=0.;nchecked=0
for di,(c,e,g,clocks) in data.items():
 ids=[x[0] for x in clocks];T=-np.column_stack([avg_profile(g,per,t,h) for gid,per,t,h in clocks]);X=np.column_stack([np.ones(len(c)),c-c[0],T])
 for model,(amp,tau) in enumerate(models):
  U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi);Z=whiten(X,U,dd,w,phi);Q,_=np.linalg.qr(Z[:,:2],mode='reduced');R=Z[:,2:]-Q@(Q.T@Z[:,2:]);norm=np.linalg.norm(R,axis=0);assert np.all(norm>0);R=R/norm
  G=R.T@R;assert np.max(abs(np.diag(G)-1))<1e-12
  for a in range(len(ids)):
   for b in range(a,len(ids)):
    k=kt.pop((di,model,ids[a],ids[b]));assert k is not None;max_error=max(max_error,abs(G[a,b]-k));assert abs(G[a,b]-k)<2e-10;nchecked+=1
  eig=np.linalg.eigvalsh(G);assert eig[0]>-1e-10
  tr=float(np.trace(G));pr=tr**2/float(np.sum(G*G));off=G[np.triu_indices(len(ids),1)]
  summary.append({'id':di,'dataset':receipt['datasets'][di-1]['dataset'],'section':receipt['datasets'][di-1]['section'],'model':model,'unique_geometries':len(ids),'conditional_geometric_participation_ratio':pr,'pair_correlation_min_median_max':[float(off.min()),float(np.median(off)),float(off.max())],'matrix_eigenvalue_min_max':[float(eig[0]),float(eig[-1])],'eigenvalues':eig.tolist()})
  mat[di,model]=(ids,G)
assert not kt
cmp=[]
for di in (1,2,3):
 for model in range(3):
  ids,A=mat[di,model];bs,B=mat[di+3,model];assert ids==bs
  i,j=np.triu_indices(len(ids),1);a=A[i,j];b=B[i,j];delta=b-a;k=int(np.argmax(abs(delta)))
  cmp.append({'dataset':receipt['datasets'][di-1]['dataset'],'model':model,'pairs':len(a),'median_absolute_correlation_change':float(np.median(abs(delta))),'max_absolute_correlation_change':float(abs(delta[k])),'largest_change_geometry_pair':[ids[i[k]],ids[j[k]]],'pair_A_correlation':float(a[k]),'pair_B_correlation':float(b[k]),'strict_sign_changes':int(np.sum(a*b<0))})
print(json.dumps({'scope':plan['scope'],'input_sha256':H(raw),'checked_upper_triangle_values':nchecked,'max_kotlin_python_correlation_error':max_error,'summaries':summary,'A_B_comparisons':cmp,'matrix_ids_and_values':[{'id':k[0],'model':k[1],'geometry_ids':v[0],'upper_triangle':v[1][np.triu_indices(len(v[0]))].tolist()} for k,v in sorted(mat.items())],'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'flux_in_input':False},indent=2,sort_keys=True,allow_nan=False))
