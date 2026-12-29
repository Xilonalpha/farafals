"""Reproduce the six frozen public detection-metric requests, never bulk or protected data."""
from KEPLER_PDM_PLAN import *
import subprocess
if __name__=="__main__":
    assert H((root/"KEPLER_PDM_PLAN.json").read_bytes())=="4d1cb2f290aaddada35cd669b231ff413974f287c311dfe7f2b65220e170aec9"
    out=root/"pdm";out.mkdir(exist_ok=True)
    for i,k in enumerate(g):
        for kind in plan["products_per_target"]:
            p=out/f"{i}-{kind}.fits"; hp=p.with_suffix(".headers")
            if p.exists() or hp.exists():
                raise RuntimeError("existing request evidence: preserve rather than repeat")
            result=subprocess.run(["curl","-fL","--connect-timeout","10","--max-time","45","--max-filesize",str(plan["max_bytes_per_product"]),"-sS","-D",str(hp),"-o",str(p),url(k,kind)],capture_output=True)
            print(i,kind,result.returncode,p.stat().st_size if p.exists() else None,flush=True)
            if result.returncode:
                raise RuntimeError("request unavailable; preserve existing receipts")
