import json, hashlib, re, sys
from pathlib import Path
from urllib.request import urlopen
from urllib.parse import urlencode
from astroquery.mast import Observations
from astropy.io import fits

root=Path(__file__).parent
out=Path(sys.argv[1]); out.mkdir(parents=True,exist_ok=True)
cfg=json.loads((root/"control_candidates.json").read_text())
def canonical_tic(value):
    match=re.fullmatch(r"(?:TIC\s+)?(\d+)",str(value).strip(),re.IGNORECASE)
    if not match: raise ValueError("Invalid TIC identifier: "+repr(value))
    return int(match[1])

ids=set(cfg["tic_ids"])-set(cfg["excluded_initial"])
for p in (root.parent/"rc123_observed/results.jsonl",root.parent/"rc123_observed/holdout/observed.jsonl"):
    ids-= {canonical_tic(r["tic_id"]) for r in map(json.loads,p.read_text().splitlines())}
def tap(query):
    url="https://exoplanetarchive.ipac.caltech.edu/TAP/sync?"+urlencode({"query":query,"format":"json"})
    with urlopen(url,timeout=120) as f: return json.load(f)
known=set()
for table,col in [("toi","tid"),("ps","tic_id")]:
    rows=tap("select distinct "+col+" from "+table+" where "+col+" is not null")
    if not rows: raise RuntimeError("Empty catalog: "+table)
    (out/(table+".json")).write_text(json.dumps(rows))
    known.update(canonical_tic(r[col]) for r in rows)
report=[]
for tic in sorted(ids):
    if tic in known:
        report.append(dict(tic_id=tic,status="CATALOG_MATCH_EXCLUDED")); continue
    obs=Observations.query_criteria(obs_collection="TESS",target_name=str(tic),provenance_name="SPOC",dataproduct_type="timeseries")
    if not len(obs):
        report.append(dict(tic_id=tic,status="NO_OBSERVATIONS")); continue
    products=Observations.get_product_list(obs)
    candidates=[]
    for row in products:
        name=str(row["productFilename"])
        m=re.fullmatch(r"tess\d+-s(\d+)-(\d+)-\d+-s_lc\.fits",name)
        if m and int(m[2])==tic: candidates.append((int(m[1]),name,str(row["dataURI"])))
    if not candidates:
        report.append(dict(tic_id=tic,status="NO_SPOC_LC")); continue
    sector,name,uri=min(candidates)
    path=out/name
    with urlopen("https://mast.stsci.edu/api/v0.1/Download/file?"+urlencode({"uri":uri}),timeout=180) as f: path.write_bytes(f.read())
    with fits.open(path,checksum=True) as hdus:
        if int(hdus[0].header["TICID"])!=tic or int(hdus[0].header["SECTOR"])!=sector: raise ValueError("FITS identity mismatch")
        if not {"TIME","PDCSAP_FLUX","QUALITY"}<=set(hdus[1].columns.names): raise ValueError("Missing columns")
    report.append(dict(tic_id=tic,sector=sector,file=name,sha256=hashlib.sha256(path.read_bytes()).hexdigest(),status="UNREVIEWED_CANDIDATE",review_reference=cfg["source"]))
(out/"controls.json").write_text(json.dumps(report,indent=2))
print(json.dumps(report,indent=2))
