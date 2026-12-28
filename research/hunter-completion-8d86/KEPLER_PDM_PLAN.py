"""Frozen public metadata-only followup; no light curves, protected identities or new sample."""
from pathlib import Path
import hashlib,json
root=Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(root/"DR25_STELLAR_RESPONSE.json").read_bytes()
koiraw=(root/"CUMULATIVE_KOI_RESPONSE.json").read_bytes()
ks=json.loads(raw); koi={int(x["kepid"]) for x in json.loads(koiraw)}
dur=("01p5","02p0","02p5","03p0","03p5","04p5","05p0","06p0","07p5","09p0","10p5","12p0","12p5","15p0")
g=sorted(int(r["kepid"]) for r in ks if int(r["kepid"]) not in koi and r.get("ntce")==0 and r.get("timeoutsumry")==1
   and all(r.get("timeout"+s)==0 and r.get("mesthres"+s)==7.1 and isinstance(r.get("rrmscdpp"+s),(int,float)) and r["rrmscdpp"+s]>0 for s in dur))
assert len(g)==3 and len(set(g))==3
plan={"scope":"PUBLIC_DERIVED_KEPLER_DR25_DETECTION_METRICS_NOT_PHOTOMETRY_OR_NULL_CERTIFICATION","frozen_predicate":"previous exact historical no-KOI/no-TCE full 14-duration metadata, unchanged","input_sha256":{"DR25_STELLAR":H(raw),"CUMULATIVE_KOI":H(koiraw)},"nominal_target_digest":H(("\n".join(map(str,g))+"\n").encode()),"sample_size":len(g),"products_per_target":["window","onesigdepth"],"max_bytes_per_product":4000000,"max_requests":6,"period_days":[0.6,1,2,5,10,20,50,100],"duration_hours":[1.5,3,6],"depth_ppm":[50,80,120,300,800],"lookup":"nearest period within tabulated range only; no replacement for NaN, no extrapolation, no interpolation across unavailable data","diagnostic":"window and delta/OSD, historical threshold 7.1 only; not detection completeness, null truth, Hunter calibration or transferable FAP","protected_access":False}
def url(k,kind):
    s=f"{k:09d}"
    return f"https://exoplanetarchive.ipac.caltech.edu/data/KeplerData/{s[:3]}/{s[:6]}/{s}/tps/kplr{s}_dr25_{kind}.fits"
if __name__=="__main__":
    p=root/"KEPLER_PDM_PLAN.json"
    b=(json.dumps(plan,sort_keys=True,indent=2)+"\n").encode()
    if p.exists(): assert p.read_bytes()==b
    else: p.write_bytes(b)
    print(H(b))
