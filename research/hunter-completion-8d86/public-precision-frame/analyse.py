"""Public metadata only. Aggregate geometry capacity, no protected membership check."""
import csv,collections,hashlib,io,json,math,re,sys
from fractions import Fraction as F
from pathlib import Path
p=Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();d=p/'raw'
raw=(p/'PLAN.json').read_bytes();assert H(raw)=='7815b1468d5ff0e69640a114cf4011ffd6653a72d6160f12778bf1f7ec9e6db1';plan=json.loads(raw)
# Only previously collected public metadata. No read of any private or protected roster.
def safe_file(provider,sector):
 stem=f'{provider}-S{sector:03}'
 # Distinct alternate source may supply missing CDPP only, when separately authorized by bounded acquisition plan.
 for sub in (d,p/'fallback'):
  receipt=sub/(stem+'.json');body=sub/(stem+'.csv')
  if not receipt.exists():continue
  r=json.loads(receipt.read_text())
  if not body.exists() or r.get('status')!='DOWNLOADED':continue
  b=body.read_bytes();assert H(b)==r['sha256'] and r['sector']==sector and r['provider']==provider
  return b,r
 return None,None
def lines(b):
 return (x for x in io.StringIO(b.decode('utf-8-sig')) if x.strip() and not x.startswith('#'))
def integer(s):
 assert re.fullmatch('[1-9][0-9]*',s.strip()),'invalid integer metadata'
 return int(s)
def cdpp_parse(b,sector):
 assert re.search(fr'Sector:\s*{sector};\s*Native Cadence:\s*2-min;',b[:1000].decode('utf-8-sig')),'native cadence/sector header mismatch'
 rd=csv.DictReader(lines(b));fields=[x.strip() for x in rd.fieldnames];rd.fieldnames=fields
 assert {'ticid','rrmscdpp01p0'}<=set(fields)
 data={};invalid=0
 for r in rd:
  t=integer(r['ticid']);assert t not in data,'duplicate TIC in CDPP'
  try:v=F(r['rrmscdpp01p0'].strip());assert v>0
  except (ValueError,TypeError,ZeroDivisionError,AttributeError,AssertionError):v=None;invalid+=1
  data[t]=v
 return data,invalid
def tl_parse(b,sector):
 text=b[:1500].decode('utf-8-sig',errors='strict');assert re.search(fr'\bsector\s*0*{sector}\b',text,re.I),'target list sector label mismatch'
 rd=csv.DictReader(lines(b));rd.fieldnames=[x.strip() for x in rd.fieldnames];assert {'TICID','Camera','CCD'}<=set(rd.fieldnames)
 data=collections.defaultdict(set);n=0;bad=0
 for r in rd:
  n+=1;t=integer(r['TICID'])
  try:cam,ccd=int(r['Camera']),int(r['CCD']);assert cam in range(1,5) and ccd in range(1,5)
  except (ValueError,TypeError,AssertionError):bad+=1;data[t].add(None);continue
  data[t].add((sector,cam,ccd))
 return data,n,bad
def matching(edge_candidates,used):
 # With no shared sector nodes across pairings, this is a constructive geometric witness.
 # Stable candidate representative chosen by SHA of public sector and TIC decimal; never membership.
 adj=collections.defaultdict(list);eligible={}
 for edge,candidates in sorted(edge_candidates.items()):
  a,b=edge;free=[t for t in candidates if t not in used]
  if not free:continue
  eligible[edge]=free;adj[a].append(b)
 matchB={}
 def visit(a,seen):
  for b in sorted(adj[a]):
   if b in seen:continue
   seen.add(b)
   if b not in matchB or visit(matchB[b],seen):matchB[b]=a;return True
  return False
 for a in sorted(adj):visit(a,set())
 matchA={a:b for b,a in matchB.items()};assert len(matchA)==len(matchB)
 ZA=set(adj)-set(matchA);ZB=set();q=list(ZA)
 for a in q:
  for b in adj[a]:
   if matchA.get(a)==b or b in ZB:continue
   ZB.add(b)
   if b in matchB and matchB[b] not in ZA:ZA.add(matchB[b]);q.append(matchB[b])
 coverA=set(adj)-ZA;coverB=ZB;assert all(a in coverA or b in coverB for a,b in eligible) and len(coverA)+len(coverB)==len(matchB)
 witness=[]
 for b,a in sorted(matchB.items()):
  free=[t for t in eligible[a,b] if t not in used]
  if not free:continue # same TIC may have multiple edges only if ambiguous input; handled fail closed
  t=min(free,key=lambda t:(H(f'PUBLIC-METADATA-FRAME-V1:{a[0]}:{b[0]}:{t}'.encode()),t));used.add(t);witness.append((t,a,b))
 assert len(witness)==len(matchB)
 return len(matchB),witness
target={};precision={};sectorrows=[]
for e in plan['entries']:
 s=e['sector'];tb,tr=safe_file('targetlist',s);cb,cr=safe_file('cdpp',s);info={'sector':s,'targetlist_downloaded':tb is not None,'cdpp_downloaded':cb is not None}
 if tb is not None:
  try:
   t,n,bad=tl_parse(tb,s);target[s]=t;info.update(target_rows=n,target_unique_TICs=len(t),target_multiple_detector_or_invalid=sum(len(x)!=1 or None in x for x in t.values()),target_invalid_assignment_rows=bad)
  except (AssertionError,ValueError,UnicodeError,KeyError,TypeError):info['targetlist_schema_unresolved']=True
 if cb is not None:
  try:
   c,invalid=cdpp_parse(cb,s);precision[s]=c;info.update(cdpp_unique_TICs=len(c),cdpp_invalid_1h=invalid)
  except (AssertionError,ValueError,UnicodeError,KeyError,TypeError):info['cdpp_schema_unresolved']=True
 if s in target and s in precision:info['TIC_join_count']=len(set(target[s])&set(precision[s]))
 sectorrows.append(info)
depths=[50,80,120,300,800];summ={d:collections.Counter() for d in depths};unique={d:set() for d in depths};used={d:set() for d in depths};witnesses={d:[] for d in depths};pairrows=[];geom_used=set();geom_universe=set();geom_upper_sum=0;geom_witness=[];geom_instances=0
for a,b in plan['fixed_sector_pairs']:
 info={'sectors':[a,b],'target_pair_available':a in target and b in target,'precision_pair_available':a in precision and b in precision}
 if a in target and b in target:
  both=set(target[a])&set(target[b]);info['planned_common_TICs']=len(both)
  uniquegeo={t:(next(iter(target[a][t])),next(iter(target[b][t]))) for t in both if len(target[a][t])==len(target[b][t])==1 and None not in target[a][t] and None not in target[b][t]};info['common_unique_detector_assignment']=len(uniquegeo)
  geom_universe.update(uniquegeo);geom_instances+=len(uniquegeo);gedges=collections.defaultdict(list)
  for t,ab in uniquegeo.items():gedges[ab].append(t)
  upper,_=matching(gedges,set());ng,gw=matching(gedges,geom_used);geom_upper_sum+=upper;geom_witness.extend(gw);info['unrestricted_geometry_upper']=upper;info['unrestricted_unique_TIC_witness']=ng
  if a in precision and b in precision:
   got=[t for t in uniquegeo if precision[a].get(t) is not None and precision[b].get(t) is not None];info['common_precision_and_unique_detector']=len(got);detail=[]
   for depth in depths:
    qualified=[t for t in got if all((F(71,10)*precision[s][t])**2<=depth**2*14 for s in (a,b))]
    edges=collections.defaultdict(list)
    for t in qualified:edges[uniquegeo[t]].append(t)
    upper,w=matching(edges,set());n,w=matching(edges,used[depth]);witnesses[depth].extend(w);unique[depth].update(qualified)
    summ[depth]['pair_configurations']+=1;summ[depth]['contextual_candidate_pair_instances']+=len(qualified);summ[depth]['geometry_upper_sum_per_sector_pair']+=upper;summ[depth]['globally_unique_TIC_geometry_witness']+=n
    detail.append({'depth_ppm':depth,'candidate_pair_instances':len(qualified),'detector_edges':len(edges),'geometry_upper':upper,'unique_TIC_witness':n})
   info['depth_design']=detail
 pairrows.append(info)
for depth in depths:
 c=summ[depth];c['unique_public_TIC_candidates']=len(unique[depth]);assert c['globally_unique_TIC_geometry_witness']==len(used[depth])==len(witnesses[depth])
 nodes=[node for _,a,b in witnesses[depth] for node in (a,b)];assert len(nodes)==len(set(nodes))
 # Only cryptographic witness identity summary, not a released cohort.
 c['deterministic_witness_sha256']=H(json.dumps(witnesses[depth],separators=(',',':')).encode())
gn=[node for _,a,b in geom_witness for node in (a,b)];assert len(gn)==len(set(gn)) and len(geom_used)==len(geom_witness)
out={'scope':plan['scope'],'plan_sha256':H(raw),'targetlist_schema_valid_sectors':len(target),'cdpp_schema_valid_sectors':len(precision),'both_schema_valid_sectors':len(set(target)&set(precision)),'target_pair_available':sum(x['target_pair_available'] for x in pairrows),'both_pair_available':sum(x['target_pair_available'] and x['precision_pair_available'] for x in pairrows),'sector_aggregates':sectorrows,'pair_aggregates':pairrows,'design_aggregate':{str(k):dict(v) for k,v in summ.items()},'unrestricted_planned_geometry':{'candidate_pair_instances':geom_instances,'unique_public_TIC_candidates':len(geom_universe),'geometry_upper_sum_per_sector_pair':geom_upper_sum,'globally_unique_TIC_geometry_witness':len(geom_witness),'witness_sha256':H(json.dumps(geom_witness,separators=(',',':')).encode())},'protected_access':False,'new_photometry':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
