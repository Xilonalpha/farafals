from network import *
req=re.search(r'val req = """(\{"service":"Mast.Catalogs.Tic.Cone".*?)"""',src)[1]
retry=[r['url'][8:]+' '+r['key'] for r in json.load(open('network.json')) if not r['valid']]
retry+=['mast.stsci.edu/api/v0.1/invoke?'+u.urlencode(dict(request=req))+' data','kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/FLR?startDate=2024-05-10&endDate=2024-05-11 list','simbad.cds.unistra.fr/simbad/sim-tap/sync?request=doQuery&lang=adql&format=json&query=SELECT+TOP+1+main_id+FROM+basic data','tapvizier.cds.unistra.fr/TAPVizieR/tap/sync?REQUEST=doQuery&LANG=ADQL&FORMAT=json&QUERY=SELECT+TOP+1+RA_ICRS+FROM+%22I%2F355%2Fgaiadr3%22 data']
with cf.ThreadPoolExecutor(4) as pool:rows=list(pool.map(probe,retry))
Path('retry.json').write_text(json.dumps(rows,indent=1))
print([(u.urlsplit(r['url']).netloc,r.get('status'),r['valid']) for r in rows])
