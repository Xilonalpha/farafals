import ast,zipfile,hashlib,json,collections,pathlib,struct
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins=ast.literal_eval(next(x.value for x in ast.parse((R/'terminal-history-binding/verify.py').read_text()).body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES' for t in x.targets)))
seen=set();count=collections.Counter();cases={}
def walk(o):
 if isinstance(o,list):
  for v in o:walk(v)
 elif isinstance(o,dict):
  for k,v in o.items():
   if k=='individualCovarianceReview':
    assert v['status']=='ESTIMATED_ON_A_NOT_VALIDATED_AS_NOISE_LAW';count[v['status']]+=1
    c=v['jointControlStack'];key=tuple(c[x]for x in ('periodDays','epochBtjd','durationHours'))
    old=cases.setdefault(key,v);assert old==v
   if k=='candidateRawJson'and isinstance(v,str):assert H(v.encode())==o['candidateBytesSha256'];walk(json.loads(v))
   else:walk(v)
for a,h in pins.items():
 assert H((R/a).read_bytes())==h
 with zipfile.ZipFile(R/a)as z:
  for f in z.namelist():
   if f.endswith('.json'):
    b=z.read(f);hh=H(b)
    if hh in seen:continue
    seen.add(hh)
    try:walk(json.loads(b))
    except (ValueError,TypeError):pass
assert len(cases)==2 and sum(count.values())==9
prior=json.loads((R/'terminal-joint-stack-reconstruction/LOCAL_EXPECTED.json').read_text())
out=[];binary=bytearray(struct.pack('>i',2))
for k,v in sorted(cases.items()):
 c=next(c for c in prior['cases']if tuple(c['clock'])==k)
 assert c['estimated_outer'] is not None
 amp=v['amplitudePpm']/1e6;jit=v['jitterPpm']/1e6;tau=v['correlationDays'];phase=v['secondaryPhaseFrozenAOrHalfPhase'];depth=c['reference_depth_fraction']
 assert len(v['B'])==1 and len(v['shapeAssumptions'])==3
 binary.extend(struct.pack('>ii8d',c['clock_index'],c['dataset'],*k,depth,amp,tau,jit,phase))
 out.append(dict(index=c['clock_index'],dataset=c['dataset'],clock=k,reference_depth=depth,noise=[amp,tau,jit],shift=phase,shapes=v['shapeAssumptions'],expected=v['B'][0]['fits'],stack=v['B_conditionalStack']))
(P/'CLOCKS.bin').write_bytes(binary);(P/'LOCAL_EXPECTED.json').write_text(json.dumps({'cases':out,'occurrences':dict(count),'clock_sha256':H(binary)},indent=2,sort_keys=True)+'\n')
print('ACTUAL_CONDITIONAL_SHAPE_CASES',len(out),sum(count.values()))
