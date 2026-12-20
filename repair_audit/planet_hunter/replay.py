"""Real MAST engineering control for the Autonomous Planet Hunter, no FAP."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import json
from urllib.parse import urlencode
import sys
from tempfile import TemporaryDirectory
from concurrent.futures import ThreadPoolExecutor

HERE=Path(__file__).resolve().parent
AUDIT=HERE.parent/"residual_replay"
sys.path.insert(0,str(AUDIT))
from fap_method_pilot import ENGINE,engine_slice
from fap_selective import path_index,materialize,WASP
from fap_noise_inputs import download,write,sha

POLICY=ENGINE.with_name("PlanetHunterPolicy.kt")
SHAPE=ENGINE.with_name("TransitShape.kt")
WORKER=Path("app/src/main/java/com/synthesis/service/worker/AutonomousPlanetHunterWorker.kt")
RUNNER=WORKER.with_name("HunterSurveyRunner.kt")
EB="https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv"

def main():
    c=argparse.ArgumentParser(description=__doc__)
    c.add_argument("out",type=Path)
    c.add_argument("--kotlinc",default="kotlinc")
    a=c.parse_args()
    out=a.out.resolve()
    for d in ("indexes","fits"):
        (out/d).mkdir(parents=True,exist_ok=True)
    with ThreadPoolExecutor(max_workers=2) as pool:
        list(pool.map(lambda s:path_index(out,s),(97,98)))
    fits=[materialize(out,WASP,s) for s in (97,98)]
    write(out/"replay-manifest.json",dict(source=[p[1] for p in fits],label="KNOWN_PLANET_CONTROL_NEVER_A_NEW_CANDIDATE",
        exact_engine_sha256=sha(ENGINE),policy_sha256=sha(POLICY),worker_sha256=sha(WORKER),runner_sha256=sha(RUNNER),
        official_index_files=[str(out/"indexes"/f"s{s}.sh") for s in (97,98)],no_FAP_activated=True))
    download(EB,out/"published-EBS.csv")
    tap="https://exoplanetarchive.ipac.caltech.edu/TAP/sync?"+urlencode(dict(
        query=f"SELECT tid,toi,tfopwg_disp FROM toi WHERE tid={WASP}",format="json"))
    download(tap,out/"known-WASP-TOI.json")
    toi=json.loads((out/"known-WASP-TOI.json").read_text())
    if not isinstance(toi,list) or not toi or not all(int(r["tid"])==WASP for r in toi):
        raise ValueError("Known NASA TOI catalogue veto could not be established")
    print("NASA TOI known-target veto established:",toi,flush=True)
    raw=ENGINE.read_text()
    i=raw.index("data class SectorCheck")
    j=raw.index("internal fun isolatedDipEpoch",i) if "internal fun isolatedDipEpoch" in raw[i:] else len(raw)
    kernel=engine_slice(raw)+raw[i:j]
    shape=SHAPE.read_text()
    # Test the production policy against the real STScI index/EB source and the actual
    # FITS parser/detrender/BLS/frozen phase predictor used by the Worker.
    with TemporaryDirectory() as td:
        dr=Path(td)
        (dr/"Engine.kt").write_text(kernel)
        (dr/"Replay.kt").write_text((HERE/"HunterReplay.kt.in").read_text())
        jar=dr/"hunter.jar"
        subprocess.run([a.kotlinc,str(dr/"Engine.kt"),str(dr/"Replay.kt"),str(SHAPE),str(POLICY),
                        "-include-runtime","-d",str(jar)],check=True)
        args=[str(out/"indexes"/"s97.sh"),str(out/"indexes"/"s98.sh"),str(out/"published-EBS.csv")]+[str(f[0]) for f in fits]
        result=subprocess.run(["java","-Xmx1200m","-jar",str(jar),*args],capture_output=True,check=True,text=True)
        (out/"hunter-replay.log").write_text(result.stdout)
        print(result.stdout,end="")

if __name__=="__main__":
    main()
