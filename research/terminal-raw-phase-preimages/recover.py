import ast,collections as C,hashlib,json,math,struct,sys,gzip,pathlib,contextlib,io
P=pathlib.Path(__file__).resolve().parent; R=pathlib.Path(sys.argv[1]).resolve(); H=lambda b:hashlib.sha256(b).hexdigest()
orig=R/'exact-app-cumulative-replay/rebuild_actual_gates.py'
source=orig.read_bytes(); assert H(source)=="9039965394fbc5cc2d97744af41adc1214c2b83d78b0ff285f1b95c66611793b"; tree=ast.parse(source)
# Insert capture outside the verified arithmetic: the original event bytes are an atomic preimage.
# Wrap compile only for the already pinned phase_measure AST, adding one append after its original h.update(b).
import builtins
real_compile=builtins.compile; buffers=[]; receipts=[]; orig_result=None
class Hook(ast.NodeTransformer):
 def visit_Expr(self,node):
  if ast.unparse(node)=='h.update(b)':return [node,ast.Expr(ast.Call(ast.Attribute(ast.Name('_raw_event_bytes',ast.Load()),'append',ast.Load()),[ast.Name('b',ast.Load())],[]))]
  return node
# Do not intercept ordinary imports or other compile operations.
def my_compile(obj,filename,mode,*args,**kwargs):
 if isinstance(obj,ast.Module) and filename.endswith('independent_digest.py') and any(isinstance(n,ast.FunctionDef)and n.name=='phase_measure' for n in obj.body):
  obj=ast.fix_missing_locations(Hook().visit(obj))
 return real_compile(obj,filename,mode,*args,**kwargs)
# Change only the assignment calling phase_measure to clear/copy the original octets; capture result after the unchanged equality check.
s=source.decode(); old='got=phase_measure(e,p,h,d,phase) if phase==0 or primary is not None else None'; assert s.count(old)==1
s=s.replace(old,'_raw_event_bytes.clear(); '+old)
old2="counts['exact' if good else 'mismatch']+=1";assert s.count(old2)==1
s=s.replace(old2,old2+"\n   assert good; _capture(tic,pn,side,p,e,h,d,v,q,got,bytes().join(_raw_event_bytes))")
def capture(tic,pn,side,p,e,h,d,v,q,got,raw):
 if got is None:assert not raw
 else:assert H(raw)==q['operandsSha256'] and len(raw)==77*q['allEventsIncludingSingletons']
 receipts.append({'tic':tic,'pass':pn,'side':side,'clock_bits':[struct.pack('>d',x).hex()for x in (p,e,h,d)],'receipt_sha256':H(json.dumps(v,sort_keys=True).encode()),'phase':q,'raw_hex':raw.hex()})
ns={'__name__':'__main__','_raw_event_bytes':[],'_capture':capture,'compile':my_compile}
# compile is resolved in replay globals, not installed globally.
with contextlib.redirect_stdout(io.StringIO()) as f:exec(real_compile(s,str(orig),'exec'),ns)
result=json.loads(f.getvalue());prior_bytes=(R/'exact-app-cumulative-replay/gate-rebuild.json').read_bytes();assert H(prior_bytes)=='38a32af00a8498e14552c3eef08b6ca2adef63a4668e466e42429a9d41d487ed';prior=json.loads(prior_bytes);assert result==prior
# Independent decoder of binary values, preserving unknown and per-event values, no statistical aggregation assumptions.
c=C.Counter();route=C.Counter();phas=C.Counter(); seen=set();rows=[]
for rec in receipts:
 q=rec['phase'];key=(rec['receipt_sha256'],q['percent']);assert key not in seen;seen.add(key)
 raw=bytes.fromhex(rec['raw_hex']);c['phase_receipts']+=1
 if not raw:assert q['status']=='UNAVAILABLE_NO_GATE_OPERANDS';c['unavailable']+=1;continue
 assert H(raw)==q['operandsSha256'];c['measured']+=1;ev=list(struct.iter_unpack('>iqii7d?',raw));scores=[];supported=covered=0;cycles=set()
 for phase,k,n,hits,base,noise,amplitude,rho,deficit,var,inflation,flag in ev:
  assert phase==q['percent'] and k not in cycles and n>=1 and 0<=hits<=n;cycles.add(k)
  assert 0<=rho<=1 and noise>=0 and amplitude>0 and var>=0 and inflation>=1
  denom=math.sqrt(var*inflation);expected=hits>=2 and math.isfinite(deficit) and deficit>0 and deficit>=3*denom;assert expected==flag
  supported+=flag;covered+=n>=2;c['event_instances']+=1;c['singleton_instances']+=n==1;c['event_support']+=flag
  if math.isfinite(denom) and denom>0 and math.isfinite(deficit) and math.isfinite(deficit/denom):scores.append(deficit/denom)
 assert len(ev)==q['allEventsIncludingSingletons'] and supported==q['gateSupported'] and covered==q['gateCovered'] and len(scores)==q['finiteConditionalRatios'] and len(ev)-len(scores)==q['nonrepresentableConditionalRatios']
 def same(a,b):return a is b if a is None or b is None else struct.pack('>d',a)==struct.pack('>d',b)
 assert same(max(scores) if scores else None,q['maxSignedDeficitOverConditionalScale']) and same(min(scores) if scores else None,q['minSignedDeficitOverConditionalScale'])
 c['finite_ratios']+=len(scores);c['nonrepresentable_ratios']+=len(ev)-len(scores);c['raw_bytes']+=len(raw);route[rec['side']]+=1;phas[str(q['percent'])]+=1
assert c['phase_receipts']==412 and c['measured']==407 and c['event_instances']==9747
body=json.dumps(receipts,sort_keys=True,separators=(',',':'),allow_nan=False).encode(); compressed=gzip.compress(body,mtime=0);(P/'LOCAL_PHASE_PREIMAGES.json.gz').write_bytes(compressed);assert gzip.decompress(compressed)==body
print(json.dumps({'scope':'RECOVERED_ACTUAL_VISITED_EVENT_WORDS_NOT_FULL_FAMILY_OR_FAP','counts':dict(c),'measured_by_side':dict(route),'measured_by_phase':dict(phas),'source_sha256':H(source),'original_verified_replay_matches':True,'local_preimage_uncompressed_sha256':H(body),'local_preimage_gzip_sha256':H(compressed),'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True))
