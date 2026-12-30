import collections,csv,hashlib,io,json,re,sys,zipfile,pathlib,math,decimal,contextlib,runpy
from fractions import Fraction as F
p=pathlib.Path(__file__).resolve().parent
plan=json.loads((p/'PLAN.json').read_bytes())
H=lambda b:hashlib.sha256(b).hexdigest()
ar,pa,gp,rp=map(pathlib.Path,sys.argv[1:5])
for f,k in [(ar,'reference_checkpoint_sha256'),(pa,'reference_audit_sha256'),(gp,'reference_geometry_sha256'),(rp,'reference_alias_sha256')]:assert H(f.read_bytes())==plan[k]
geometry={};products={};scale=1
for line in gp.open():
 x=json.loads(line,parse_float=decimal.Decimal)['acquisition']
 if x['status']!='TRANSFERRED_VERIFIED':continue
 k=int(x['tic']),x['side'];assert k not in geometry
 lo,hi=F(x['first_BTJD']),F(x['last_BTJD']);assert lo<hi
 geometry[k]=(lo,hi);products[k]=(str(x['sector']),x['filename'],x['sha256'])
 scale=math.lcm(scale,lo.denominator,hi.denominator)
assert len(geometry)==19973
refs=set()
for line in rp.open():
 x=json.loads(line);assert x['partition']=='REFERENCE';ids={int(i['identifier'])for i in x['aliases']if i['namespace']=='TIC'and i['relation']=='IDENTITY'};assert len(ids)==1;refs|=ids
assert len(refs)==10000
with zipfile.ZipFile(pa) as z:
 idx={n:h for h,n in (ln.split('  ',1)for ln in z.read('REFERENCE-INPUTS.sha256').decode().splitlines())}
with zipfile.ZipFile(ar) as z:
 def read(n):
  assert n in idx;v=z.read(n);assert H(v)==idx[n];return v
 queue=json.loads(read('processing/REFERENCE-QUEUE.json'));assert len(queue)==10000 and all(r['role']=='REFERENCE'for r in queue) and {int(r['tic'])for r in queue}==refs
 dirs=sorted(n.rsplit('/',1)[0]for n in idx if re.fullmatch(r'processing/replay-\d+-\d+/A-frozen.tsv',n));assert len(dirs)==836
 A={};B=set();pc=0
 for d in dirs:
  av=read(d+'/A-frozen.tsv');bv=read(d+'/B-fixed.tsv');assert H(av)==read(d+'/A-SEAL.sha256').decode().split()[0]
  aa=list(csv.DictReader(io.StringIO(av.decode()),delimiter='\t'));bb=list(csv.DictReader(io.StringIO(bv.decode()),delimiter='\t'));ps=list(csv.DictReader(io.StringIO(read(d+'/PRODUCTS.tsv').decode()),delimiter='\t'))
  ai={int(r['tic'])for r in aa};bi={int(r['tic'])for r in bb};assert ai==bi and ai<=refs and len(ai)==len(aa)==len(bb)
  assert len(ps)==2*len({int(r['tic'])for r in ps}) and ai<={int(r['tic'])for r in ps}
  for r in ps:
   k=int(r['tic']),r['side'];assert products[k]==(r['sector'],r['filename'],r['sha256']);pc+=1
  for r in aa:
   t=int(r['tic']);assert t not in A;A[t]=(F(r['gridMin']),F(r['gridMax']))
  assert not B&bi;B|=bi
assert set(A)==B and len(A)==9978 and pc==19958
# Reuse previous K2 public-table audit, keeping exact identity joins in-process only.
argv=sys.argv
sys.argv=[str(p.parent/'k2-public-orbit-adjudication/audit.py'),str(rp)]
with contextlib.redirect_stdout(io.StringIO()) as buff:ns=runpy.run_path(sys.argv[0],run_name='__main__')
sys.argv=argv
assert json.loads(buff.getvalue())==json.loads((p.parent/'k2-public-orbit-adjudication/RESULT.json').read_bytes())
k2={k:F(x[0]['pl_orbper'])for k,x in ns['matched_direct'].items()};assert len(k2)==3 and set(k2)<=set(A) and all(len(x)==1 for x in ns['matched_direct'].values())
periods=list(map(F,plan['period_days']))
for per in periods+list(k2.values()):scale=math.lcm(scale,per.denominator)
# Double scale ensures ideal split midpoint exact.
k2_half={k:F(x[0]['pl_trandur'])/48 for k,x in ns['matched_direct'].items()}
for d in k2_half.values():scale=math.lcm(scale,d.denominator)
scale*=16
def ticks(v):
 w=v*scale;assert w.denominator==1;return int(w)
def iv(t,s):return tuple(map(ticks,geometry[t,s]))
def merge(xs):
 r=[]
 for a,b in sorted(xs):
  if r and a<=r[-1][1]:r[-1]=(r[-1][0],max(r[-1][1],b))
  else:r.append((a,b))
 return r
def arc(lo,hi,n,P):
 width=hi-lo-(n-1)*P
 if width<0:return []
 if width>=P:return [(0,P)]
 v=lo%P;e=v+width
 if e>P:return [(0,e-P),(v,P)]
 r=[(v,e)]
 if v==0:r.append((P,P))
 if e==P:r.append((0,0))
 return merge(r)
def meet(a,b):return merge([(max(l,x),min(h,y))for l,h in a for x,y in b if max(l,x)<=min(h,y)])
def bounds(req,P):
 arcs=[arc(a,b,n,P) for a,b,n in req];v=[(0,P)]
 for x in arcs:v=meet(v,x)
 return bool(v),sum(y-x for x,y in v),all(bool(x)for x in arcs)
def count(lo,hi,x,P):
 return max(0,(hi-x)//P+(x-lo)//P+1) # floor(hi-x)/P - ceil((lo-x)/P)+1
def oracle(req,P):
 # Independent direct formula in doubled integer coordinates to allow exact midpoints.
 q=sorted({0,P,*[v%P for l,h,n in req for v in (l,h)]})
 def good(x2):return all(count(2*l,2*h,x2,2*P)>=n for l,h,n in req)
 nonempty=any(good(2*x)for x in q)
 size=0
 for l,h in zip(q,q[1:]):
  if good(l+h):size+=h-l;nonempty=True
 return nonempty,size
def check(t,per,mode):
 P=ticks(per);al,ah=iv(t,'A');bl,bh=iv(t,'B');mid=(bl+bh)//2
 assert (bl+bh)%2==0
 delta=0 if mode=='centers' else P//8 if mode=='max_support' else ticks(k2_half[t])
 reqs=[[(al-delta,ah+delta,3),(bl-delta,bh+delta,3)],[(al-delta,ah+delta,4),(bl-delta,bh+delta,4)],[(al-delta,ah+delta,4),(bl-delta,bh+delta,4),(bl-delta,mid+delta,2),(mid-delta,bh+delta,2)]]
 out=[]
 for req in reqs:
  a,m,each=bounds(req,P);assert (a,m)==oracle(req,P);assert 0<=m<=P
  out.append((a,m,each))
 assert out[2][1]<=out[1][1]<=out[0][1]
 assert not out[2][0] or out[1][0];assert not out[1][0] or out[0][0]
 return P,out,min(ah-al,bh-bl)//2
def aggregate(ts,per_fn,mode):
 c=collections.Counter();frac=collections.defaultdict(F)
 names=['standard_3_3','residual_4_4','residual_split_4_2_2']
 for t in ts:
  per=per_fn(t);P,ans,cap=check(t,per,mode)
  c['targets']+=1;c['archived_standard_grid_contains_period']+=A[t][0]<=per<=A[t][1]
  c['period_above_optimistic_raw_span_cap']+=P>cap
  for n,(a,m,each) in zip(names,ans):
   c[n+'_any_phase']+=a;c[n+'_positive_phase_measure']+=m>0;c[n+'_full_phase_measure']+=m==P;c[n+'_each_requirement_possible']+=each;c[n+'_individual_possible_but_joint_empty']+=each and not a
   frac[n]+=F(m,P)
  c['residual_split_removes_all_phases']+=ans[1][0] and not ans[2][0]
  c['residual_split_reduces_phase_measure']+=ans[2][1]<ans[1][1]
  c['standard_grid_in_but_joint_empty']+=A[t][0]<=per<=A[t][1] and not ans[0][0]
  c['standard_grid_above_but_optimistic_joint_possible']+=per>A[t][1] and ans[0][0]
 return {'counts':dict(c),'mean_phase_fraction_exact':{n:str(v/len(ts))for n,v in frac.items()},'mean_phase_fraction':{n:float(v/len(ts))for n,v in frac.items()}}
out={'scope':plan['scope'],'verified_reference_replay_rows':len(A),'verified_products':pc,'phase_oracle_checks':3*(2*len(A)*len(periods)+3*len(k2)),'periods':{v:{mode:aggregate(A,lambda t,per=F(v):per,mode) for mode in ('centers','max_support')} for v in plan['period_days']},'K2_three_candidate_nominal_periods':{mode:aggregate(k2,k2.__getitem__,mode) for mode in ('centers','max_support','published_duration')},'protected_access':False,'photometry_downloads':0,'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2))
