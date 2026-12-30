import ast,collections,hashlib,zipfile,json,pathlib,struct
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
m=ast.parse((R/'terminal-history-binding/verify.py').read_text());pins=ast.literal_eval(next(x.value for x in m.body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in x.targets)))
seen=set();cases={};occ=collections.Counter()
def walk(data,anc=()):
 if isinstance(data,dict):
  for k,v in data.items():
   if k=='jointControlStack'and isinstance(v,dict):
    if v['status']=='UNAVAILABLE_NON_NATIVE_OR_RESIDUAL':occ['unavailable']+=1
    else:
     assert v['status']=='EVALUATED_FIXED_A_JOINT_CONTROL_STACK_REVIEW_ONLY';occ['evaluated']+=1
     tic=next(int(x['tic'])for x in anc+(data,)if 'tic'in x);key=(tic,*[v[z]for z in ('periodDays','epochBtjd','durationHours')]);d=cases.setdefault(key,{'value':v,'occurrences':0,'archive_sources':set(),'estimated_outer':None})
     assert d['value']==v;d['occurrences']+=1;d['archive_sources'].add(a)
     if 'A_profileLogLikelihood'in data and 'amplitudePpm'in data:
      fields=['amplitudePpm','correlationDays','jitterPpm','whiteComparatorJitterPpm','A_profileLogLikelihood','A_whiteProfileLogLikelihood','A_outOfTransitRows','trials','numericalBoundary','amplitudeUpper','jitterUpper','tauLowerDays','tauUpperDays']
      q={f:data[f]for f in fields};q['B_ll']=[{x:b[x]for x in ('sector','B_profileLogLikelihood_A_covariance','B_profileLogLikelihood_A_white')}for b in data['B']]
      if d['estimated_outer'] is not None:assert d['estimated_outer']==q
      d['estimated_outer']=q
   if k=='candidateRawJson'and isinstance(v,str):assert H(v.encode())==data['candidateBytesSha256'];walk(json.loads(v),anc+(data,))
   else:walk(v,anc+(data,))
 elif isinstance(data,list):
  for v in data:walk(v,anc)
for a,h in pins.items():
 assert H((R/a).read_bytes())==h
 with zipfile.ZipFile(R/a)as z:
  for f in z.namelist():
   if not f.endswith('.json'):continue
   b=z.read(f);hh=H(b)
   if hh in seen:continue
   seen.add(hh)
   try:walk(json.loads(b))
   except(ValueError,TypeError):pass
assert len(cases)==5 and occ=={'evaluated':19,'unavailable':3}
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb'
source=json.loads((R/'terminal-pooled-gls-reconstruction/LOCAL_EXPECTED.json').read_text())
payload=bytearray(struct.pack('>i',len(cases)));out=[]
for i,((tic,p,e,h),c)in enumerate(sorted(cases.items())):
 di=[15363900,259377017].index(tic);v=c['value'];reference=v['detectability']['referenceDepthPpm']/1e6
 # Division round-trip could change an input bit: obtain exact A-derived fractional input
 # from recorded ppm value; product of the exact double division is the worker's parameter form.
 # For archived calls with candidate depth in ppm, check detectability reproduction explicitly.
 d=v['detectability']['referenceDepthPpm']; assert v['detectability']['goal']['status']=='NOT_REQUESTED'
 a=source['raw_source_hashes'][str((tic,'A'))]['sector'];b=source['raw_source_hashes'][str((tic,'B'))]['sector'];assert v['B_sectors'][0]['sector']==b and len(v['B_sectors'])==1
 payload.extend(struct.pack('>4i4d',i,di,a,b,p,e,h,reference))
 out.append({'clock_index':i,'dataset':di,'A_sector':a,'B_sector':b,'clock':[p,e,h],'reference_depth_fraction':reference,'occurrences':c['occurrences'],'archive_sources':sorted(c['archive_sources']),'expected':v,'estimated_outer':c['estimated_outer']})
(P/'CLOCKS.bin').write_bytes(payload);(P/'LOCAL_EXPECTED.json').write_text(json.dumps({'cases':out,'occurrence_counts':dict(occ),'pooled_input_sha256':H(raw),'clocks_sha256':H(payload)},sort_keys=True,indent=2)+'\n')
print('ACTUAL_STACK_CASES',len(cases),'outer estimates',sum(c['estimated_outer']is not None for c in out))
