import sys
sys.path.insert(0,'../lot116')
from network import *
def verify(line):
 url,key=line.split()
 p=subprocess.run(['curl','-sSL','--max-time','20','-w','\n%{http_code}','https://'+url],capture_output=True)
 body,code=p.stdout.rsplit(b'\n',1)
 try:
  x=json.loads(body)
  assert code==b'200' and not set(x).intersection(['error','errors','exception'])
  v=x[key]
  if key=='result':assert 'mars' in v.lower() and '499' in v
  elif key in ('current','message','near_earth_objects'):assert isinstance(v,dict)
  else:assert isinstance(v,list)
  ok=True
 except Exception:ok=False
 return [url,key,code.decode(),ok]
with cf.ThreadPoolExecutor(5) as pool:
 a=list(pool.map(verify,['exo.mast.stsci.edu/api/v0.1/dvdata/tess/388104525/tces/ TCE','ssd.jpl.nasa.gov/api/horizons.api?COMMAND=%27499%27&CENTER=500%40399&MAKE_EPHEM=NO&EPHEM_TYPE=OBSERVER&OBJ_DATA=YES&format=json result','ssd-api.jpl.nasa.gov/cad.api?dist-max=0.05&limit=1&sort=date data','marine-api.open-meteo.com/v1/marine?latitude=11.37&longitude=142.59&current=wave_height current','api.crossref.org/works?query=exoplanet&rows=1&offset=0 message','api.nasa.gov/neo/rest/v1/feed?start_date=2024-05-10&end_date=2024-05-11&api_key=DEMO_KEY near_earth_objects']))
Path('direct.json').write_text(json.dumps(a,indent=2))
print([x[1:] for x in a])
