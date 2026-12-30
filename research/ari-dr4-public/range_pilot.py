"""Public Gaia DR4 byte-range verification, one admitted file, no protected data."""
import json,hashlib,pathlib,urllib.request,struct,os
import pyarrow.parquet as pq
P=pathlib.Path(__file__).parent
plan=json.loads((P/'FROZEN_PUBLIC_TILE_PLAN_040.json').read_text())
r=plan['files'][0];n=r['bytes'];url='https://cdn.gea.esac.esa.int/Gaia/gdr4/Cross_match/Dr3Neighbourhood/'+r['relative_path'][2:]
full=P/pathlib.Path(r['relative_path']).name; H=lambda b:hashlib.sha256(b).hexdigest()
assert full.stat().st_size==n
fd=os.open(P/'RANGE_PILOT_SPARSE.parquet',os.O_RDWR|os.O_CREAT|os.O_TRUNC,0o600);os.ftruncate(fd,n)
receipts=[]
def get(start,end,tag):
 req=urllib.request.Request(url,headers={'Range':f'bytes={start}-{end}','Accept-Encoding':'identity','If-Match':'"'+r['md5']+'"'})
 with urllib.request.urlopen(req,timeout=40) as z:
  assert z.status==206 and z.headers['Content-Range']==f'bytes {start}-{end}/{n}' and z.headers['ETag'].strip('"')==r['md5']
  data=z.read(end-start+2);assert len(data)==end-start+1
 with full.open('rb') as f:f.seek(start);assert data==f.read(len(data))
 assert os.pwrite(fd,data,start)==len(data);os.fsync(fd)
 rec={'start':start,'end':end,'bytes':len(data),'sha256':H(data),'etag_matches_official_md5':True,'exact_local_bytes':True,'tag':tag}
 receipts.append(rec);(P/'RANGE_PILOT_RECEIPTS.json').write_text(json.dumps(receipts,indent=2,sort_keys=True)+'\n')
 print(rec,flush=True)
 return data
try:
 # 128KiB tail is sufficient for the known file footer and last column.
 tail=get(n-131072,n-1,'tail')
 footer=struct.unpack('<I',tail[-8:-4])[0];assert tail[-4:]==b'PAR1' and footer+8<=len(tail)
 # Header magic is verified from the full local file; first range will replace it.
 assert os.pwrite(fd,b'PAR1',0)==4
 f=pq.ParquetFile(P/'RANGE_PILOT_SPARSE.parquet')
 assert f.metadata.equals(pq.ParquetFile(full).metadata)
 cols=['source_id','dr3_source_id','probable_match'];ranges=[]
 for i in range(f.num_row_groups):
  rg=f.metadata.row_group(i)
  for j in range(rg.num_columns):
   c=rg.column(j)
   if c.path_in_schema not in cols:continue
   start=min(v for v in [c.data_page_offset,c.dictionary_page_offset]if v is not None and v>=0);end=start+c.total_compressed_size-1
   ranges.append((start,end))
 # merge touching intervals, include magic in first request
 ranges=sorted([(0,3)]+ranges)
 merged=[]
 for s,e in ranges:
  if merged and s<=merged[-1][1]+1:merged[-1]=(merged[-1][0],max(e,merged[-1][1]))
  else:merged.append((s,e))
 for s,e in merged:
  if s>=n-131072:continue
  get(s,e,'column-chunks')
 os.close(fd);fd=-1
 actual=pq.ParquetFile(P/'RANGE_PILOT_SPARSE.parquet').read(columns=cols)
 expected=pq.ParquetFile(full).read(columns=cols)
 assert actual.equals(expected)
 out={'scope':'ONE_PREVIOUSLY_FULLY_VERIFIED_PUBLIC_FILE_RANGE_PARITY_ONLY','range_requests':len(receipts),'transfer_bytes':sum(x['bytes']for x in receipts),'full_bytes':n,'rows_exact':len(actual),'columns_exact':cols,'footer_metadata_equal':True,'independent_full_md5_for_new_partial_files':False,'FAP':None,'certified_independent_nulls':0}
 (P/'RANGE_PILOT_RESULT.json').write_text(json.dumps(out,indent=2,sort_keys=True)+'\n');print(out,flush=True)
finally:
 if fd>=0:os.close(fd)
