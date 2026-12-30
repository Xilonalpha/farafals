"""Independent exact trace-state audit using preserved, public-only receipt archives."""
import ast,collections,decimal,hashlib,json,pathlib,struct,zipfile
here=pathlib.Path(__file__).resolve().parent;root=here.parent
old=root/'terminal-history-binding/verify.py';raw=old.read_bytes();assert hashlib.sha256(raw).hexdigest()=='1178aefcef29d6b9186ae553c847acb4e57577b28c429ffb57e6b35bfa654459'
source=ast.parse(raw.decode());archives=next(ast.literal_eval(n.value)for n in source.body if isinstance(n,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in n.targets));ns={'D':json.JSONDecoder()};exec(compile(ast.Module(body=[n for n in source.body if isinstance(n,ast.FunctionDef)and n.name in {'skip','members','array'}],type_ignores=[]),'<pinned_lexical_parser>','exec'),ns)
H=lambda b:hashlib.sha256(b).hexdigest();fields='reason reviewStatus requested returned completedAlternatives requiredAlternatives completedGridPoints requiredGridPoints requestedGridPoints spectrumIdentitySha256 reviewReceiptSha256 nominationSha256 identitySha256 gateA gateB remainingA remainingB holdoutStatus'.split()
def canonical(v):
 def text(s):b=s.encode('utf-8');return struct.pack('>I',len(b))+b
 if v is None:return b'\x00'
 if isinstance(v,bool):return b'\x04'+bytes([v])
 if isinstance(v,dict):return b'\x01'+struct.pack('>I',len(v))+b''.join(text(k)+canonical(v[k]) for k in sorted(v))
 if isinstance(v,list):return b'\x02'+struct.pack('>I',len(v))+b''.join(canonical(x)for x in v)
 if isinstance(v,decimal.Decimal):
  # Java BigDecimal.stripTrailingZeros().toString uses plain notation if
  # scale>=0 and adjusted exponent>=-6, scientific otherwise. Decimal string
  # normal form agrees for exact JSON vectors, with zero explicitly canonical.
  return b'\x03'+text(str(v.normalize())if v else '0')
 if isinstance(v,str):return b'\x05'+text(v)
 raise AssertionError(type(v))
seen=set();total=collections.Counter();records=[]
for name,sha in archives.items():
 assert H((root/name).read_bytes())==sha
 with zipfile.ZipFile(root/name) as z:
  assert z.testzip() is None
  for n in sorted(z.namelist()):
   if not n.endswith('terminal-receipt.json'):continue
   b=z.read(n);h=H(b)
   if h in seen:continue
   seen.add(h);t=json.loads(b)['analysisLaneTrace'];rows=t['lanes'];tr=t['transitions'];assert all(type(x['ordinal']) is int and x['ordinal']==i+1 for i,x in enumerate(tr))
   key=lambda a:(a['pass'],a['lane']);keyed={key(a):a for a in rows};last={key(a):a for a in tr};assert len(keyed)==len(rows) and keyed.keys()==last.keys();assert all(keyed[k]['status']==last[k]['status']for k in keyed)
   rt=ns['members'](ns['members'](b.decode())['analysisLaneTrace']);rawlanes=ns['array'](rt['lanes']);cnt=collections.Counter();cnt['terminal_lane_pairs']=len(rows);cnt['exact_transition_ordinals']=len(tr)
   for row,rawrow in zip(rows,rawlanes,strict=True):
    final=last[key(row)];r=ns['members'](rawrow);d=row.get('detail')
    cc={k:d[k] for k in fields if k in d} if d is not None else {}
    if d and d.get('receipts'):cc['latestReceipt']=d['receipts'][-1]
    assert final.get('compactDetail')==(cc if cc else None);cnt['compact_projection_matches']+=1
    if d is None:assert 'detailSha256' not in final and 'detailCanonicalSha256V1' not in final;cnt['structural_detail_absence_matches']+=1;continue
    assert H(r['detail'].encode())==final['detailSha256'];cnt['exact_raw_detail_digest_matches']+=1
    if 'detailCanonicalSha256V1' in final:
     cv=json.loads(r['detail'],parse_int=decimal.Decimal,parse_float=decimal.Decimal);assert H(canonical(cv))==final['detailCanonicalSha256V1'];cnt['canonical_detail_digest_matches']+=1
   total.update(cnt);records.append({'receipt_sha256':h,**dict(cnt)})
print(json.dumps({'scope':'HISTORICAL_FINAL_TRANSITION_BINDING_ONLY_NOT_FULL_SCIENTIFIC_TRACE','archives':len(archives),'distinct_receipts':len(records),'total':dict(total),'records':records,'calibration_eligible_count':0,'protected_data_accessed':False,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True))
