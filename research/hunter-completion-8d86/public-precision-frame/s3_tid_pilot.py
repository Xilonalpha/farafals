import json,pathlib,hashlib,urllib.request,urllib.parse,urllib.error,xml.etree.ElementTree as ET,time,collections,re
p=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(p/'S3_TID_LC_PILOT_PLAN.json').read_bytes();plan=json.loads(raw);prefix=plan['prefix'];out=p/'s3-tid-pilot-raw';out.mkdir(exist_ok=True);ns={'s':'http://s3.amazonaws.com/doc/2006-03-01/'};token=None;seen_tokens=set();previous='';n=0;counts=collections.Counter();receipts=[];native=collections.defaultdict(set);start=time.monotonic();complete=False;error=None
for i in range(plan['max_pages']):
 if time.monotonic()-start>plan['max_wall_seconds']:error='WALL_BUDGET';break
 q={'list-type':'2','prefix':prefix,'max-keys':'1000'}
 if token:q['continuation-token']=token
 url=plan['base_url']+'?'+urllib.parse.urlencode(q);r={'page':i,'prefix':prefix}
 try:
  with urllib.request.urlopen(url,timeout=plan['timeout_seconds']) as f:
   b=f.read(plan['max_page_bytes']+1);assert len(b)<=plan['max_page_bytes'];x=ET.fromstring(b);assert x.findtext('s:Prefix',namespaces=ns)==prefix and x.findtext('s:ContinuationToken',namespaces=ns)==token;keys=[e.findtext('s:Key',namespaces=ns) for e in x.findall('s:Contents',ns)];assert len(keys)==int(x.findtext('s:KeyCount',namespaces=ns)) and keys==sorted(set(keys)) and (not keys or keys[0]>previous) and all(k.startswith(prefix) for k in keys);truncated=x.findtext('s:IsTruncated',namespaces=ns);assert truncated in ('true','false');next_token=x.findtext('s:NextContinuationToken',namespaces=ns);assert (truncated=='true')==bool(next_token) and (not next_token or next_token not in seen_tokens);assert truncated=='false' or keys
   name=f'page-{i:03}.xml';(out/name).write_bytes(b);r.update(status=f.status,sha256=H(b),bytes=len(b),key_count=len(keys),truncated=truncated=='true',body=name);receipts.append(r);n+=len(keys)
   for k in keys:
    name=k.rsplit('/',1)[-1];m=re.fullmatch(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits',name)
    if m:assert int(m[1])==101;native[int(m[2])].add(name);counts['native_120s_lc']+=1
    elif name.endswith('_fast-lc.fits'):counts['fast_lc']+=1
    elif name.endswith('_tp.fits'):counts['target_pixel']+=1
    else:counts['other']+=1
   if keys:previous=keys[-1]
   if truncated=='false':complete=True;break
   seen_tokens.add(next_token);token=next_token
 except urllib.error.HTTPError as e:r.update(status=e.code,retry_after=e.headers.get('Retry-After'));receipts.append(r);error='HTTP_ERROR';break
 except Exception as e:r.update(error=type(e).__name__);receipts.append(r);error='TRANSFER_OR_VALIDATION_ERROR';break
if not complete and not error:error='PAGE_BUDGET'
result={'scope':plan['scope'],'plan_sha256':H(raw),'complete_listing':complete,'error':error,'pages':len(receipts),'keys':n,'counts':dict(counts),'native_unique_TICs':len(native),'native_multiple_revision_TICs':sum(len(v)>1 for v in native.values()),'native_unique_product_names':sum(map(len,native.values())),'receipts':receipts,'elapsed_seconds':round(time.monotonic()-start,3),'protected_access':False,'photometry_downloads':0,'external_private_ID_requests':0}
(p/'S3_TID_LC_PILOT_RESULT.json').write_text(json.dumps(result,sort_keys=True,indent=2)+'\n');print({k:v for k,v in result.items() if k!='receipts'})
