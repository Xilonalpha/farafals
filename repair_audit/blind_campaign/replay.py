#!/usr/bin/env python3
"""Native-cadence blind engine pilot on real MAST FITS; no discovery/FAP claims."""
import argparse
import csv
import hashlib
import json
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import sys
import tempfile
from urllib.parse import urlencode

HERE=Path(__file__).resolve().parent
AUDIT=HERE.parent/"residual_replay"
sys.path.insert(0,str(AUDIT))
from fap_method_pilot import ENGINE,engine_slice
from fap_selective import path_index,materialize,INDEX

SEED=b"SINTESYS-BLIND-PILOT-e049660-S46-v1:"
FIXED=[
    ("KNOWN_PUBLISHED_TCE",110996418,46,"939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0"),
    ("KNOWN_EB_NEGATIVE_PLANET_CONTROL",53847727,17,"cda56b7c4eb238ba3b052749d4bad557f5965bd288955d299a0406410e21bf14"),
    ("KNOWN_EB_NEGATIVE_PLANET_CONTROL",53847727,57,"1dd5bd708590c31b3eb9a6195c67a3e71a51ea9e35938e82257875f06eb2010c"),
    ("KNOWN_EB_NEGATIVE_PLANET_CONTROL",53847727,84,"dd0acd54c0086ea01844ac79803c27886c32edb68d2bd71c517c334c4a7688c2"),
]

def digest(x):
    return hashlib.sha256(x).hexdigest()

def query(url):
    try:
        raw = subprocess.check_output(["curl","--proto","=https","-fsSL","--max-time","20",url])
        return {"sha256":digest(raw), "state":"HTTP_JSON", "response":json.loads(raw)}
    except (subprocess.CalledProcessError, ValueError):
        return {"state":"UNAVAILABLE"}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out",type=Path)
    parser.add_argument("--kotlinc",default="kotlinc")
    parser.add_argument("--frozen",type=Path,help="Verify against a previously published observed manifest.")
    a=parser.parse_args()
    out=a.out.resolve()
    for d in ("indexes","fits"):
        (out/d).mkdir(parents=True,exist_ok=True)
    ids=path_index(out,46)
    eligible=[tic for tic, names in ids.items() if len(names)==1 and tic not in {x[1] for x in FIXED}]
    picked=sorted(eligible,key=lambda v:digest(SEED+str(v).encode("ascii")))[:2]
    cohort=FIXED+[("CATALOG_BLIND_INDEX_CONTROL",tic,46,None) for tic in picked]
    with ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(lambda s:path_index(out,s),{x[2] for x in cohort if x[2]!=46}))
        fits=list(pool.map(lambda x:materialize(out,x[1],x[2]),cohort))
    records=[]
    for (role,tic,sector,pin),(f,meta) in zip(cohort,fits):
        if pin is not None and meta["sha256"] != pin:
            raise ValueError(f"TIC {tic} S{sector}: product digest differs from published pin")
        records.append(dict(**meta,role=role))
    raw=ENGINE.read_text()
    i=raw.index("data class SectorCheck")
    j=raw.index("internal fun isolatedDipEpoch",i) if "internal fun isolatedDipEpoch" in raw[i:] else len(raw)
    kernel=engine_slice(raw)+raw[i:j]
    shape=ENGINE.with_name("TransitShape.kt")
    manifest={"commit":subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip(),
              "engine_sha256":digest(ENGINE.read_bytes()),"shape_sha256":digest(shape.read_bytes()),
              "selection":{"seed":SEED.decode(),"eligible_index_roster":len(eligible),"picked_tics":picked},
              "index":{str(s):{"url":INDEX.format(s),"sha256":digest((out/"indexes"/f"s{s}.sh").read_bytes())} for s in sorted({x[2] for x in cohort})},
              "products":records}
    if a.frozen is not None:
        frozen=json.loads(a.frozen.read_text())
        for field in ("products","selection","index","engine_sha256","shape_sha256"):
            if frozen[field]!=manifest[field]:
                raise ValueError(f"Frozen {field} changed")
    (out/"blind-manifest.json").write_text(json.dumps(manifest,indent=2)+"\n")
    with tempfile.TemporaryDirectory() as temporary:
        d=Path(temporary)
        (d/"Engine.kt").write_text(kernel)
        (d/"inputs.tsv").write_text("".join(f"{r['tic']}\t{r['sector']}\t{r['role']}\t{f}\n"
            for (f,_),r in zip(fits,records)))
        jar=d/"campaign.jar"
        subprocess.run([a.kotlinc,str(d/"Engine.kt"),str(HERE/"BlindCampaign.kt"),str(shape),
                        "-include-runtime","-d",str(jar)],check=True)
        with (out/"blind-results.tsv").open("w") as stream:
            subprocess.run(["java","-Xmx850m","-jar",str(jar),str(d/"inputs.tsv")],stdout=stream,check=True)
    # Catalog lookup only follows search; no known ephemeris is passed to the JVM.
    tce=lambda tic:f"https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/{tic}/tces/"
    tap=lambda q:"https://exoplanetarchive.ipac.caltech.edu/TAP/sync?"+urlencode({"query":q,"format":"json"})
    urls={}
    for tic in picked:
        urls.update({
            f"{tic}_nasa_toi":tap(f"SELECT tid,toi,tfopwg_disp,pl_orbper,pl_tranmid FROM toi WHERE tid={tic}"),
            f"{tic}_nasa_ps":tap(f"SELECT tic_id,pl_name,pl_orbper,pl_tranmid FROM ps WHERE tic_id='TIC {tic}'"),
            f"{tic}_exo_mast_tce":tce(tic),
        })
    for tic in [110996418,*picked]:
        urls[f"{tic}_sector_46_event"]=f"https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/{tic}/info/?tce=1&sector=s0046-s0046"
    with ThreadPoolExecutor(max_workers=4) as pool:
        values=list(pool.map(query,urls.values()))
    catalog={k:dict(url=u,**v) for (k,u),v in zip(urls.items(),values)}
    ctoi="https://exofop.ipac.caltech.edu/tess/json/ctois.csv"
    try:
        raw = subprocess.check_output(["curl","--proto","=https","-fsSL","--max-time","30",ctoi])
        table = csv.DictReader(raw.decode("utf-8-sig").splitlines())
        if not table.fieldnames or "TIC ID" not in table.fieldnames:
            raise ValueError(f"Unrecognized CTOI schema: {table.fieldnames}")
        rows=list(table)
        if not rows:
            raise ValueError("Empty community catalog snapshot")
        catalog["community_ctoi"]={"url":ctoi,"state":"HTTP_CSV","sha256":digest(raw),
            "row_count":len(rows),"matches":{str(tic):sum(row["TIC ID"].strip()==str(tic) for row in rows) for tic in picked}}
    except (subprocess.CalledProcessError, ValueError) as error:
        catalog["community_ctoi"]={"url":ctoi,"state":"UNAVAILABLE","reason":type(error).__name__}
    (out/"catalog-lookups.json").write_text(json.dumps(catalog,indent=2)+"\n")
    rows=list(csv.DictReader((out/"blind-results.tsv").open(),delimiter="\t"))
    assert len(rows)==len(records)
    print(json.dumps({"hosts":len({r["tic"] for r in rows}),"target_sector_pairs":len(rows),
        "distinct_sectors":len({r["sector"] for r in rows}),"FITS":len(records),
        **{k:sum(int(r[k]) for r in rows) for k in ("raw_rows","quality_rows","analyzed_cadences")},
        "bls_periodic_flags":sum(r["status"]=="SIGNIFICANT_TRANSIT" for r in rows),
        "promoted_new_candidates":0},indent=2))

if __name__=="__main__":
    main()
