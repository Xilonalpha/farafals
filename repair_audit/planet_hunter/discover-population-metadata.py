import urllib.parse as u
import urllib.request as q
import concurrent.futures as cf
import csv, json, re
queries={
'USP':"select top 25 pl_name,tic_id,pl_trandep,pl_orbper,cb_flag from pscomppars where tran_flag=1 and pl_orbper<0.6 and tic_id is not null order by pl_name",
'deep':"select top 25 pl_name,tic_id,pl_trandep,pl_orbper,cb_flag from pscomppars where tran_flag=1 and pl_trandep>3 and tic_id is not null order by pl_name",
'shallow':"select top 20 pl_name,tic_id,pl_trandep,pl_orbper,cb_flag from pscomppars where tran_flag=1 and pl_trandep<0.01 and pl_trandep>0 and tic_id is not null order by pl_name",
'CB':"select top 10 pl_name,tic_id,pl_trandep,pl_orbper,cb_flag from pscomppars where tran_flag=1 and cb_flag=1 and tic_id is not null order by pl_name",
}
def query(pair):
 k,j=pair; z=q.urlopen('https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+u.urlencode({'query':j,'format':'csv'}),timeout=30).read().decode();return [(k,row) for row in csv.DictReader(z.splitlines())]
def get(pair):
 k,r=pair; tic=str(int(r['tic_id'].removeprefix('TIC ').strip())); payload={"service":"Mast.Caom.Filtered","format":"json","pagesize":500,"page":1,"params":{"columns":"*","filters":[{"paramName":"obs_collection","values":["TESS"]},{"paramName":"target_name","values":[tic]}]}}
 try:
  a=json.load(q.urlopen(q.Request("https://mast.stsci.edu/api/v0/invoke",u.urlencode({"request":json.dumps(payload)}).encode()),timeout=18))
 except Exception as e: return [k,r,[],repr(e)]
 f=[]
 for x in a.get('data',[]):
  name=(x.get('dataURL') or '').split('/')[-1]
  if x.get('t_exptime')==120 and re.fullmatch(r'tess\d+-s\d+-\d+-\d+-s_lc\.fits',name):
   f.append([x.get('sequence_number'),name])
 return [k,r, sorted(f), a.get('paging')]
with cf.ThreadPoolExecutor(12) as ex:
 rows=[p for group in ex.map(query,queries.items()) for p in group]
 for entry in ex.map(get,rows):
  print(json.dumps(entry),flush=True)
