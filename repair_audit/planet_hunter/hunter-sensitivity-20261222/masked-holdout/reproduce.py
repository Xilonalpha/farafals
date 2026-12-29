#!/usr/bin/env python3
"""Replay patched exact numeric methods, verified FITS and frozen A nominees."""
from argparse import ArgumentParser
from pathlib import Path
from hashlib import sha256
from tempfile import TemporaryDirectory
import subprocess,sys
HERE=Path(__file__).resolve().parent
parser=ArgumentParser(description=__doc__)
parser.add_argument("repo",type=Path);parser.add_argument("cache",type=Path);parser.add_argument("--kotlinc",default="kotlinc")
a=parser.parse_args();a.repo=a.repo.resolve();a.cache.mkdir(parents=True,exist_ok=True)
sys.path.insert(0,str(a.repo/"repair_audit/residual_replay"))
from fap_method_pilot import ENGINE,engine_slice
with TemporaryDirectory() as work:
 p=Path(work); src=ENGINE.read_text();i=src.index("data class SectorCheck");j=src.find("internal fun isolatedDipEpoch",i)
 engine=p/"Engine.kt";engine.write_text(engine_slice(src)+src[i:len(src) if j==-1 else j]+"\ntypealias TessFitsLightCurveEngine = Engine\n")
 mask=p/"HunterMaskedHoldout.kt";mask.write_text(ENGINE.with_name("HunterMaskedHoldout.kt").read_text().replace("TessFitsLightCurveEngine.CenteredMedianWindow","Engine.CenteredMedianWindow"))
 jar=p/"replay.jar"
 deps=("TransitShape.kt","PlanetHunterPolicy.kt","HunterTceMatch.kt","HunterResiduals.kt")
 subprocess.run([a.kotlinc,engine,mask,HERE/"PatchedProductionReplay.kt",*(ENGINE.with_name(x) for x in deps),"-include-runtime","-d",jar],check=True)
 for panel in ["archived","fresh"]:
  rows=[]
  for line in (HERE/(panel+".tsv")).read_text().splitlines():
   r=line.split("\t");name=r[4];target=a.cache/name;expected=r[5]
   if not target.exists():
    temp=a.cache/(name+".part");uri="https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F"+name
    subprocess.run(["curl","--proto","=https","--proto-redir","=https","--fail","--silent","--show-error","--location","--max-redirs","2","--retry","2","--max-time","75","--max-filesize","18874368",uri,"-o",str(temp)],check=True)
    if sha256(temp.read_bytes()).hexdigest()!=expected:raise RuntimeError("Bad product hash "+name)
    temp.replace(target)
   if sha256(target.read_bytes()).hexdigest()!=expected:raise RuntimeError("Bad product hash "+name)
   r[4]=str(target.resolve());rows.append("\t".join(r))
  prepared=p/(panel+".tsv");prepared.write_text("\n".join(rows)+"\n")
  subprocess.run(["java","-Xmx384m","-jar",jar,prepared],check=True)
