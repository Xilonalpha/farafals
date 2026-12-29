from pathlib import Path
import hashlib,json,struct
import numpy as np
from scipy.stats import norm,beta
H=lambda b:hashlib.sha256(b).hexdigest();p=Path(__file__).parent;base=p.parent;plan=json.loads((p/'PLAN.json').read_bytes());raw=(base/'terminal-hypothesis-dependence/RESULT.json').read_bytes();assert H(raw)==plan['source_gram_sha256'];r=json.loads(raw)
def matrix(row):
 n=len(row['geometry_ids']);G=np.zeros((n,n));i,j=np.triu_indices(n);G[i,j]=row['upper_triangle'];G[j,i]=row['upper_triangle'];return G
def root(G):
 e,V=np.linalg.eigh(G);assert min(e)>-1e-10
 R=(V*np.sqrt(np.maximum(e,0)))@V.T;err=float(np.max(abs(R@R.T-G)));assert err<1e-10;return R,err,float(min(e))
def events(A,B,u):
 i=np.argmax(A,axis=1);k=np.arange(len(A));b=B[k,i];a=A[k,i]
 return np.column_stack([(B>u).any(axis=1),b>u,((A>u)&(B>u)).any(axis=1),(a>u)&(b>u)])
def interval(k,n):
 alpha=.025
 return [0. if k==0 else float(beta.ppf(alpha/2,k,n-k+1)),1. if k==n else float(beta.ppf(1-alpha/2,k+1,n-k))]
names=['any_B','B_at_A_argmax','any_same_index_A_and_B','A_argmax_and_its_B']
q={(x['id'],x['model']):x for x in r['matrix_ids_and_values']};u=float(norm.isf(.01));N=plan['budget']['draws_per_group_per_replicate'];M=plan['budget']['Kotlin_crosscheck_first_draws_each_group_first_replicate'];buf=bytearray(b'GMC1'+struct.pack('>idi',9,u,M));out=[];small=[]
for i in [1,2,3]:
 for model in range(3):
  a,b=q[i,model],q[i+3,model];assert a['geometry_ids']==b['geometry_ids'];n=len(a['geometry_ids']);A,ae,amin=root(matrix(a));B,be,bmin=root(matrix(b));group=(i-1)*3+model
  buf+=struct.pack('>ii',group,n)+A.astype('>f8').tobytes()+B.astype('>f8').tobytes()
  for rep,seed in enumerate(plan['budget']['seeds']):
   rng=np.random.Generator(np.random.PCG64(np.random.SeedSequence([seed,group])))
   z=rng.standard_normal((N,n));w=rng.standard_normal((N,n))
   aa=z@A.T;bb_ind=w@B.T;bb_shared=z@B.T
   re={}
   for scope,bb in [('independent_sections',bb_ind),('shared_latent_example',bb_shared)]:
    c=events(aa,bb,u).sum(axis=0).astype(int).tolist()
    re[scope]={k:{'count':v,'conditional_simulation_fraction':v/N,'MC_97_5_two_sided_interval':interval(v,N)} for k,v in zip(names,c)}
    if scope=='independent_sections':
     assert c[2]<=c[0] and c[3]<=c[2] and c[1]<=c[0]
   out.append({'group':group,'dataset':i,'model':model,'geometries':n,'replicate':rep,'seed':seed,'synthetic_draws':N,'root_max_abs_error':[ae,be],'smallest_eigenvalue':[amin,bmin],'events':re,'single_score_analytic_tail':.01,'independent_same_index_union_bound':min(1,n*.0001),'arbitrary_coupling_same_index_union_bound':min(1,n*.01),'independent_B_at_A_argmax_analytic_tail':.01})
   if rep==0:
    buf+=z[:M].astype('>f8').tobytes()+w[:M].astype('>f8').tobytes()
    small.append({'group':group,'independent':events(aa[:M],bb_ind[:M],u).sum(axis=0).astype(int).tolist(),'shared':events(aa[:M],bb_shared[:M],u).sum(axis=0).astype(int).tolist()})
(p/'KOTLIN_INPUT.bin').write_bytes(buf);outp={'scope':plan['scope'],'plan_sha256':H((p/'PLAN.json').read_bytes()),'conditional_single_score_threshold':u,'Kotlin_input_sha256':H(buf),'Kotlin_expected':small,'results':out,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'astronomical_observations_generated':False}
print(json.dumps(outp,sort_keys=True,indent=2,allow_nan=False))
