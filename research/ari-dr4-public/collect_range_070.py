"""Public-only frozen next 10 nominal tiles; keep original ranges + per-range hashes, no claimed full MD5 for sparse files."""
import json,hashlib,pathlib,urllib.request,struct,os,shutil,concurrent.futures
import pyarrow.parquet as pq,pyarrow as pa
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=json.loads((P/'FROZEN_PUBLIC_TILE_PLAN_050.json').read_text());plan=json.loads((P/'FROZEN_PUBLIC_TILE_PLAN_070.json').read_text())
assert plan['files'][:100]==prior['files'] and len(plan['files'])==140
tasks=plan['files'][100:];assert sum(r['bytes']for r in tasks)<270_000_000
assert shutil.disk_usage(P).free-sum(r['bytes']for r in tasks)>1_400_000_000
dst=P/'ranges_070';dst.mkdir(exist_ok=True)
cols=['source_id','dr3_source_id','probable_match']
def save(path,obj):
 tmp=path.with_suffix('.tmp');tmp.write_text(json.dumps(obj,sort_keys=True,indent=2)+'\n');os.replace(tmp,path)
def get(r):
 n=r['bytes'];k=r['kind'];base='Cross_match' if k=='Dr3Neighbourhood' else 'Variability';url='https://cdn.gea.esac.esa.int/Gaia/gdr4/'+base+'/'+k+'/'+r['relative_path'][2:]
 name=pathlib.Path(r['relative_path']).name;record={'kind':k,'region':r['region'],'file':name,'expected_full_bytes':n,'provider_md5':r['md5'],'ranges':[]}
 receipt=dst/(name+'.json')
 if k!='Dr3Neighbourhood':
  assert shutil.disk_usage(P).free-n>1_400_000_000, 'disk reserve reached'
  with urllib.request.urlopen(url,timeout=50) as z:
   assert z.status==200;data=z.read(n+1)
  assert len(data)==n and hashlib.md5(data).hexdigest()==r['md5'];final=dst/name;tmp=final.with_suffix('.partial');tmp.write_bytes(data);os.replace(tmp,final)
  record.update({'full_md5_verified':True,'sha256':H(data),'transfer_bytes':n,'rows':pq.ParquetFile(final).metadata.num_rows});save(receipt,record);print(k,r['region'],record['rows'],flush=True);return record
 # Sparse file holes are not data. Only the exact recorded ranges may be decoded.
 final=dst/(name+'.sparse');fd=os.open(final,os.O_RDWR|os.O_CREAT|os.O_EXCL,0o600);os.ftruncate(fd,n)
 def span(s,e):
  assert shutil.disk_usage(P).free-(e-s+1)>1_400_000_000, 'disk reserve reached'
  req=urllib.request.Request(url,headers={'Range':f'bytes={s}-{e}','Accept-Encoding':'identity','If-Match':'"'+r['md5']+'"'})
  with urllib.request.urlopen(req,timeout=50) as z:
   assert z.status==206 and z.headers['Content-Range']==f'bytes {s}-{e}/{n}' and z.headers['ETag'].strip('"')==r['md5']
   data=z.read(e-s+2);assert len(data)==e-s+1
  assert os.pwrite(fd,data,s)==len(data);os.fsync(fd)
  record['ranges'].append({'start':s,'end':e,'sha256':H(data),'bytes':len(data),'etag_matches_official_md5':True});save(receipt,record)
  return data
 try:
  tail_start=max(0,n-131072)
  tail=span(tail_start,n-1);footer=struct.unpack('<I',tail[-8:-4])[0];assert tail[-4:]==b'PAR1'
  if footer+8>len(tail):tail_start=n-footer-8;span(tail_start,n-1)
  # Temporary header for parsing footer, must be overwritten by actual verified byte range.
  assert os.pwrite(fd,b'PAR1',0)==4
  f=pq.ParquetFile(final);needed=[(0,3)]
  for i in range(f.num_row_groups):
   rg=f.metadata.row_group(i)
   found=set()
   for j in range(rg.num_columns):
    c=rg.column(j)
    if c.path_in_schema not in cols:continue
    found.add(c.path_in_schema)
    s=min(v for v in [c.data_page_offset,c.dictionary_page_offset]if v is not None and v>=0);e=s+c.total_compressed_size-1
    assert 0<=s<=e<n;needed.append((s,e))
   assert found==set(cols)
  merged=[]
  for s,e in sorted(needed):
   if merged and s<=merged[-1][1]+1:merged[-1]=(merged[-1][0],max(e,merged[-1][1]))
   else:merged.append((s,e))
  for s,e in merged:
   if s>=tail_start:continue
   span(s,min(e,tail_start-1))
  assert all(any(a['start']<=s and a['end']>=e for a in record['ranges']) or (s<tail_start<=e and any(a['start']<=s and a['end']==tail_start-1 for a in record['ranges'])) for s,e in needed)
  os.close(fd);fd=-1
  table=pq.ParquetFile(final).read(columns=cols);assert table.schema.field('source_id').type==pa.int64() and table.schema.field('dr3_source_id').type==pa.int64()
  record.update({'full_md5_verified':False,'partial_columns':cols,'rows':len(table),'transfer_bytes':sum(x['bytes']for x in record['ranges'])});save(receipt,record);print(k,r['region'],record['rows'],record['transfer_bytes'],flush=True);return record
 finally:
  if fd>=0:os.close(fd)
# Pair by region; stops new requests on first exception.
results=[]
with concurrent.futures.ThreadPoolExecutor(max_workers=2)as ex:
 for off in range(0,len(tasks),2):
  fs=[ex.submit(get,r) for r in tasks[off:off+2]]
  for fut in fs:results.append(fut.result())
assert len(results)==40
save(P/'RECEIPTS_RANGE_070.json',results)
