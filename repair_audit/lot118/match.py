from survey import *
import urllib.parse as u
a=[r for r in map(json.loads,open('survey.jsonl')) if r['real'][3]]
ids=[str(r['tic']) for r in a]
queries=['select tid,toi,pl_orbper,tfopwg_disp from toi where tid in ('+','.join(ids)+')','select tic_id,pl_name,pl_orbper from pscomppars where tic_id in ('+','.join("'TIC "+x+"'" for x in ids)+')']
def query(q):
 url='https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+u.urlencode(dict(query=q,format='json'))
 data=json.loads(subprocess.check_output(['curl','-fsSL','--max-time','25','--retry','1',url]))
 assert isinstance(data,list)
 return dict(url=url,data=data)
with cf.ThreadPoolExecutor(2) as pool:
 rows=list(pool.map(query,queries))
 Path('catalog.json').write_text(json.dumps(rows,indent=2))
 print([r['data'] for r in rows])
