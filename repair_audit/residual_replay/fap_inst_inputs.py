"""Materialize official TESS SPOC FITS. Download peer samples by catalog geometry, verify by headers."""
import concurrent.futures as cf
import csv
import hashlib
import json
from pathlib import Path
import re
import sys
import subprocess
import urllib.parse
import urllib.request
import time
import numpy as np
from astropy.io import fits
from fap_noise_inputs import INDEX, MAST, PAT, ROOT, download, sha, write

CBVP=re.compile(rb"tess\d+-s(\d{4})-([1-4])-([1-4])-\d+-s_cbv\.fits")
PLAN={"pairs":[[20,21],[40,41]],"seed":"SINTESYS-CBV-2026-12-19-v1","same":3,"other":3,
      "control":[25155310,98,"tess2025312202959-s0098-0000000025155310-0298-s_lc.fits",
        "5d1c954ee885a9dd2366fd88aeb1ded8d51a50b3a5dc56e7f000def3572fcd79"]}
def tidy(s):return re.sub(r"[^a-z0-9]","",s.lower())
def by_hash(tag,items):
    return sorted(items,key=lambda k:hashlib.sha256(f"{PLAN['seed']}:{tag}:{k}".encode()).digest())
def read_products(path,s):
    p={}
    for m in PAT.finditer(path.read_bytes()):
        if int(m[1])==s:p.setdefault(int(m[2]),set()).add(m[0].decode())
    return {i:next(iter(v)) for i,v in p.items() if len(v)==1}
def target_meta(path):
    lines=[x.lstrip("# ").strip() for x in path.read_text().splitlines() if x.strip()]
    idx=next(i for i,l in enumerate(lines) if "," in l and "camera" in l.lower() and "ccd" in l.lower())
    rows=csv.DictReader(lines[idx:])
    cols={tidy(s):s for s in rows.fieldnames}
    tic=next(cols[k] for k in ("ticid","tic","targetid","ticidentifier","ticcatalogid") if k in cols)
    cam,ccd=cols["camera"],cols["ccd"]
    known={}
    for r in rows:
        try: key=int(r[tic]); det=(int(r[cam]),int(r[ccd]))
        except (ValueError,TypeError):continue
        if key in known and known[key]!=det:raise ValueError(f"duplicate TIC with incompatible detector: {key}")
        if all(x in [1,2,3,4] for x in det):known[key]=det
    if len(known)<300:raise ValueError(f"unexpected planned list coverage: {path}")
    return known
def bounded_mit(s,path):
    url=f"https://tess.mit.edu/public/target_lists/2m/all_targets_S{s:03d}_v1.csv"
    try:
        subprocess.run(["curl","-fLsS","--proto","=https","--connect-timeout","8","--max-time","18",url,"-o",str(path)],check=True)
        return target_meta(path)
    except (subprocess.CalledProcessError,ValueError,KeyError,StopIteration) as e:
        print("MIT index unavailable/unusable; use exact SPOC headers",s,type(e).__name__,flush=True)
        return None

def remote_header(name):
    url=MAST+urllib.parse.quote("mast:TESS/product/"+name,safe="")
    req=urllib.request.Request(url,headers={"Range":"bytes=0-2879","Accept-Encoding":"identity"})
    for trial in range(2):
        try:
            with urllib.request.urlopen(req,timeout=10) as r:
                raw=r.read(2880)
            if len(raw)!=2880 or not raw.startswith(b"SIMPLE  ="):raise ValueError("not a FITS primary header")
            h=fits.Header.fromstring(raw.decode("ascii"))
            return tuple(int(h[k]) for k in ("SECTOR","TICID","CAMERA","CCD"))
        except (OSError,ValueError,KeyError) as e:
            if trial:
                raise RuntimeError(f"official FITS primary header unavailable for {name}: {e}") from e
    raise AssertionError("unreachable")

def header_group(s,tic,p,excluded,out):
    got={}
    _,_,ca,cc=remote_header(p[tic])
    got[tic]=(ca,cc)
    names=by_hash(f"header-peer:{s}",p.keys()-excluded-{tic})
    same=other=0
    with cf.ThreadPoolExecutor(12) as pool:
        for i in range(0,288,24):
            for k,result in zip(names[i:i+24],pool.map(remote_header,[p[j] for j in names[i:i+24]])):
                sec,t,cam,ccd=result
                if sec!=s or t!=k or not (1<=cam<=4 and 1<=ccd<=4):raise ValueError("authoritative header identity mismatch")
                got[k]=(cam,ccd)
                if cam==ca and ccd==cc:same+=1
                elif cam==ca:other+=1
            if same>=PLAN["same"] and other>=PLAN["other"]:break
        else:raise ValueError(f"SPOC header fallback did not find verified peers {s}, {same}/{other}")
    write(out/"indices"/f"header-cohort-{s}.json",got)
    return got
def days_from_header(p):
    with fits.open(p,memmap=False) as ff:
        h=ff[0].header
        return [int(h[k]) for k in ("SECTOR","TICID","CAMERA","CCD")]
def acquire(out,name):
    f=out/"fits"/name
    url=MAST+urllib.parse.quote("mast:TESS/product/"+name,safe="")
    if not f.exists():
        t=f.with_suffix(".part")
        download(url,t)
        with t.open("rb") as h:
            if h.read(9)!=b"SIMPLE  =" or t.stat().st_size%2880!=0:raise ValueError(f"not valid FITS {name}")
        t.rename(f)
    return dict(name=name,url=url,sha256=sha(f),bytes=f.stat().st_size)
def get_index(out,s):
    c=out/"indices"/f"cbv-{s}.sh"
    download(INDEX.format(s).replace("_lc.sh","_cbv.sh"),c)
    d={}
    for m in CBVP.finditer(c.read_bytes()):
        if int(m[1])==s:d.setdefault((int(m[2]),int(m[3])),set()).add(m[0].decode())
    if not d:raise ValueError(f"no short cadence CBV files sector {s}")
    return d
def prep(out):
    (out/"indices").mkdir(parents=True,exist_ok=True)
    (out/"fits").mkdir(exist_ok=True)
    p={}; t={}; q={}
    exclusions={233076668,219105238,288470165,27188070,293806873,233052719,54962195,25155310}
    exclusions.update(r["tic_id"] for r in json.loads((ROOT/"pilot_2026_12_19_roster.json").read_text())["observations"])
    for s in sorted({s for pair in PLAN["pairs"] for s in pair}):
        f=out/"indices"/f"lc-{s}.sh"
        download(INDEX.format(s),f)
        p[s]=read_products(f,s)
        f=out/"indices"/f"targets-{s}.csv"
        t[s]=bounded_mit(s,f)
        q[s]=get_index(out,s)
        print("INDEX",s,len(p[s]),len(t[s]) if t[s] is not None else "SPOC-header fallback",len(q[s]),flush=True)
    dests=[]
    eligible_tics=set()
    for a,b in PLAN["pairs"]:
        eligible=(p[a].keys() & p[b].keys())-exclusions-eligible_tics
        if t[a] is not None:eligible &= t[a].keys()
        if t[b] is not None:eligible &= t[b].keys()
        tic=by_hash(f"primary:{a}:{b}",eligible)[0]
        eligible_tics.add(tic)
        dests.append(dict(tic=tic,a=a,b=b,eligible=len(eligible)))
    roster=[]
    for r in dests:
        tic=r["tic"]
        for role,s in (("A",r["a"]),("B",r["b"])):
            if t[s] is None:t[s]=header_group(s,tic,p[s],exclusions|eligible_tics,out)
            cam,ccd=t[s][tic]
            eligible=(p[s].keys() & t[s].keys())-exclusions-eligible_tics
            same=by_hash(f"same:{s}",[v for v in eligible if t[s][v]==(cam,ccd)])[:PLAN["same"]]
            other=by_hash(f"other:{s}",[v for v in eligible if t[s][v][0]==cam and t[s][v][1]!=ccd])[:PLAN["other"]]
            vec,=q[s][cam,ccd]
            for label,group,n in [("same",same,PLAN["same"]),("other",other,PLAN["other"])]:
                if len(group)!=n:raise ValueError(f"no {label} peer coverage sector {s}")
            roster.append(dict(tic=tic,sector=s,phase=role,camera=cam,ccd=ccd,cbv=vec,lc=p[s][tic],
                               same=[(v,p[s][v],*t[s][v]) for v in same],other=[(v,p[s][v],*t[s][v]) for v in other]))
    write(out/"roster.json",dict(plan=PLAN,pairs=dests,inputs=roster))
    (out/"roster.sha256").write_text(sha(out/"roster.json")+"\n")
def fetch_phase(out,phase):
    if sha(out/"roster.json")!=(out/"roster.sha256").read_text().strip():raise ValueError("roster changed")
    m=json.loads((out/"roster.json").read_text())
    rows=[r for r in m["inputs"] if r["phase"]==phase]
    names={f for r in rows for f in [r["lc"],r["cbv"],*(q[1] for q in r["same"]+r["other"])]}
    if phase=="B":
        if sha(out/"freeze.json")!=(out/"freeze.sha256").read_text().strip():raise ValueError("noise model freeze missing")
        names.add(PLAN["control"][2])
    with cf.ThreadPoolExecutor(5) as pool:
        provenance=list(pool.map(lambda n:acquire(out,n),sorted(names)))
    for r in rows:
        h=days_from_header(out/"fits"/r["lc"])
        if h!=[r["sector"],r["tic"],r["camera"],r["ccd"]]:raise ValueError(f"target planned/actual mismatch {h} {r}")
        for tic,f,cam,ccd in r["same"]+r["other"]:
            h=days_from_header(out/"fits"/f)
            if h!=[r["sector"],tic,cam,ccd]: raise ValueError(f"peer planned/actual mismatch {h}")
    if phase=="B":
        t,s,n,pin=PLAN["control"]
        if sha(out/"fits"/n)!=pin or days_from_header(out/"fits"/n)[:2]!=[s,t]:
            raise ValueError("positive-control identity corrupted")
    write(out/f"provenance-{phase}.json",provenance)

def main():
    phase,folder=sys.argv[1:]
    out=Path(folder)
    if phase=="reserve":prep(out)
    else:fetch_phase(out,phase)
if __name__=="__main__":main()
