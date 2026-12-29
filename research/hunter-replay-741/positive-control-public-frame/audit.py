"""Public positive-control geometry feasibility; no private/protected identities or outcomes."""
import ast,csv,collections,decimal,gzip,hashlib,io,json,re,sys
from pathlib import Path
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
sys.setrecursionlimit(5000);H=lambda b:hashlib.sha256(b).hexdigest();base=Path(sys.argv[1]);here=Path(__file__).parent;p=base/'public-precision-frame';d=p/'raw'
planraw=(here/'PLAN.json').read_bytes();plan=json.loads(planraw)
def read(path,sha):
 b=path.read_bytes();assert H(b)==sha,path;return b
def table(path,sha):return list(csv.DictReader(io.StringIO(read(path,sha).decode('utf-8-sig'))))
toi=table(base/'ctoi-prospective-metadata/tois.csv',plan['pins']['toi']);ps=table(p/'catalogue-raw/pscomppars-rows.csv',plan['pins']['ps_composite']);assert len(toi)==8198 and len(ps)==6488
hosts=set()
for v in ps:
 if v['tic_id'].strip() and v['tran_flag'].strip()=='1':
  m=re.fullmatch(r'TIC\s+(\d+)',v['tic_id'].strip(),re.I);assert m;hosts.add(int(m[1]))
def positive(v):
 try:
  x=decimal.Decimal(v.strip());return x if x.is_finite() and x>0 else None
 except decimal.InvalidOperation:return None
def depth(x):
 return next((label for t,label in [(50,'<50'),(80,'50-<80'),(120,'80-<120'),(300,'120-<300'),(800,'300-<800')] if x<t),'>=800')
def period(x):
 return next((label for t,label in [(decimal.Decimal('.6'),'<0.6'),(2,'0.6-<2'),(8,'2-<8')] if x<t),'>=8')
events=[];missing=0;bad=[];cp=0
for v in toi:
 if v['TFOPWG Disposition'].strip() not in ('CP','KP'):continue
 cp+=1;tic=int(v['TIC ID']);per=positive(v['Period (days)']);dur=positive(v['Duration (hours)']);dep=positive(v['Depth (ppm)'])
 if None in (per,dur,dep):missing+=1;continue
 if dur>=per*6:bad.append(tic);continue
 events.append((tic,v['TOI'],depth(dep),period(per),tic in hosts))
assert len({x[1] for x in events})==len(events)
positive_hosts={x[0] for x in events};corroborated={x[0] for x in events if x[4]}
ss=read(p/'analyse.py','b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315')
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'))
ss=read(p/'cross_half.py','bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8');funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name=='match'];assert len(funcs)==1;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_matching','exec'))
a=json.loads(read(p/'NATIVE_FRAME_ACQUISITION.json',plan['pins']['native_acquisition']));assert a['verified']==100 and a['deferred']==0
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');data=collections.defaultdict(dict);n=0
for x in a['all_receipts']:
 b=(p/'native-index-raw'/x['name']).read_bytes();assert H(b)==x['sha256'] and len(b)==x['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==x['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups());n+=1
  if t not in positive_hosts:continue
  assert t not in data[s];data[s][t]=line
assert n==1644081
early=collections.defaultdict(list);late=collections.defaultdict(list);allsectors=collections.defaultdict(list);unjoined=0
for s in sorted(data):
 b,r=safe_file('targetlist',s);assert b is not None
 ds,rows,bad0=tl_parse(b,s);assert bad0==0
 for t in data[s]:
  if t not in ds or len(ds[t])!=1 or None in ds[t]:unjoined+=1;continue
  node=next(iter(ds[t]));allsectors[t].append(s);(early if s<=54 else late)[t].append(node)
def calc(ev):
 h={x[0] for x in ev};common=h&early.keys()&late.keys();edge=collections.defaultdict(list)
 for t in sorted(common):
  for aa in early[t]:
   for bb in late[t]:edge[aa,bb].append(t)
 if not edge:return {'events':len(ev),'hosts':len(h),'native_ge2_hosts':sum(len(allsectors[t])>=2 for t in h),'cross_half_hosts':0,'detector_upper':0,'distinct_host_witness':0}
 adj=collections.defaultdict(list)
 for aa,bb in sorted(edge):adj[aa].append(bb)
 geom,cover=match(adj);A=sorted(adj);B=sorted({b for a,b in edge});ia={a:i for i,a in enumerate(A)};ib={b:i for i,b in enumerate(B)}
 ij=[(ia[a],ib[b]) for a,b in edge];ii,jj=zip(*ij);G=csr_matrix((np.ones(len(ii),dtype=np.int8),(ii,jj)),shape=(len(A),len(B)))
 other=maximum_bipartite_matching(G,perm_type='column');assert int(np.sum(other!=-1))==len(geom)==cover
 chosen={(a,b):edge[a,b] for a,b in geom.items()};w,wc=match(chosen);assert len(set(w.values()))==len(w)==wc and all(t in chosen[k] for k,t in w.items())
 return {'events':len(ev),'hosts':len(h),'native_ge2_hosts':sum(len(allsectors[t])>=2 for t in h),'cross_half_hosts':len(common),'distinct_detector_pair_edges':len(edge),'detector_upper':len(geom),'distinct_host_witness':len(w),'exact_geometry_and_distinct_host_maximum_proven':len(w)==len(geom)}
output={'scope':plan['scope'],'plan_sha256':H(planraw),'all_CP_KP_rows':cp,'missing_required_positive_period_depth_duration':missing,'outside_original_fixed_shape_duration_geometry':len(bad),'complete_geometry_rows':len(events),'complete_hosts':len(positive_hosts),'NASA_transiting_host_corrob_events':sum(x[4] for x in events),'NASA_transiting_host_corrob_hosts':len(corroborated),'native_join_unresolved_rows':unjoined,'all_complete':calc(events),'host_corrob_only':calc([x for x in events if x[4]]),'by_depth':{},'by_period':{},'protected_roster_access':False,'photometry_downloads':0,'cohort_selected':False,'certified_independent_controls':0,'FAP':None}
for name in ['<50','50-<80','80-<120','120-<300','300-<800','>=800']:
 output['by_depth'][name]=calc([x for x in events if x[4] and x[2]==name and x[3]!='<0.6'])
for name in ['<0.6','0.6-<2','2-<8','>=8']:
 output['by_period'][name]=calc([x for x in events if x[4] and x[3]==name])
print(json.dumps(output,indent=2,sort_keys=True))
