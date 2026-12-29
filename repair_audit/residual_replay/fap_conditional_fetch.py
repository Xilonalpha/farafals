"""Materialize only previously pinned public TESS product names, fail on drift."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("manifest",type=Path)
    p.add_argument("out",type=Path)
    p.add_argument("sector",type=int)
    a=p.parse_args()
    a.out.mkdir(parents=True,exist_ok=True)
    (a.out/"fits").mkdir(exist_ok=True)
    roster=a.manifest.parent/"pilot_2026_12_19_roster.json"
    manifest=json.loads(a.manifest.read_text())
    if digest(roster)!=manifest["roster_sha256"]:
        raise ValueError("Roster content changed")
    shutil.copyfile(roster,a.out/"roster.json")
    rows=json.loads(roster.read_text())["observations"]
    expected,=[r for r in manifest["runs"] if r[1]==a.sector]
    row,=[r for r in rows if r["tic_id"]==expected[0] and r["sector"]==a.sector]
    if row["file"] not in manifest["fits_files"] or Path(row["file"]).name!=row["file"]:raise ValueError("FITS name drift")
    tgt=a.out/"fits"/row["file"]
    url="https://mast.stsci.edu/api/v0.1/Download/file?uri=mast:TESS/product/"+row["file"]
    subprocess.run(["curl","--fail","--show-error","--silent","--location","--proto","=https",
                    "--retry","3","--max-time","120",url,"--output",str(tgt)],check=True)
    if tgt.stat().st_size<2880 or tgt.stat().st_size%2880!=0:
        raise ValueError("Response is not a full FITS product")
    with tgt.open("rb") as f:
        if f.read(9)!=b"SIMPLE  =":raise ValueError("Missing FITS header")
    (a.out/"products-SHA256SUMS.txt").write_text(f"{digest(tgt)}  fits/{tgt.name}\n")
    (a.out/"input-url.txt").write_text(url+"\n")
if __name__=="__main__":main()
