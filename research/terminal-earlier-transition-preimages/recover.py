import ast,pathlib,zipfile,hashlib,json,collections
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=ast.parse((R/'terminal-history-binding/verify.py').read_text())
archives=next(ast.literal_eval(a.value)for a in prior.body if isinstance(a,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in a.targets))
# Reuse original proven lexical JSON token extraction only (do not execute archive audit).
mod=ast.Module(body=[a for a in prior.body if isinstance(a,ast.FunctionDef)and a.name in ('skip','members','array')],type_ignores=[])
ns={'D':json.JSONDecoder()};exec(compile(mod,'lexical_helpers','exec'),ns);members=ns['members'];array=ns['array']
records={};counts=collections.Counter();categories=collections.defaultdict(collections.Counter);hashes=[];preimages=[]
for f,h in archives.items():
 p=R/f;assert H(p.read_bytes())==h
 with zipfile.ZipFile(p)as z:
  for n in z.namelist():
   if n.endswith('terminal-receipt.json'):
    b=z.read(n);records.setdefault(H(b),b)
assert len(records)==8
def obj(keys,values):return '{'+','.join(json.dumps(k)+':'+values[k]for k in keys)+'}'
gridkeys=('algorithmRevision','requestedGridPoints','minimumDays','maximumDays','phaseBins','maxWidthBins')
for rh,b in sorted(records.items()):
 r=json.loads(b);raw=members(b.decode());tr=members(raw['analysisLaneTrace'])
 lanes=[(json.loads(x),members(x))for x in array(tr['lanes'])]
 trans=[(json.loads(x),members(x))for x in array(tr['transitions'])]
 last={(x['pass'],x['lane']):i for i,(x,_)in enumerate(trans)}
 final={(x['pass'],x['lane']):(x,v)for x,v in lanes}
 assert len(final)==len(lanes)and set(last)==set(final)
 for i,(x,v)in enumerate(trans):
  k=x['pass'],x['lane']
  if i==last[k]:continue
  counts['earlier_transitions']+=1
  if 'detailSha256'not in x:
   counts['earlier_without_detail']+=1;assert 'compactDetail'not in x;continue
  counts['earlier_detail_bearing']+=1
  _,f=final[k];cat=x['lane']+'/'+x['status'];categories[cat]['total']+=1
  candidate=None
  if x['status']=='STARTED_OUTCOME_UNRESOLVED' and x['lane']in ('STANDARD','SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY','DENSE_PHASE_REVIEW_ONLY'):
   d=members(f['detail']);c=members(v['compactDetail'])
   if all(a in d for a in gridkeys)and set(c)=={'requestedGridPoints'}and json.loads(d['requestedGridPoints'])==json.loads(c['requestedGridPoints']):
    candidate=obj(gridkeys,d)
  elif x['status']=='STARTED_OUTCOME_UNRESOLVED'and x['lane']=='ALTERNATE_REFIT':
   c=members(v['compactDetail'])
   if set(c)=={'requested'}:candidate=obj(('requested',),c)
  elif x['status']=='REVIEW_RECEIPTS_RETAINED'and x['lane']=='SHORT_PERIOD':
   c=members(v['compactDetail']);d=members(f['detail'])
   if set(c)=={'latestReceipt'}and set(d)=={'receipts'}:
    rs=array(d['receipts']);latest=json.loads(c['latestReceipt']);hits=[j for j,y in enumerate(rs)if json.loads(y)==latest]
    if len(hits)==1:candidate='{"receipts":['+','.join(rs[:hits[0]+1])+']}'
  ok=candidate is not None and H(candidate.encode())==x['detailSha256']
  categories[cat]['exact_verified'if ok else 'unavailable']+=1
  counts['exact_preimages_recovered'if ok else 'unavailable']+=1
  if ok:
   # independent decoded JSON semantic shape verification, no score creation.
   d=json.loads(candidate)
   if x['status']=='STARTED_OUTCOME_UNRESOLVED':
    assert all(d[a]==b for a,b in x['compactDetail'].items())
   else:assert d['receipts'][-1]==x['compactDetail']['latestReceipt']
   hashes.append((rh,i+1,x['detailSha256']))
   preimages.append({'receipt_sha256':rh,'transition_ordinal':i+1,'original_detail_sha256':x['detailSha256'],'reconstructed_lexical_json':candidate})
assert counts['earlier_transitions']==253 and counts['earlier_detail_bearing']==39
(P/'LOCAL_RECOVERED_PREIMAGES.json').write_text(json.dumps({'scope':'exact hash-verified reconstruction from public archived evidence, not new astronomical observation','records':preimages},indent=2,sort_keys=True)+'\n')
print(json.dumps({'scope':'RECOVERED_EARLIER_TRANSITION_DETAIL_PREIMAGES_ONLY','unique_receipts':len(records),'counts':dict(counts),'categories':{k:dict(v)for k,v in sorted(categories.items())},'recovered_preimage_hash_manifest_sha256':H(json.dumps(hashes,separators=(',',':')).encode()),'actual_full_family_scores_recovered':0,'scientific_calibration':False,'FAP':None,'FPP':None,'NFPP':None,'protected_data_accessed':False,'photometry_accessed':False},indent=2,sort_keys=True))
