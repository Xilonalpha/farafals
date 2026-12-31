import os,sys,pathlib,math,json,struct,hashlib,zipfile,collections
from fractions import Fraction
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;sys.path.insert(0,str(R))
from actual_extract import load
def ints(xs):
 ar=[float(x).as_integer_ratio() for x in xs];D=max(d for n,d in ar);assert D&(D-1)==0
 return [n*(D//d) for n,d in ar],D
def bound(y,w):
 # All arithmetic exact for input binary64 values; denominator powers of two.
 ix=np.argsort(y,kind='stable');Y,Dy=ints(y[ix]);W,Dw=ints(w[ix]);T=sum(W);S=sum(v*z for v,z in zip(W,Y))
 C=sum(v*z*z for v,z in zip(W,Y));Ntot=T*C-S*S
 assert T>0 and Ntot>=0
 L=0;SL=0;bn=0;bd=1;best=0
 for k,(v,z)in enumerate(zip(W[:-1],Y[:-1]),1):
  L+=v;SL+=v*z;assert 0<L<T
  num=(SL*T-S*L)**2;den=L*(T-L)
  if num*bd>bn*den:bn,bd,best=num,den,k
 B=Fraction(bn,bd*Dw*Dy**2*T);TSS=Fraction(Ntot,Dw*Dy**2*T);assert 0<=B<=TSS
 return B,TSS,best
def brute(y,w):
 Y,Dy=ints(y);W,Dw=ints(w);T=sum(W);S=sum(v*z for v,z in zip(W,Y));q=Fraction(0)
 for m in range(1,(1<<len(Y))-1):
  L=sum(v for i,v in enumerate(W)if (m>>i)&1);SL=sum(v*z for i,(v,z)in enumerate(zip(W,Y))if(m>>i)&1)
  q=max(q,Fraction((SL*T-S*L)**2,Dw*Dy**2*T*L*(T-L)))
 return q
rng=np.random.default_rng(20261231)
for _ in range(64):
 y=rng.integers(-8,9,10).astype(float)/8;w=rng.integers(1,9,10).astype(float)/4
 assert bound(y,w)[0]==brute(y,w)
# Exact real source reconstruction already authenticated in load().
arr={}
for scope,passn,g,grid,a,b in load():
 for lane,rows in [('FITS_A',a),('FITS_B',b)]:
  key=(scope,passn,lane)
  if key in arr:assert np.array_equal(arr[key],rows)
  else:arr[key]=rows
assert len(arr)==6
caps={};res=[]
for (scope,passn,lane),v in arr.items():
 t,y,e=v.T;w=1/(e*e);B,TSS,k=bound(y,w)
 # independently evaluate the winning split using original inputs / math.fsum
 ix=np.argsort(y,kind='stable');m=np.zeros(len(y),dtype=bool);m[ix[:k]]=True
 wi=math.fsum(w[m]);wo=math.fsum(w[~m]);d=math.fsum((w*y)[~m])/wo-math.fsum((w*y)[m])/wi
 q=d*d/(1/wi+1/wo);assert abs(float(B)-q)<=max(1e-8,1e-10*float(B))
 caps[(scope,passn,lane)]=float(B)
 res.append({'campaign':scope,'pass':passn,'lane':lane,'retained_rows':len(t),'unrestricted_box_Q_upper':float(B),'TSS_upper':float(TSS),'ratio_tighter_bound_to_TSS':float(B/TSS),'exact_upper_sha256':hashlib.sha256(f'{B.numerator}/{B.denominator}'.encode()).hexdigest(),'observed_grid_max_Q':None,'observed_fixed_rank_max_Q':None,'upper_bound_closes_missing':False})
z=zipfile.ZipFile(R/'hunter-terminal-evidence.zip');assert hashlib.sha256((R/'hunter-terminal-evidence.zip').read_bytes()).hexdigest()=='7e3b29a022fcea8ffd58964f3a17166674d8dfe083b790712ec6e51b0a7155c6'
grid_count=0;rank_count=0;phase_count=0;empty=0;unbound=0; maxima=collections.defaultdict(float)
def sb(x):return struct.unpack('>d',struct.pack('>q',int(x)))[0]
for f in z.namelist():
 if not f.endswith('/terminal-receipt.json'):continue
 r=json.loads(z.read(f));scope=r['campaign'];pre=f.rsplit('/',1)[0]+'/'
 for g in r['completedGrids']:
  if not g.get('executed'):continue
  k=(scope,g['pass'],'FITS_A');v=arr[k];W=math.fsum(1/(v[:,2]*v[:,2]));q=W*g['maximumBlsSignalResidue']**2
  assert q<=caps[k]+max(1e-8,1e-10*caps[k]);maxima[(k,'grid')]=max(maxima[(k,'grid')],q);grid_count+=1
 def walk(v):
  global rank_count,phase_count,empty,unbound
  if isinstance(v,list):
   for x in v:walk(x)
  elif isinstance(v,dict):
   if v.get('scope')=='FIXED_CLOCK_DIAGONAL_CONTRAST_RESEARCH_V1':
    # Match exact reconstructed row count and lane scope inherited from producer (ambiguous across A/B fail closed).
    keys=[key for key,rows in arr.items()if key[0]==scope and len(rows)==v['rows']]
    if len(keys)==1:
     k=keys[0]
     sig=(k,v.get('periodBits'),v.get('epochBits'),v.get('durationHoursBits'),str(v.get('phases')))
     if sig not in seen:
      seen.add(sig);rank_count+=1
      for phase in v['phases']:
       if phase['status']=='UNAVAILABLE_EMPTY_PARTITION':empty+=1;continue
       assert phase['status']=='FINITE_CONDITIONAL_CONTRAST';q=phase['diagonalContrastQ'];assert q<=caps[k]+max(1e-8,1e-10*caps[k]);phase_count+=1;maxima[(k,'rank')]=max(maxima[(k,'rank')],q)
    else:unbound+=1
   for k,x in v.items():walk(json.loads(x)if k=='candidateRawJson'and isinstance(x,str)else x)
 seen=set()
 for n in z.namelist():
  if n==f or n.startswith(pre+'reviews/'):
   if n.endswith('.json'):
    bb=z.read(n)
    if '/reviews/' in n:assert hashlib.sha256(bb).hexdigest()==pathlib.Path(n).stem
    walk(json.loads(bb))
for x in res:
 k=(x['campaign'],x['pass'],x['lane']);x['observed_grid_max_Q']=maxima.get((k,'grid'));x['observed_fixed_rank_max_Q']=maxima.get((k,'rank'))
 hi=max([v for v in (x['observed_grid_max_Q'],x['observed_fixed_rank_max_Q'])if v is not None],default=None)
 x['max_observed_to_unrestricted_upper_ratio']=hi/x['unrestricted_box_Q_upper'] if hi else None
 x['upper_bound_closes_missing']=hi is not None and hi>=x['unrestricted_box_Q_upper']
print(json.dumps({'scope':'exact dyadic unrestricted two-level envelope, no physical transit constraint, diagnostic only','brute_force_equivalence_cases':64,'real_series':len(arr),'observed_grids_bound_checked':grid_count,'fixed_phase_records_deduplicated':rank_count,'finite_phase_checked':phase_count,'empty_phase_checked':empty,'unbound_occurrences':unbound,'series':res,'completeFamilyMaximum':None,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True,allow_nan=False))
