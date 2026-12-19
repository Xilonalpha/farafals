"""Replay a frozen manifest against unmodified extracted SINTESYS Kotlin methods."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from fap_method_pilot import ENGINE, engine_slice
from fap_conditional import MODES, read

def hashfile(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("data",type=Path)
    p.add_argument("out",type=Path)
    p.add_argument("--kotlinc",default="kotlinc")
    p.add_argument("--jobs",type=int,default=3)
    p.add_argument("--sector",type=int)
    p.add_argument("--manifest",type=Path,required=True)
    p.add_argument("--manifest-sha256",required=True)
    a=p.parse_args()
    base=Path(__file__).resolve().parent
    if hashfile(a.manifest)!=a.manifest_sha256:raise ValueError("Frozen experiment manifest mismatch")
    manifest=json.loads(a.manifest.read_text())
    roster=a.data/"roster.json"
    if hashfile(roster)!=manifest["roster_sha256"]:raise ValueError("Source roster mismatch")
    rows=json.loads(roster.read_text())["observations"]
    pins={Path(n).name:h for h,n in (ln.split("  ",1) for ln in (a.data/"products-SHA256SUMS.txt").read_text().splitlines())}
    spec=[]
    eligible=set()
    selected=[r for r in manifest["runs"] if a.sector is None or r[1]==a.sector]
    if not selected:raise ValueError("sector not frozen")
    for tic,s,n in selected:
        if not (160<=n<65536):raise ValueError("unsupported fixed budget")
        row,=[r for r in rows if r["tic_id"]==tic and r["sector"]==s]
        fits=(a.data/"fits"/row["file"]).resolve()
        if hashfile(fits)!=pins[row["file"]] or row["file"] not in manifest["fits_files"]:
            raise ValueError(f"FITS input mismatch: {row['file']}")
        seedkey=(tic%(1<<16),s)
        if seedkey in eligible:
            raise ValueError("RNG namespace collision")
        eligible.add(seedkey)
        for mode in ("observed",)+MODES:
            spec.append(f"{tic}\t{s}\t{mode}\t{1 if mode=='observed' else n}\t{fits}\n")
    evidence=ENGINE.read_bytes()
    source=engine_slice(evidence.decode())+(base/"FapConditional.kt.in").read_text()
    with TemporaryDirectory() as td:
        src=Path(td)/"Conditional.kt"
        jar=Path(td)/"conditional.jar"
        src.write_text(source)
        comp=subprocess.run([a.kotlinc,"-version"],text=True,capture_output=True,check=True)
        jdk=subprocess.run(["java","-version"],text=True,capture_output=True,check=True)
        subprocess.run([a.kotlinc,str(src),"-include-runtime","-d",str(jar)],check=True)
        def run(task):
            cmd=["java","-Xmx850m","-jar",str(jar)]
            r=subprocess.run(cmd,input=task,text=True,capture_output=True)
            if r.returncode:
                raise RuntimeError(f"Trace failed {task.split()[:4]}: {r.stderr}")
            print("COMPLETE",*task.split("\t")[:4],flush=True)
            return r.stdout
        with ThreadPoolExecutor(max_workers=a.jobs) as pool:
            trace="".join(pool.map(run,spec))
    a.out.mkdir(parents=True,exist_ok=True)
    path=a.out/"conditional.tsv"
    path.write_text(trace)
    read(path,selected)
    report={"engine_sha256":hashfile(ENGINE),"compiled_source_sha256":hashlib.sha256(source.encode()).hexdigest(),
            "compiler":(comp.stderr or comp.stdout).strip(),"jdk":(jdk.stderr or jdk.stdout).strip(),
            "frozen_manifest_sha256":a.manifest_sha256,"trace_sha256":hashfile(path)}
    (a.out/"conditional-provenance.json").write_text(json.dumps(report,indent=2)+"\n")

if __name__=="__main__":main()
