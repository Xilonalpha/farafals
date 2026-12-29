"""Freeze a deterministic catalogue-independent cohort, then acquire public FITS by role."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import urllib.parse

ROOT = Path(__file__).resolve().parent
INDEX = "https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{}_lc.sh"
MAST = "https://mast.stsci.edu/api/v0.1/Download/file?uri="
PAT = re.compile(rb"tess\d+-s(\d{4})-(\d{16})-\d+-s_lc\.fits")
PLAN = {"pairs":[[20,21],[40,41],[54,55]],"each":2,"salt":"SINTESYS-FAP-noise-2026-12-19-v1",
        "known":[25155310,[97,96,95,94,1],98],"grid_days":1/48}
def sha(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def download(url,p):
    # Exit 52 (empty response from the official archive) is not in curl's default
    # retry set. Keep retries bounded and do not accept a fallback/simulated product.
    subprocess.run(["curl","-fLsS","--proto","=https","--proto-redir","=https",
                    "--max-time","120","--retry","3","--retry-all-errors","--retry-max-time","240",
                    url,"-o",str(p)],check=True)
def write(p, data):
    Path(p).write_text(json.dumps(data,indent=2,sort_keys=True,allow_nan=False)+"\n")

def reserve(out):
    (out/"indexes").mkdir(parents=True,exist_ok=True)
    exclusions={x["tic_id"] for x in json.loads((ROOT/"pilot_2026_12_19_roster.json").read_text())["observations"]}
    used=exclusions|{PLAN["known"][0],54962195}
    table={}
    indexes={}
    for s in sorted({s for pair in PLAN["pairs"] for s in pair} | set(PLAN["known"][1])):
        f=out/"indexes"/f"s{s}.sh"
        download(INDEX.format(s),f)
        groups={}
        for m in PAT.finditer(f.read_bytes()):
            if int(m[1])==s:
                groups.setdefault(int(m[2]),set()).add(m[0].decode("ascii"))
        table[s]={k:next(iter(v)) for k,v in groups.items() if len(v)==1}
        if len(table[s])<1000:raise ValueError("unexpected index size")
        indexes[s]={"url":INDEX.format(s),"sha256":sha(f),"products":len(table[s])}
    rows=[]
    for a,b in PLAN["pairs"]:
        eligible=(table[a].keys() & table[b].keys()) - used
        pick=sorted(eligible,key=lambda v:hashlib.sha256(f"{PLAN['salt']}:{a}:{b}:{v}".encode()).digest())[:PLAN["each"]]
        if len(pick)!=PLAN["each"]:raise ValueError("empty overlap")
        for v in pick:
            rows.append(dict(tic=v,A=table[a][v],B=table[b][v],sa=a,sb=b,role="UNADJUDICATED",eligible=len(eligible)))
        used.update(pick)
    known,candidates,sb=PLAN["known"]
    sa=next(s for s in candidates if known in table[s])
    a=table[sa][known]
    b="tess2025312202959-s0098-0000000025155310-0298-s_lc.fits"
    pin="5d1c954ee885a9dd2366fd88aeb1ded8d51a50b3a5dc56e7f000def3572fcd79"
    rows.append(dict(tic=known,A=a,B=b,sa=sa,sb=sb,role="ENGINEERING_POSITIVE",shaB=pin))
    write(out/"roster.json",dict(plan=PLAN,targets=rows,indexes=indexes,prior_exclusions=sorted(exclusions)))

def fetch(out,role):
    if role not in ("A","B"):raise ValueError("invalid role")
    man=out/"roster.json"
    frozen=(out/"roster.sha256").read_text().strip()
    if frozen!=sha(man):raise ValueError("post-selection drift")
    if role=="B":
        plan=out/"freeze.json"
        if not plan.is_file() or sha(plan)!=(out/"freeze.sha256").read_text().strip():
            raise ValueError("training lock required before opening independent observations")
    (out/f"fits-{role}").mkdir()
    evidence={}
    for row in json.loads(man.read_text())["targets"]:
        name=row[role]
        if not PAT.fullmatch(name.encode()) or Path(name).name!=name:raise ValueError("invalid FITS name")
        file=out/f"fits-{role}"/name
        url=MAST+urllib.parse.quote("mast:TESS/product/"+name,safe="")
        download(url,file)
        with file.open("rb") as f:
            if f.read(9)!=b"SIMPLE  =" or file.stat().st_size%2880!=0:raise ValueError(file)
        actual=sha(file)
        if row.get(f"sha{role}",actual)!=actual:raise ValueError("positive-control digest drift")
        evidence[row["tic"]]=dict(url=url,sha256=actual,bytes=file.stat().st_size)
    write(out/f"fits-{role}.json",evidence)

def main():
    phase,folder=sys.argv[1:]
    out=Path(folder)
    if phase=="reserve":
        reserve(out)
        (out/"roster.sha256").write_text(sha(out/"roster.json")+"\n")
    else:
        fetch(out,phase)
if __name__=="__main__":main()
