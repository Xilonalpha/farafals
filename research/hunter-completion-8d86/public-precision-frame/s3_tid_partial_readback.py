import json,pathlib,hashlib,xml.etree.ElementTree as ET,collections,re,csv,io
p=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(p/'S3_TID_LC_PILOT_PLAN.json').read_bytes();plan=json.loads(raw);prefix=plan['prefix'];ns={'s':'http://s3.amazonaws.com/doc/2006-03-01/'};prev='';token=None;seen_tokens=set();n=0;counts=collections.Counter();receipts=[];native=collections.defaultdict(set);complete=False;paths=sorted((p/'s3-tid-pilot-raw').glob('page-*.xml'))
for i,f in enumerate(paths):
 assert f.name==f'page-{i:03}.xml';b=f.read_bytes();x=ET.fromstring(b);assert x.findtext('s:Prefix',namespaces=ns)==prefix and x.findtext('s:ContinuationToken',namespaces=ns)==token;keys=[e.findtext('s:Key',namespaces=ns) for e in x.findall('s:Contents',ns)];assert len(keys)==int(x.findtext('s:KeyCount',namespaces=ns)) and keys==sorted(set(keys)) and (not keys or keys[0]>prev) and all(k.startswith(prefix) for k in keys);truncated=x.findtext('s:IsTruncated',namespaces=ns);assert truncated in ('true','false');next_token=x.findtext('s:NextContinuationToken',namespaces=ns);assert (truncated=='true')==bool(next_token) and (not next_token or next_token not in seen_tokens);assert truncated=='false' or keys
 receipts.append({'page':i,'sha256':H(b),'bytes':len(b),'key_count':len(keys),'truncated':truncated=='true'});n+=len(keys)
 for k in keys:
  name=k.rsplit('/',1)[-1];m=re.fullmatch(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits',name)
  if m:assert int(m[1])==101;native[int(m[2])].add(name);counts['native_120s_lc']+=1
  elif name.endswith('_fast-lc.fits'):counts['fast_lc']+=1
  elif name.endswith('_tp.fits'):counts['target_pixel']+=1
  else:counts['other']+=1
 if keys:prev=keys[-1]
 if truncated=='false':assert i==len(paths)-1;complete=True;break
 seen_tokens.add(next_token);token=next_token
assert not complete and token
# Compare lower-bound partial public native IDs with already authenticated planned S101, no private population.
b=(p/'raw/targetlist-S101.csv').read_bytes();receipt=json.loads((p/'raw/targetlist-S101.json').read_bytes());assert H(b)==receipt['sha256'] and receipt['sector']==101
rows=csv.DictReader(x for x in io.StringIO(b.decode('utf-8-sig')) if x.strip() and not x.startswith('#'));rows.fieldnames=[x.strip() for x in rows.fieldnames];t={int(r['TICID']) for r in rows};assert len(t)==13000
print(json.dumps({'scope':'OFFICIAL_AWS_TID_S101_PARTIAL_READBACK','original_plan_sha256':H(raw),'complete_listing':complete,'execution_interruption':'NETWORK_POLICY_BLOCKED; NO_RETRY','pages':len(receipts),'keys':n,'counts':dict(counts),'native_unique_TICs_lower_bound':len(native),'native_multiple_revision_TICs_seen':sum(len(v)>1 for v in native.values()),'native_unique_product_names_seen':sum(map(len,native.values())),'planned_TICs':len(t),'native_planned_join_lower_bound':len(set(native)&t),'native_not_in_planned_seen':len(set(native)-t),'receipts':receipts,'protected_access':False,'photometry_downloads':0,'external_private_ID_requests':0,'no_absence_claim':True},sort_keys=True,indent=2))
