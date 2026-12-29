import subprocess,json,concurrent.futures as cf,urllib.parse as u,re
from pathlib import Path
src='\n'.join(f.read_text() for f in Path('../../app/src/main/java').rglob('*.kt'))
bases=set(re.findall(r'baseUrl\("(https://[^"]+)"',src))
queries="""api.open-meteo.com/v1/forecast?latitude=41&longitude=12&current=temperature_2m current
archive-api.open-meteo.com/v1/archive?latitude=41&longitude=12&start_date=2024-01-01&end_date=2024-01-02&daily=temperature_2m_max daily
marine-api.open-meteo.com/v1/marine?latitude=36&longitude=14&hourly=wave_height hourly
api.crossref.org/works?rows=1 message
api.openalex.org/works?per_page=1 results
api.gbif.org/v1/occurrence/search?limit=1 results
api.nasa.gov/DONKI/FLR?startDate=2024-05-10&endDate=2024-05-11&api_key=DEMO_KEY list
api.weather.gov/alerts/active?area=CA features
api.worldbank.org/v2/country/IT/indicator/SP.POP.TOTL?format=json&per_page=1 list
catalogue.dataspace.copernicus.eu/odata/v1/Products?$top=1 value
earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&limit=1 features
eonet.gsfc.nasa.gov/api/v3/events?limit=1 events
eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&term=astronomy&retmode=json&retmax=1 esearchresult
exo.mast.stsci.edu/api/v0.1/dvdata/tess/150428135/info/ object
export.arxiv.org/api/query?search_query=all:exoplanet&max_results=1 atom
opendata.cern.ch/api/records/?size=1 hits
power.larc.nasa.gov/api/temporal/daily/point?parameters=T2M&community=RE&longitude=12&latitude=41&start=20240101&end=20240102&format=JSON properties
services.swpc.noaa.gov/products/noaa-planetary-k-index.json list
ssd-api.jpl.nasa.gov/cad.api?date-min=2024-01-01&date-max=2024-01-10 data
ssd.jpl.nasa.gov/api/horizons.api?format=json&COMMAND=499&MAKE_EPHEM=NO result
stac.dataspace.copernicus.eu/v1/collections/sentinel-2-l2a/items?limit=1 features""".splitlines()
for path,q,k in [('exoplanetarchive.ipac.caltech.edu/TAP/sync',"select pl_name from pscomppars where pl_name='TOI-700 d'",'planet'),('gea.esac.esa.int/tap-server/tap/sync','select top 1 source_id from gaiadr3.gaia_source','data'),('simbad.cds.unistra.fr/simbad/sim-tap/sync',"select top 1 main_id from basic",'data'),('tapvizier.cds.unistra.fr/TAPVizieR/tap/sync','select top 1 * from "I/355/gaiadr3"','data')]:
 queries.append(path+'?'+u.urlencode(dict(request='doQuery',lang='ADQL',format='json',query=q))+' '+k)
queries.append('mast.stsci.edu/api/v0.1/invoke?'+u.urlencode({'request':json.dumps(dict(service='Mast.Name.Lookup',params={'input':'TOI-700','format':'json'},format='json'))})+' resolvedCoordinate')
def probe(line):
 url,key=line.split();url='https://'+url
 r={'url':url,'key':key,'valid':False}
 try:
  p=subprocess.run(['curl','-sSL','--max-time','24','--max-filesize','5000000','-w','\n%{http_code}',url],capture_output=True)
  body,status=p.stdout.rsplit(b'\n',1);r.update(status=int(status),curl=p.returncode)
  if status==b'200' and not p.returncode:
   x=json.loads(body) if key!='atom' else body
   r['valid']=bool({'atom':lambda:b'<entry>' in x,'object':lambda:isinstance(x,dict) and x and 'error' not in x,'list':lambda:isinstance(x,list) and x,'planet':lambda:x[0]['pl_name']=='TOI-700 d'}.get(key,lambda:x[key])())
 except Exception as e:r['error']=type(e).__name__
 return r
if __name__=='__main__':
 with cf.ThreadPoolExecutor(6) as pool: rows=list(pool.map(probe,queries))
 print(len(bases),[s for s in bases if not any(r['url'].startswith(s) for r in rows)])
 print([(u.urlsplit(r['url']).netloc,r.get('status')) for r in rows if not r['valid']])
 Path('network.json').write_text(json.dumps(rows,indent=2))
