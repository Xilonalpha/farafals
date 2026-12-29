"""Public planned detector assignment versus existing reference metadata, aggregate-only."""
import ast,collections,csv,hashlib,io,json,re,sys
from pathlib import Path
p=Path(__file__).parent;src=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'raw'
raw=(p/'PARITY_PLAN.json').read_bytes();assert H(raw)=='2a8370de91dadb424d21bc07991b1221b96969b1531783241c7a0cfbba45e8c2';plan=json.loads(raw)
assert H(src.read_bytes())==plan['reference_geometry_sha256'];assert H((p/'PLAN.json').read_bytes())==plan['public_frame_plan_sha256']
ss=(p/'analyse.py').read_bytes();assert H(ss)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4
exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_analysis_functions','exec'))
groups=collections.defaultdict(list);n=0
for line in src.open():
 x=json.loads(line)['acquisition'];n+=1
 if x['status']=='TRANSFERRED_VERIFIED':
  s=int(x['sector']);groups[s].append((int(x['tic']),(s,int(x['camera']),int(x['ccd']))))
assert n==20000 and sum(map(len,groups.values()))==19973
tot=collections.Counter();out=[]
for s,rr in sorted(groups.items()):
 b,r=safe_file('targetlist',s);c=collections.Counter();c['admitted_reference_products']=len(rr)
 if b is None:c['targetlist_unavailable']=len(rr)
 else:
  try:data,_,_=tl_parse(b,s)
  except (AssertionError,ValueError,TypeError,KeyError,UnicodeError):data=None
  if data is None:c['targetlist_schema_unresolved']=len(rr)
  else:
   for t,det in rr:
    if t not in data:c['TIC_missing_from_planned_list']+=1
    elif len(data[t])!=1 or None in data[t]:c['ambiguous_or_invalid_assignment']+=1;c['ambiguous_contains_actual']+=det in data[t]
    elif det in data[t]:c['unique_exact_detector_match']+=1
    else:c['unique_detector_mismatch']+=1
 tot.update(c);out.append({'sector':s,'source_sha256':r['sha256'] if r else None,'counts':dict(sorted(c.items()))})
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'counts':dict(sorted(tot.items())),'sectors':out,'protected_access':False,'new_photometry':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
