import ast,zipfile,hashlib,json,collections,pathlib,struct
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins=ast.literal_eval(next(x.value for x in ast.parse((R/'terminal-history-binding/verify.py').read_text()).body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES' for t in x.targets)))
seen=set();count=collections.Counter();cases={};morph={}
def walk(o):
 if isinstance(o,list):
  for v in o:walk(v)
 elif isinstance(o,dict):
  for k,v in o.items():
   if k=='crossTrendEvidence':
    status=v.get('status')if isinstance(v,dict)else 'NULL';count[status]+=1
    if status=='EVALUATED':
     c=v['individualCovarianceReview']['jointControlStack'];key=tuple(c[x]for x in ('periodDays','epochBtjd','durationHours'))
     entry={'original':v['original'],'alternate':v['alternate'],'corroboratedReviewOnly':v['corroboratedReviewOnly'],'wotanAlternate':{k:x for k,x in v['wotanAlternate'].items() if k!='morphologyResearchEvidence'}}
     old=cases.setdefault(key,entry);assert old==entry
     for label,record in [('REFERENCE',v),('WOTAN',v['wotanAlternate'])]:
      if 'morphologyResearchEvidence' in record:
       ev=record['morphologyResearchEvidence'];assert len(ev)==4
       old=morph.setdefault((key,label),ev);assert old==ev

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
assert len(cases)==2 and count=={'NULL':14,'EVALUATED':9,'UNAVAILABLE_NON_NATIVE_OR_RESIDUAL':3},(count,len(cases))
prior=json.loads((R/'terminal-physical-shapes-reconstruction/LOCAL_EXPECTED.json').read_text());out=[];binary=bytearray(struct.pack('>i',2))
for k,v in sorted(cases.items()):
 c=next(c for c in prior['cases']if tuple(c['clock'])==k)
 binary.extend(struct.pack('>i4d',c['index'],*k,c['reference_depth']))
 out.append({'clock_index':c['index'],'expected':v,'morphology':{label:morph[(k,label)]for label in ['REFERENCE','WOTAN']if (k,label)in morph}})
(P/'CLOCKS.bin').write_bytes(binary);(P/'LOCAL_EXPECTED.json').write_text(json.dumps({'cases':out,'occurrences':dict(count),'clock_sha256':H(binary)},indent=2,sort_keys=True)+'\n')
print('ACTUAL_CROSS_TREND_CASES',len(out),dict(count))
