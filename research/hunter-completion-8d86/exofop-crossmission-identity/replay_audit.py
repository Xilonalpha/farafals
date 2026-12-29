"""Authenticated reference-only scoped Kotlin replay crosscheck; aggregate-only output."""
import ast,collections,csv,gzip,hashlib,io,json,math,sys,zipfile
from pathlib import Path
from fractions import Fraction as F
from decimal import Decimal
p=Path(__file__).parent;rp=Path(sys.argv[1]);gp=Path(sys.argv[2]);ar=Path(sys.argv[3]);pa=Path(sys.argv[4])
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'REPLAY_PLAN.json').read_bytes();assert H(raw)=='e34bf1ee5b56a18966459bb9dab482a0ab207b1d9e0844a8af0f1d0f2be3a6dd';plan=json.loads(raw)
assert H(ar.read_bytes())==plan['reference_checkpoint_sha256'] and H(pa.read_bytes())==plan['previous_audit_sha256']
tp=(p/'TIMING_PLAN.json').read_bytes();assert H(tp)==plan['prior_region_hull_plan'];prior=json.loads(tp)
assert H(rp.read_bytes())==prior['reference_alias_sha256'] and H(gp.read_bytes())==prior['reference_geometry_sha256']
src=(p/'timing.py').read_bytes();assert H(src)=='a83b6d93dca4f44373e949315641ac32a6d66dfe439b75ec2d0850f38d96c002'
funcs=[x for x in ast.parse(src.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('parse','cnt','center_count')];assert len(funcs)==3
exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_prior_rational_functions','exec'))
def rows(b,sep=','):return list(csv.DictReader(io.StringIO(b.decode()),delimiter=sep))
ref={}
for line in rp.open():
 x=json.loads(line);assert x['partition']=='REFERENCE';ids={int(i['identifier']) for i in x['aliases'] if i['namespace']=='TIC' and i['relation']=='IDENTITY'};old={int(i['identifier']) for i in x['aliases'] if i['namespace']=='KIC'};assert len(ids)==1;ref[next(iter(ids))]=old
assert len(ref)==10000
fn=p/'keplerticxmatch_20210831.csv.gz';assert H(fn.read_bytes())=='9b1848b6d8419fcdb949965be21b63a4aea9c3b86c6bb02dd477084306370733'
a=(p/'KOI_ROWS.csv').read_bytes();b=(p/'KOI_TIMING.csv').read_bytes();assert H(a)==prior['prior_KOI_source_sha256'] and H(b)==prior['timing_source_sha256'];aa=rows(a);bb=rows(b);assert len(aa)==len(bb)==9564
byK=collections.defaultdict(list)
for r,s in zip(aa,bb,strict=True):
 for k in ('kepoi_name','kepid','koi_period','koi_time0bk','koi_duration'):assert r[k]==s[k]
 byK[int(r['kepid'])].append(r|s)
events=[]
with gzip.open(fn,'rt') as s:
 for r in csv.DictReader(s):
  if not r['tid']:continue
  t,k=int(r['tid']),int(r['kic'])
  if k in ref.get(t,set()):
   for ev in byK[k]:events.append((t,ev))
assert len(events)==len({r['kepoi_name'] for _,r in events})==149 and len({t for t,_ in events})==138
hulls={};prod={}
for line in gp.open():
 x=json.loads(line,parse_float=Decimal)['acquisition']
 if x['status']!='TRANSFERRED_VERIFIED':continue
 key=(int(x['tic']),x['side']);assert key not in hulls
 hulls[key]=(F(x['first_BTJD']),F(x['last_BTJD']));prod[key]=(str(x['sector']),x['filename'],x['sha256'])
assert len(hulls)==19973
with zipfile.ZipFile(pa) as z:
 idx={n:h for h,n in (ln.split('  ',1) for ln in z.read('REFERENCE-INPUTS.sha256').decode().splitlines())}
with zipfile.ZipFile(ar) as z:
 def read(n):
  assert n in idx;v=z.read(n);assert H(v)==idx[n];return v
 queue=json.loads(read('processing/REFERENCE-QUEUE.json'));assert len(queue)==10000 and all(r['role']=='REFERENCE' for r in queue) and {int(r['tic']) for r in queue}==set(ref)
 dirs=sorted(n.rsplit('/',1)[0] for n in idx if __import__('re').fullmatch(r'processing/replay-\d+-\d+/A-frozen.tsv',n));assert len(dirs)==836
 A={};B={};verified_products=0;paired_only=set()
 for d in dirs:
  av=read(d+'/A-frozen.tsv');bv=read(d+'/B-fixed.tsv');assert H(av)==read(d+'/A-SEAL.sha256').decode().split()[0]
  rs=rows(av,'\t');bs=rows(bv,'\t');ps=rows(read(d+'/PRODUCTS.tsv'),'\t')
  arids={int(r['tic']) for r in rs};brids={int(r['tic']) for r in bs};assert arids==brids and arids<=set(ref) and len(arids)==len(rs)==len(bs)
  pids={int(r['tic']) for r in ps};assert arids<=pids<=set(ref) and len(ps)==2*len(pids) and len({(int(r['tic']),r['side']) for r in ps})==len(ps);paired_only.update(pids-arids)
  for r in ps:
   key=int(r['tic']),r['side'];assert key[0] in pids and prod[key]==(r['sector'],r['filename'],r['sha256']);verified_products+=1
  for r in rs:
   k=int(r['tic']);assert k not in A;A[k]=r
  for r in bs:
   k=int(r['tic']);assert k not in B;B[k]=r
 assert len(A)==len(B)==9978 and verified_products==19958 and len(paired_only)==1 and not (paired_only&set(A))
def classify_period(lp,cp):
 if lp is None or lp<=0:return 'UNAVAILABLE'
 if abs(lp/cp-1)<=F(1,100):return 'DIRECT_1_PERCENT'
 for ratio,label in ((F(1,3),'THIRD'),(F(1,2),'HALF'),(F(2),'DOUBLE'),(F(3),'TRIPLE')):
  if abs(lp/(cp*ratio)-1)<=F(1,100):return label
 return 'OTHER'
def times(lp,le,ld,h,cp,ce,cd,err):
 if None in (lp,le,ld) or lp<=0 or ld<=0 or le==0:return None
 lo,hi=h;first=math.ceil((lo-le)/lp);last=math.floor((hi-le)/lp);n=max(0,last-first+1)
 # This uses nominal catalogue duration and the prior observational timing box; no actual cadences.
 width=(ld+cd)/48;nom=possible=0
 for i in range(first,last+1):
  t=le+i*lp
  nom+=center_count(t-width,t+width,ce,ce,cp,cp,False)>0
  if err is not None:
   emin,emax,pmin,pmax=err;possible+=center_count(t-width,t+width,emin,emax,pmin,pmax,False)>0
 return n,nom,possible if err is not None else None
scopes=collections.defaultdict(collections.Counter)
def accumulate(c,t,r,des,priority,cp,ce,cd,err):
 c['catalog_events']+=1
 if priority:c['priority_events']+=1
 dep=parse(r['koi_depth'])
 if dep is not None:
  c['kepler_depth_below_100ppm']+=0<dep<100
  c['kepler_depth_at_least_100ppm']+=dep>=100
 if t not in A:c['archive_replay_missing']+=1;return
 x,y=A[t],B[t];c['archive_replay_complete']+=1
 gmin,gmax=parse(x['gridMin']),parse(x['gridMax']);assert gmin is not None and gmax is not None and 0<gmin<=gmax
 c['known_period_in_A_grid_range']+=gmin<=cp<=gmax;c['known_period_below_A_grid']+=cp<gmin;c['known_period_above_A_grid']+=cp>gmax
 c['A_state_'+x['stateA']]+=1;c['Aqualifies_'+x['qualifiesA']]+=1;c['A_veto_'+x['vetoA']]+=1
 c['Bfixed_'+y['BfixedStatus']]+=1;c['BblindState_'+y['BblindState']]+=1;c['BblindQualified_'+y['BblindQualified']]+=1;c['firstFailure_'+y['firstFailure']]+=1;c['Brepeat_'+y['Brepeat']]+=1
 assert x['qualifiesA']==y['Aqualifies']
 clocks=[('A_diag','A',x['diagP'],x['diagT0'],x['diagHours']),('A_fit','A',x['fitP'],x['fitT0'],x['fitHours']),('B_blind_fit','B',y['BblindP'],y['BblindEpoch'],y['BblindHours']),('B_blind_diag_period_only','B',y['BblindDiagP'],'','')]
 for label,side,lp,le,ld in clocks:
  lp,le,ld=map(parse,(lp,le,ld));cl=classify_period(lp,cp);c[label+'_period_'+cl]+=1
  if cl!='DIRECT_1_PERCENT':continue
  if err is not None and err[2]<=lp<=err[3]:c[label+'_within_published_period_error_box']+=1
  if label.endswith('period_only'):continue
  q=times(lp,le,ld,hulls[(t,side)],cp,ce,cd,err)
  if q is None:c[label+'_direct_timing_unavailable']+=1;continue
  n,nom,po=q;c[label+'_direct_timing_evaluable']+=1;c[label+'_direct_local_centers']+=n
  c[label+'_direct_nominal_overlap_centers']+=nom;c[label+'_direct_at_least_one_nominal_overlap']+=nom>0
  c[label+'_direct_all_nominal_overlap']+=n>0 and nom==n
  if po is not None:
   c[label+'_direct_possible_overlap_centers']+=po;c[label+'_direct_at_least_one_possible_overlap']+=po>0;c[label+'_direct_all_possible_overlap']+=n>0 and po==n
 if classify_period(parse(x['fitP']),cp)=='DIRECT_1_PERCENT' and classify_period(parse(y['BblindP']),cp)=='DIRECT_1_PERCENT':c['both_A_fit_B_blind_fit_direct']+=1
 if classify_period(parse(x['diagP']),cp)=='DIRECT_1_PERCENT' and classify_period(parse(y['BblindDiagP']),cp)=='DIRECT_1_PERCENT':c['both_diagnostic_periods_direct']+=1
for t,r in events:
 d=r['koi_disposition'];cp,ce,cd=map(parse,(r['koi_period'],r['koi_time0bk'],r['koi_duration']));assert cp is not None and cp>0 and ce is not None and cd is not None and cd>0;ce-=2167
 pm,pp,em,ep=map(parse,(r['koi_period_err2'],r['koi_period_err1'],r['koi_time0bk_err2'],r['koi_time0bk_err1']))
 err=(ce+em,ce+ep,cp+pm,cp+pp) if None not in (pm,pp,em,ep) and pm<0<pp and em<0<ep and cp+pm>0 else None
 priority=err is not None and all((t,s) in hulls and center_count(*hulls[t,s],*err,True)>=3 for s in ('A','B'))
 accumulate(scopes['ALL_'+d],t,r,d,priority,cp,ce,cd,err)
 if priority:accumulate(scopes['PRIORITY_'+d],t,r,d,priority,cp,ce,cd,err)
assert sum(c['catalog_events'] for k,c in scopes.items() if k.startswith('PRIORITY_'))==55
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'reference_rows':len(ref),'verified_reference_only_replay_dirs':len(dirs),'archived_scoped_A_B_rows':len(A),'exact_products_verified':verified_products,'native_pair_without_scoped_replay':len(paired_only),'joined_catalog_events':len(events),'data_source':'SEALED_ARCHIVED_SCOPED_KOTLIN_REPLAY_NOT_NEW_FULL_WORKER','aggregate_by_scope':{k:dict(sorted(c.items())) for k,c in sorted(scopes.items())},'protected_access':False,'new_photometry':0,'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0},sort_keys=True,indent=2,allow_nan=False))
