import sys
sys.path.insert(0,'../lot116')
from network import *
req=re.search(r'val req = """(\{"service":"Mast.Catalogs.Tic.Cone".*?)"""',src)[1]
test=['mast.stsci.edu/api/v0.1/invoke?request='+u.quote(req,safe='')+' data','kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/FLR?startDate=2026-12-13&endDate=2026-12-18 list','api.nasa.gov/neo/rest/v1/feed?start_date=2024-05-10&end_date=2024-05-11&api_key=DEMO_KEY near_earth_objects','api.weather.gov/alerts/active?limit=1 features']
for host,q in [('simbad.cds.unistra.fr/simbad/sim-tap/sync','SELECT TOP 1 main_id FROM basic'),('tapvizier.cds.unistra.fr/TAPVizieR/tap/sync','SELECT TOP 1 TIC FROM "IV/39/tic82"')]:
 test.append(host+'?REQUEST=doQuery&LANG=ADQL&FORMAT=json&QUERY='+u.quote(q,safe='')+' data')
with cf.ThreadPoolExecutor(5) as pool:rows=list(pool.map(probe,test))
Path('probes.json').write_text(json.dumps(rows,indent=1))
print([(u.urlsplit(r['url']).netloc,r.get('status'),r['valid']) for r in rows])
