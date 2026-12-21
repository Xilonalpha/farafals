#!/usr/bin/env python3
"""Replay paired artificial box injections on one pinned real MAST background."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent/"residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

BASE = "38ec1c736f0e4b8e7754217bfecfa0961e2cef3d"

def sha(blob):
    return hashlib.sha256(blob).hexdigest()

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("fits",type=Path)
    p.add_argument("--kotlinc",default="kotlinc")
    args = p.parse_args()
    import json
    manifest = json.loads((HERE.parent/"blind_campaign/blind-manifest.json").read_text())
    target = next(x for x in manifest["products"] if x["tic"] == 95846542 and x["sector"] == 46)
    if sha(args.fits.read_bytes()) != target["sha256"]:
        p.error("FITS differs from the original frozen MAST product")
    before = subprocess.check_output(["git","show",f"{BASE}:{ENGINE.as_posix()}"]).decode()
    for label, src in (("base",before),("candidate",ENGINE.read_text())):
        with tempfile.TemporaryDirectory() as tmp:
            d = Path(tmp)
            kernel = d/"Engine.kt"
            kernel.write_text(engine_slice(src))
            jar = d/"run.jar"
            subprocess.run([args.kotlinc,str(kernel),str(HERE/"NativeMedianInjection.kt"),
                            "-include-runtime","-d",str(jar)],check=True)
            print(f"# {label}\tengine={sha(src.encode())}\tfits={target['sha256']}",flush=True)
            subprocess.run(["java","-Xmx850m","-jar",str(jar),str(args.fits)],check=True)

if __name__=="__main__":
    main()
