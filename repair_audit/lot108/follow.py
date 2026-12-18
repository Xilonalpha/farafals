from sample import *
rows=json.loads((base/'blind.json').read_text())
targets=[r['tic'] for r in rows if r['passes']]
eb=set((base.parent/'lot105/targets.txt').read_text().split())
for r in rows:
 if r['passes']:print(r,'eb',str(r['tic']) in eb,flush=True)
def query(tag,sql):
 url='https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode(dict(query=sql,format='json'))
 data=json.loads(get(url))
 print(tag,len(data),flush=True)
 (base/(tag+'-refresh.json')).write_text(json.dumps(dict(url=url,data=data),indent=2))
def nasa():
 ids=','.join(str(r['tic']) for r in rows)
 query('toi','select tid,toi,pl_orbper,tfopwg_disp from toi where tid in ('+ids+')')
 query('ps',"select tic_id,pl_name,pl_orbper from pscomppars where tic_id in ("+','.join("'TIC "+i+"'" for i in ids.split(','))+")")
def sector(i):
 path=base/f'manifest-{i}.sh'
 data=path.read_text() if path.exists() else get(f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{i}_lc.sh').decode()
 for tic in targets:
  m=re.search(r'tess\d+-s\d+-'+str(tic).zfill(16)+r'-\d+-s_lc.fits',data)
  if m:
   n=m[0]
   print(i,n,flush=True)
   if not (base/n).exists():(base/n).write_bytes(get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n))
with concurrent.futures.ThreadPoolExecutor(4) as pool:
 tasks=[pool.submit(nasa)]+[pool.submit(sector,i) for i in [2,4,1,29,30,31]]
 for task in tasks:task.result()
