"""Recompute morphology operands independently from actual replayed series."""
import ast,hashlib,struct,json,pathlib,collections,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
original=(R/'terminal-morphology-capture/independent_morphology.py').read_bytes();assert H(original)=='78625c53f59eabd4c5bbb59832f89f023953f61d7da1e457ef1d40d67db2bcbd'
functions=[n for n in ast.parse(original).body if isinstance(n,ast.FunctionDef)and n.name in {'seqsum','avg','bits','calc','compare'}]
assert len(functions)==5;exec(compile(ast.Module(body=functions,type_ignores=[]),'exact_prior_independent_morphology','exec'),globals())
raw=json.loads((P/'LOCAL_EXPECTED.json').read_text());result=json.loads((P/'RESULT.json').read_text());data={};count=0;errs=[]
for d in result['series']:
 side,label=d['side'],d['trend'];b=pathlib.Path('/tmp/cross-trend-series-'+side+'-'+label+'.bin').read_bytes();assert H(b)==d['sha256'] and len(b)==d['rows']*24
 data[(side,label)]=list(struct.iter_unpack('>ddd',b))
cl=(P/'CLOCKS.bin').read_bytes();assert H(cl)==raw['clock_sha256']
for j,c in enumerate(raw['cases']):
 i,p,e,h,depth=struct.unpack_from('>i4d',cl,4+j*36);assert i==c['clock_index']
 for label in ('REFERENCE','WOTAN'):
  for n,old in enumerate(c['morphology'][label]):
   side='AB'[n%2];trend='ORIGINAL'if n<2 else label
   independent=calc(data[(side,trend)],p,e,h)
   prior={k:old[k]for k in independent}
   compare(independent,prior,f'{i}:{label}:{n}',errs);count+=1
assert count==16 and not errs,(count,errs[:5])
print(json.dumps({'scope':'INDEPENDENT_COMPLETE_MORPHOLOGY_OPERAND_REPLAY','records':count,'raw_field_differences':len(errs),'all_series_sha_verified':True,'protected_access':False,'FAP':None},sort_keys=True))
