"""Public paired early/late metadata only; no protected roster or observation access."""
import ast,hashlib,io,contextlib,importlib.util,json,csv,collections,gzip,re
from pathlib import Path
from decimal import Decimal as D
from fractions import Fraction as F
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
P=Path(__file__).parent;R=P.parent/'public-precision-frame';S=P.parent/'public-sector109-complete';E=P.parent/'public-sector109-paired-precision';L=P.parent/'public-native-late-extension';H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw)
# Read only public source metadata; independently verified S109 parsing.
spec=importlib.util.spec_from_file_location('public_sector109_audit',S/'audit.py');a=importlib.util.module_from_spec(spec)
with contextlib.redirect_stdout(io.StringIO()):spec.loader.exec_module(a)
p=R;d=p/'raw'
s=(R/'analyse.py').read_bytes();assert H(s)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'
funcs=[x for x in ast.parse(s.decode()).body if isinstance(x,ast.FunctionDef)and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'))
s=(R/'cross_half.py').read_bytes();assert H(s)=='bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8'
funcs=[x for x in ast.parse(s.decode()).body if isinstance(x,ast.FunctionDef)and x.name=='match'];assert len(funcs)==1;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_matching','exec'))
fields={0.5:'rrmscdpp00p5',1:'rrmscdpp01p0',2:'rrmscdpp02p0',3:'rrmscdpp03p0'}
def cdpp_parse(b,sec):
 ls=b.decode('utf-8-sig').splitlines();assert any(f'Sector: {sec};'in x and 'Native Cadence: 2-min;'in x for x in ls[:5])
 rows=csv.DictReader(x for x in ls if not x.startswith('#')and x.strip());rows.fieldnames=[x.strip()for x in rows.fieldnames];out={}
 for r in rows:
  t=int(r['ticid']);assert t not in out;out[t]={dur:a.positive(r[k])for dur,k in fields.items()}
 return out
def parse_native(b,sec,kind):
 ls=b.decode('ascii').splitlines();assert ls[0]=='#!/bin/sh'and len(ls)>1
 pat=re.compile(fr'curl -C - -L -o (tess\d{{13}}-s{sec:04}-(\d{{16}})-\d{{4}}-s_{kind}\.fits) https://mast\.stsci\.edu/api/v0\.1/Download/file/\?uri=mast:TESS/product/\1')
 out=collections.defaultdict(set);n=0;dups=0
 for line in ls[1:]:
  m=pat.fullmatch(line);assert m;t=int(m[2]);stem=m[1].removesuffix('_'+kind+'.fits');assert t>0;n+=1;dups+=stem in out[t];out[t].add(stem)
 assert not dups
 return out,n
acq=json.loads((P/'ACQUISITION.json').read_bytes());assert H(raw)==acq['plan_sha256']
keys={(r['sector'],r['kind']):r for r in acq['receipts']if r['status']=='DOWNLOADED'};old=json.loads((L/'ACQUISITION.json').read_bytes());assert all(r['outcome']=='PUBLIC_INDEX_BYTES_RETAINED'for r in old['receipts']);old_by={r['sector']:r for r in old['receipts']}
late=collections.defaultdict(list);late_detail=[]
for t in a.base:late[t].append(((109,*a.planned[t]),{dur:a.cdpp[t][k]for dur,k in fields.items()}))
late_detail.append({'sector':109,'exact_LC_TP_planned_CDPP':len(a.base),'native_LC':len(a.lc),'native_TP':len(a.tp)})
for sec in (105,106,107,108):
 if not all((sec,k)in keys for k in ('TP','CDPP')):continue
 b=(L/f'S{sec}.sh.txt').read_bytes();assert H(b)==old_by[sec]['sha256'];lc,nl=parse_native(b,sec,'lc')
 b=(P/f'S{sec}-TP.txt').read_bytes();assert H(b)==keys[sec,'TP']['sha256'];tp,nt=parse_native(b,sec,'tp')
 ex={t for t in lc.keys()&tp.keys()if len(lc[t])==len(tp[t])==1 and lc[t]==tp[t]}
 b=(P/f'S{sec}-CDPP.txt').read_bytes();assert H(b)==keys[sec,'CDPP']['sha256'];cdpp=cdpp_parse(b,sec)
 pl,pr=safe_file('targetlist',sec);assert pl is not None;det,n,bad=tl_parse(pl,sec);assert bad==0
 join=ex&cdpp.keys()&det.keys()
 for t in sorted(join):
  assert len(det[t])==1 and None not in det[t]
  late[t].append((next(iter(det[t])),cdpp[t]))
 late_detail.append({'sector':sec,'native_LC':nl,'native_TP':nt,'unique_exact_LC_TP':len(ex),'CDPP_rows':len(cdpp),'exact_LC_TP_planned_CDPP':len(join)})
assert len(late_detail)>1,'no additional exact late sector, no repeated baseline execution justified'
# Prior four early full native CDPP tables, exact public native LC and geometry.
ea=json.loads((E/'NEXT_ACQUISITION.json').read_bytes());assert H((E/'NEXT_FROZEN.json').read_bytes())==ea['freeze_sha256'];er={x['sector']:x for x in ea['receipts']if x['status']=='DOWNLOADED'};assert set(er)=={31,32,33,34}
nc=json.loads((R/'NATIVE_FRAME_ACQUISITION.json').read_bytes());assert nc['requested']==nc['verified']==100
early={s:{}for s in er};pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
for q in nc['all_receipts']:
 b=(R/'native-index-raw'/q['name']).read_bytes();assert H(b)==q['sha256'] and len(b)==q['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==q['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups())
  if s in early and t in late:assert t not in early[s];early[s][t]=line
pairs=[];early_detail=[]
for sec in sorted(er):
 b=(E/f'cdpp-S{sec:03}.csv').read_bytes();assert H(b)==er[sec]['sha256'];cdpp=cdpp_parse(b,sec)
 pl,pr=safe_file('targetlist',sec);assert pl is not None;det,n,bad=tl_parse(pl,sec);assert bad==0
 join=set(early[sec])&cdpp.keys()&det.keys()
 early_detail.append({'sector':sec,'native_common_any_late':len(early[sec]),'native_planned_CDPP_exact_join':len(join)})
 for t in sorted(join):
  assert len(det[t])==1 and None not in det[t]
  for y,B in late[t]:pairs.append((t,next(iter(det[t])),y,cdpp[t],B))
assert len(pairs)==len({(t,x,y)for t,x,y,*_ in pairs})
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
baseline=[r for r in pairs if r[2][0]==109];assert len(baseline)==4453 and capacity(baseline)['hosts']==3814
out={};checks=0
for dur in fields:
 for dep in (50,80,120,300,800):
  v=[];qq=[]
  for t,x,y,A,B in pairs:
   n=A[dur];m=B[dur]
   if n is None or m is None:continue
   v.append((t,x,y,A,B));bound=F(dep**2*14)
   good=(F(71,10)*F(n))**2<=bound and (F(71,10)*F(m))**2<=bound
   assert good==(D(dep)**2*14>=(D('7.1')*n)**2 and D(dep)**2*14>=(D('7.1')*m)**2);checks+=1
   if good:qq.append((t,x,y,A,B))
  out[f'{dur}h_{dep}ppm']={'finite_pairs':len(v),'all_joined':capacity(qq),'S109_only':capacity([r for r in qq if r[2][0]==109])}
result={'scope':plan['scope'],'plan_sha256':H(raw),'late_sector_detail':late_detail,'early_sector_detail':early_detail,'late_distinct_hosts':len(late),'all_paired_geometry':capacity(pairs),'S109_only_geometry':capacity(baseline),'decimal_rational_checks':checks,'design':out,'actual_observing_masks_and_temporal_covariance_unverified':True,'TCE_labels_not_used':True,'protected_access':False,'photometry_downloads':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(result,sort_keys=True,indent=2))
