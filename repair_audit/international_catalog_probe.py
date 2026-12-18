import json
from urllib.request import Request,urlopen
from urllib.parse import urlencode
from pathlib import Path

services={
 "SIMBAD":"https://simbad.cds.unistra.fr/simbad/sim-tap/sync",
 "VizieR":"https://tapvizier.cds.unistra.fr/TAPVizieR/tap/sync",
 "Exoplanet.eu":"https://voparis-tap-planeto.obspm.fr/tap/sync",
 "ESO":"https://archive.eso.org/tap_obs/sync",
}
def query(url,adql):
    errors=[]
    endpoints=[url]
    if "simbad.cds.unistra.fr" in url:
        endpoints += [url.replace("simbad.cds.unistra.fr",host) for host in ("simbad.cfa.harvard.edu","simbad.idia.ac.za")]
    if "tapvizier.cds.unistra.fr" in url:
        endpoints += ["https://tapvizier.u-strasbg.fr/TAPVizieR/tap/sync"]
    for endpoint in endpoints:
        try:
            req=Request(endpoint+"?"+urlencode(dict(request="doQuery",lang="ADQL",format="json",query=adql)))
            with urlopen(req,timeout=60) as f:
                data=json.load(f)
            if not isinstance(data.get("data"),list) or not isinstance(data.get("metadata"),list):
                raise ValueError("Invalid TAP response")
            data["actual_endpoint"]=endpoint
            return data
        except Exception as e:
            errors.append(endpoint+": "+str(e))
    raise RuntimeError("; ".join(errors))
results={}
for name,url in services.items():
    try:
        if name=="VizieR":
            sql="SELECT table_name,column_name,datatype,ucd FROM TAP_SCHEMA.columns WHERE table_name LIKE '%B/vsx/vsx%' OR table_name LIKE '%II/366/%'"
        else:
            sql="SELECT TOP 5000 table_name,column_name,datatype,ucd FROM TAP_SCHEMA.columns"
        results[name]={"endpoint":url,"schema":query(url,sql),"status":"SCHEMA_RECEIVED"}
    except Exception as e:
        results[name]={"endpoint":url,"status":"UNAVAILABLE","error":str(e)}
cone="CIRCLE('ICRS',97.0967865903209,-65.5793115481931,0.0166666666667)"
for name,service,sql in [
 ("SIMBAD cone","SIMBAD",f"SELECT TOP 51 main_id,otype,ra,dec FROM basic WHERE 1=CONTAINS(POINT('ICRS',ra,dec),{cone})"),
 ("VSX cone","VizieR",f'SELECT TOP 51 Name,Type,RAJ2000,DEJ2000 FROM "B/vsx/vsx" WHERE 1=CONTAINS(POINT(\'ICRS\',RAJ2000,DEJ2000),{cone})')]:
    try: results[name]={"status":"QUERY_RECEIVED","query":sql,"response":query(services[service],sql)}
    except Exception as e: results[name]={"status":"UNAVAILABLE","query":sql,"error":str(e)}
for name,service,sql in [
 ("ESO cone","ESO",f"SELECT TOP 51 obs_id, target_name, s_ra, s_dec FROM ivoa.ObsCore WHERE 1=CONTAINS(POINT('ICRS',s_ra,s_dec),{cone})"),
 ("ASAS-SN cone","VizieR",f'SELECT TOP 51 * FROM "II/366/catalog" WHERE 1=CONTAINS(POINT(\'ICRS\',RAJ2000,DEJ2000),{cone})'),
 ("Exoplanet schema","Exoplanet.eu","SELECT table_name,column_name,ucd FROM TAP_SCHEMA.columns WHERE table_name LIKE '%exoplanet%'")]:
    try: results[name]={"status":"QUERY_RECEIVED","query":sql,"response":query(services[service],sql)}
    except Exception as e: results[name]={"status":"UNAVAILABLE","query":sql,"error":str(e)}
Path("international-catalog-probe.json").write_text(json.dumps(results,indent=2))
for name,r in results.items(): print(name,r["status"],r.get("error",""))
if any(r["status"]=="UNAVAILABLE" for r in results.values()): raise SystemExit(1)
