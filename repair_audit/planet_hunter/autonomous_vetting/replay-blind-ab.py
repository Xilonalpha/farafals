#!/usr/bin/env python3
"""Small, fixed, real MAST A/B host research control; not Android or FAP."""
import argparse
import concurrent.futures
import json
from pathlib import Path
import resource
import subprocess
import sys
import time
from urllib.parse import urlencode

HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parents[1]/"residual_replay"))
from fap_method_pilot import ENGINE,engine_slice
from fap_selective import path_index,materialize,INDEX
from fap_noise_inputs import sha,write

SEED="SINTESYS-BLIND-97-98-V1:"
BASE=Path("app/src/main/java/com/synthesis")
WORKER=BASE/"service/worker"

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out",type=Path)
    parser.add_argument("--kotlinc",default="kotlinc")
    parser.add_argument("--json-jar",type=Path,required=True)
    parser.add_argument("--frozen-catalogs",type=Path,help="Verify prior response files and do not query live again")
    opt=parser.parse_args()
    o=opt.out.resolve()
    for n in ("fits","indexes","raw-catalogs"): (o/n).mkdir(parents=True,exist_ok=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        a,b=pool.map(lambda s:path_index(o,s),(97,98))
    shared=a.keys()&b.keys()
    eligible=[t for t in shared if len(a[t])==len(b[t])==1]
    import hashlib
    rank=lambda t:hashlib.sha256((SEED+str(t)).encode()).hexdigest()
    roster=sorted(eligible,key=rank)[:5]
    frozen=json.loads(opt.frozen_catalogs.read_text()) if opt.frozen_catalogs else None
    if frozen:
        assert frozen["fixedTics"]==roster and frozen["seed"]==SEED
        assert all(sha(o/"indexes"/f"s{e['sector']}.sh")==e["sha256"] for e in frozen["indices"])
    pinned={e["tic"]:e for e in frozen["checking"]} if frozen else {}
    raw=ENGINE.read_text()
    i=raw.index("data class SectorCheck")
    j=raw.index("internal fun isolatedDipEpoch",i) if "internal fun isolatedDipEpoch" in raw[i:] else len(raw)
    (o/"Engine.kt").write_text(engine_slice(raw)+raw[i:j])
    jar=o/"ab.jar"
    extras=[ENGINE.with_name(f"{s}.kt") for s in ("TransitShape","PlanetHunterPolicy","HunterResiduals","HunterTceMatch","HunterWindowEvidence")]
    extras+=[WORKER/f"{s}.kt" for s in ("HunterDiscoveryCampaign","HunterExoMast","HunterStatus")]
    subprocess.run([opt.kotlinc,"-cp",str(opt.json_jar.resolve()),str(o/"Engine.kt"),str(HERE/"BlindAB.kt"),
                    *map(str,extras),"-include-runtime","-d",str(jar)],check=True)
    java=["java","-Xmx850m","-cp",f"{jar}:{opt.json_jar.resolve()}","com.synthesis.engine.xilon.BlindABKt"]
    def fetch(t):
        tap=lambda q:"https://exoplanetarchive.ipac.caltech.edu/TAP/sync?"+urlencode({"query":q,"format":"json"})
        urls=[
            tap(f"SELECT tid,toi FROM toi WHERE tid={t}"),
            tap(f"SELECT tic_id,pl_name FROM pscomppars WHERE tic_id='TIC {t}' OR tic_id='{t}'"),
            f"https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/{t}/tces/",
            f"https://exofop.ipac.caltech.edu/tess/download_ctoi.php?ctoi={t}&output=pipe"
        ]
        files=[o/"raw-catalogs"/f"{t}-{i}" for i in range(4)]
        receipts=[]
        try:
            if frozen and pinned[t]["selection"]=="CATALOG_INCOMPLETE":
                return pinned[t]
            for i,(u,f) in enumerate(zip(urls,files)):
                if not frozen:
                    subprocess.run(["curl","-fLsS","--proto","=https","--proto-redir","=https",
                        "--max-time","18","--retry","1","--retry-max-time","24",u,"-o",str(f)],check=True)
                receipts.append({"url":u,"sha256":sha(f)})
                if frozen and receipts[-1] != pinned[t]["queries"][i]:
                    raise RuntimeError(f"Frozen response drift: {t} / {i}")
            values=json.loads(subprocess.check_output([*java,"catalog",str(t),*map(str,files)],stderr=subprocess.DEVNULL))
            return {"tic":t,"seed_rank":rank(t),"queries":receipts,**values}
        except (subprocess.CalledProcessError,ValueError):
            return {"tic":t,"seed_rank":rank(t),"queries":receipts,"selection":"CATALOG_INCOMPLETE"}
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        catalog=list(pool.map(fetch,roster))
    rows=[]
    for c in catalog:
        if c["selection"]!="ELIGIBLE": continue
        t=c["tic"]
        try:
            p,m=materialize(o,t,97);q,n=materialize(o,t,98)
            c["products"]=[m,n]
            if frozen:
                assert c["products"] == pinned[t]["products"], f"Frozen FITS drift: {t}"
            start=time.perf_counter()
            result=json.loads(subprocess.check_output([*java,"fit",str(t),str(p),str(q)],stderr=subprocess.DEVNULL))
            result["hostFitElapsedSeconds"]=time.perf_counter()-start
            rows.append(result)
        except (subprocess.CalledProcessError,ValueError):
            rows.append({"tic":t,"scope":"UNVERIFIED_INPUT_OR_RUNTIME"})
    usage=resource.getrusage(resource.RUSAGE_CHILDREN)
    result={"scope":"FINITE_HOST_COHORT_NOT_DEVICE_CAMPAIGN","seed":SEED,"indexIntersection":len(shared),
        "eligibleUniqueProductPairsBeforeCatalogChecks":len(eligible),"fixedTics":roster,"checking":catalog,"fit":rows,
        "indices":[{"sector":s,"url":INDEX.format(s),"sha256":sha(o/"indexes"/f"s{s}.sh")} for s in (97,98)],
        "engineSha256":sha(ENGINE),"sourceChildPeakRssKiBIncludesCompiler":usage.ru_maxrss,
        "childUserSecondsIncludesNetworkAndCompiler":usage.ru_utime,"childSystemSeconds":usage.ru_stime}
    write(o/"blind-ab-receipt.json",result)
    print(json.dumps({"catalogEligible":sum(c["selection"]=="ELIGIBLE" for c in catalog),
         "scored":sum("completedGrid" in r for r in rows),"acceptedA":sum(r.get("A_gate")==True for r in rows),
         "knownFalseClaim":"NONE; NOT A CONFIRMED PLANET OR FAP"}),flush=True)

if __name__=="__main__": main()
