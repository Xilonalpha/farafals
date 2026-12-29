import json,csv,subprocess,hashlib,time,urllib.parse,pathlib,concurrent.futures
p=pathlib.Path(__file__).parent; (p/'raw').mkdir(exist_ok=True); base='https://exoplanetarchive.ipac.caltech.edu/TAP/sync'; fields=json.loads((p/'fields.json').read_text())
def request(table,name,q,limit=None):
 args={'query':q,'format':'json'}; args.update({'MAXREC':str(limit)} if limit else {});url=base+'?'+urllib.parse.urlencode(args);f=p/'raw'/f'{table}-{name}.json';t=time.monotonic();res=subprocess.run(['curl','-fsSL','--max-time','90','--retry','2',url,'-o',str(f)],check=True);rows=json.loads(f.read_text());assert isinstance(rows,list),(table,name,rows);return rows,round(time.monotonic()-t,3),hashlib.sha256(f.read_bytes()).hexdigest()
def fetch(table,config):
 key,cols=config;countq=f'select count(*) as total_rows from {table} where {key} is not null'; c,t,h=request(table,'count-before',countq);count=int(c[0]['total_rows']); print(table,'count',count,'took',t,flush=True); after=None; rows_total=0; page=0; out=[]
 while rows_total<count:
  q=f'select {cols} from {table} where {key} is not null'+ (f" and {key} > '"+after.replace("'","''")+"'" if after is not None else '')+f' order by {key} asc'; rows,t,h=request(table,f'page{page:03}',q,500);first=None
  for r in rows:
   cursor=str(r['archive_toi_key'] if table=='toi' else r[key]); first=first or cursor
   if after is not None and not cursor>after:raise ValueError(f'{table}: lexicographic order failure {after!r}→{cursor!r} page {page}, row {rows_total}')
   after=cursor;rows_total+=1
  print(table,page,len(rows),rows_total,first,after,t,flush=True);out.append((table,page,len(rows),rows_total,first,after,t,h));page+=1
  if len(rows)<500:break
 assert rows_total==count,(table,rows_total,count)
 c,t,h=request(table,'count-after',countq);assert int(c[0]['total_rows'])==count
 return out
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
 futures={pool.submit(fetch,k,v):k for k,v in fields.items()};results=[]
 for f in concurrent.futures.as_completed(futures):
  results+=f.result()
with (p/'pages.tsv').open('w') as f:w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['table','page','n','cumulative','first','last','seconds','sha256']);w.writerows(sorted(results))
