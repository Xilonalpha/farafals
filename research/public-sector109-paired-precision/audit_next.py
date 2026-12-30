"""Public paired native metadata and precision only, no protected data or observations."""
from pathlib import Path
import ast,hashlib,io,contextlib,sys,json,csv,collections,gzip,re,sqlite3
from decimal import Decimal as D
from fractions import Fraction as F
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
P=Path(__file__).parent;R=P.parent/'public-precision-frame';S=P.parent/'public-sector109-complete';H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw)
assert H((S/'SECTOR_RESULT.json').read_bytes())==plan['previous_sector_result_sha256']
fr=(P/'NEXT_FROZEN.json').read_bytes();frozen=json.loads(fr);assert H((P/'NEXT_PLAN.json').read_bytes())==frozen['policy_sha256']
acq=json.loads((P/'NEXT_ACQUISITION.json').read_bytes());assert H(fr)==acq['freeze_sha256']
available={r['sector']:r for r in acq['receipts']if r['status']=='DOWNLOADED'};assert available and set(available)<={r['sector']for r in frozen['chosen_order']}
plan['early_sectors']=sorted(available)

# Specific public original sector109 code (no protected data); use explicit absolute path, no module collision.
import importlib.util
spec=importlib.util.spec_from_file_location('public_sector109_audit',S/'audit.py');a=importlib.util.module_from_spec(spec)
with contextlib.redirect_stdout(io.StringIO()):spec.loader.exec_module(a)
p=R;d=p/'raw'
s=(R/'analyse.py').read_bytes();assert H(s)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'
funcs=[x for x in ast.parse(s.decode()).body if isinstance(x,ast.FunctionDef)and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'))
s=(R/'cross_half.py').read_bytes();assert H(s)=='bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8'
funcs=[x for x in ast.parse(s.decode()).body if isinstance(x,ast.FunctionDef)and x.name=='match'];assert len(funcs)==1;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_matching','exec'))
rec=json.loads((R/'NATIVE_FRAME_ACQUISITION.json').read_bytes());assert rec['requested']==rec['verified']==100
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');early={s:{}for s in plan['early_sectors']};candidate=a.base
for q in rec['all_receipts']:
 b=(R/'native-index-raw'/q['name']).read_bytes();assert H(b)==q['sha256'] and len(b)==q['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==q['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups())
  if s in early and t in candidate:
   assert t not in early[s];early[s][t]=line
fields={0.5:'rrmscdpp00p5',1:'rrmscdpp01p0',2:'rrmscdpp02p0',3:'rrmscdpp03p0'};pairs=[];states=[]
for sec in plan['early_sectors']:
 stem=f'cdpp-S{sec:03}';body=P/(stem+'.csv');receipt=available[sec];assert receipt['status']=='DOWNLOADED'and receipt['provider']=='cdpp'and receipt['sector']==sec
 b=body.read_bytes();assert H(b)==receipt['sha256']
 ls=b.decode('utf-8-sig').splitlines();assert any(f'Sector: {sec};'in x and 'Native Cadence: 2-min;'in x for x in ls[:5])
 rows=csv.DictReader(x for x in ls if not x.startswith('#')and x.strip());rows.fieldnames=[x.strip()for x in rows.fieldnames];earlycd={}
 for r in rows:
  t=int(r['ticid']);assert t not in earlycd;earlycd[t]={dur:a.positive(r[k])for dur,k in fields.items()}
 pl,pr=safe_file('targetlist',sec);assert pl is not None
 det,n,bad=tl_parse(pl,sec);assert bad==0
 join=set(early[sec])&earlycd.keys()&det.keys()
 for t in sorted(join):
  assert len(det[t])==1 and None not in det[t]
  pairs.append((t,next(iter(det[t])),(109,*a.planned[t]),earlycd[t],{dur:a.cdpp[t][k]for dur,k in fields.items()},t in a.events))
 states.append({'sector':sec,'public_early_native_common':len(early[sec]),'early_LC_detector_CDPP_exact_join':len(join),'early_CDPP_sha256':H(b),'early_planned_sha256':H(pl)})
def capacity(rows):
 if not rows:return {'pairs':0,'hosts':0,'edges':0,'detector_max':0,'distinct_TIC_witness':0}
 edge=collections.defaultdict(list)
 for t,x,y,*_ in rows:edge[x,y].append(t)
 adj=collections.defaultdict(list)
 for x,y in sorted(edge):adj[x].append(y)
 m,cover=match(adj);A=sorted(adj);B=sorted({y for x,y in edge});ix={x:i for i,x in enumerate(A)};iy={y:i for i,y in enumerate(B)}
 ij=[(ix[x],iy[y])for x,y in edge];i,j=zip(*ij);G=csr_matrix((np.ones(len(i),dtype=np.int8),(i,j)),shape=(len(A),len(B)))
 other=int(np.sum(maximum_bipartite_matching(G,perm_type='column')!=-1));assert other==len(m)==cover
 g={(x,y):edge[x,y]for x,y in m.items()};w,wc=match(g);assert len(w)==wc and len(set(w.values()))==len(w)
 return {'pairs':len(rows),'hosts':len({r[0]for r in rows}),'edges':len(edge),'detector_max':len(m),'distinct_TIC_witness':len(w),'exact_max_with_distinct_TIC':len(w)==len(m),'independent_scipy':other}
out={};checks=0
for dur in fields:
 for dep in plan['depths_ppm']:
  v=[];l=[]
  for t,x,y,A,B,event in pairs:
   n=A[dur];m=B[dur]
   if n is None or m is None:continue
   v.append((t,x,y,A,B,event));bound=F(dep**2*14)
   good=(F(71,10)*F(n))**2<=bound and (F(71,10)*F(m))**2<=bound
   # independent exact decimal product
   assert good==(D(dep)**2*14>=(D('7.1')*n)**2 and D(dep)**2*14>=(D('7.1')*m)**2);checks+=1
   if good:l.append((t,x,y,A,B,event))
  out[f'{dur}h_{dep}ppm']={'finite_pairs':len(v),'all_joined':capacity(l),'without_S109_TCE':capacity([r for r in l if not r[-1]])}
result={'scope':'NEW_PUBLIC_PAIRED_PRECISION_FROM_S109_AND_PREDECLARED_EARLY_SECTORS','plan_sha256':H((P/'NEXT_PLAN.json').read_bytes()),'freeze_sha256':H(fr),'previous_negative_plan_sha256':H(raw),'earlier_tables':states,'all_paired_geometry':capacity(pairs),'pairs_without_S109_TCE_geometry':capacity([r for r in pairs if not r[-1]]),'decimal_rational_checks':checks,'design':out,'historical_noTCE_is_not_null':True,'actual_observing_masks_and_temporal_covariance_unverified':True,'protected_access':False,'photometry_downloads':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(result,sort_keys=True,indent=2))
