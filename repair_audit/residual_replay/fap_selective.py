"""Selective exact-orbit check on frozen candidate ephemerides; no real target is null-certified."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import warnings

from fap_method_pilot import ENGINE,engine_slice
from fap_noise_inputs import INDEX,MAST,PAT,download,sha,write

FAMILY=[(233076668,20,21),(219105238,20,21),(288470165,40,41),
        (27188070,40,41),(293806873,54,55),(233052719,54,55)]
WASP=25155310
WASP_EPHEM=[3.28878703,2458827.416215-2457000,3.420]
WASP_SECTORS=(97,98)
CONTROL98="tess2025312202959-s0098-0000000025155310-0298-s_lc.fits"
PIN98="5d1c954ee885a9dd2366fd88aeb1ded8d51a50b3a5dc56e7f000def3572fcd79"
def holm(p,alpha=.01):
    if not 0<alpha<1 or any(not 0<=z<=1 for z in p.values()):
        raise ValueError("invalid input to Holm")
    order=sorted(p,key=lambda j:(p[j],j))
    ans=[]
    for i,j in enumerate(order):
        if p[j]>alpha/(len(order)-i):
            break
        ans.append(j)
    return ans
def merge_and(p):
    if not p or any(not 0<=z<=1 for z in p):raise ValueError("empty or invalid inputs")
    return max(p)
def merge_or(p):
    if not p or any(not 0<=z<=1 for z in p):raise ValueError("empty or invalid inputs")
    return min(1.,len(p)*min(p))
def berger_exact(numbers,upper,gamma):
    """Integer location with pointwise sign-symmetry; upper endpoint known with coverage >=1-gamma."""
    if not 0<=gamma<=1 or len(numbers)>16 or not isinstance(upper,int) or any(not isinstance(q,int) for q in numbers):
        raise ValueError("bad bounded group")
    sums=[0]
    for q in numbers:sums += [z+q-upper for z in sums]
    return min(1.,sum(z<=0 for z in sums)/len(sums)+gamma)
def ranks(scores):
    """Distinct held-out score units must be exchangeable at the stated conditioning level."""
    if not scores:raise ValueError("missing target")
    return sum(s>=scores[-1] for s in scores)/len(scores)
def path_index(out,s):
    p=out/"indexes"/f"s{s}.sh"
    if not p.is_file():download(INDEX.format(s),p)
    grouped={}
    for m in PAT.finditer(p.read_bytes()):
        if int(m[1])==s:
            grouped.setdefault(int(m[2]),set()).add(m[0].decode("ascii"))
    return grouped
def materialize(out,tic,s):
    name,=path_index(out,s)[tic]
    f=out/"fits"/name
    from urllib.parse import quote
    link=MAST+quote("mast:TESS/product/"+name,safe="")
    if not f.exists():download(link,f)
    if tic==WASP and s==98:
        if name!=CONTROL98 or sha(f)!=PIN98:raise ValueError("WASP identity drift")
    return f,dict(tic=tic,sector=s,file=name,sha256=sha(f),url=link)
def run(jar,args):
    r=subprocess.run(["java","-Xmx850m","-jar",str(jar),*map(str,args)],
                     check=False,capture_output=True,text=True)
    if r.returncode:raise RuntimeError(f"Kotlin replay failed {args}: {r.stderr}")
    return r.stdout
def before(out,jar):
    roster={"family":FAMILY,"engineering_positive":{"tic":WASP,"sectors":WASP_SECTORS,
                                                    "ephem":WASP_EPHEM},"frozen_first":True}
    write(out/"preregistered-family.json",roster)
    result=[]
    for tic,a,b in FAMILY:
        f,meta=materialize(out,tic,a)
        raw=run(jar,[f,tic,a])
        (out/f"A-{tic}.tsv").write_text(raw)
        k=raw.strip().split("\t")
        if len(k)!=9 or k[0]!="DISCOVERY":raise ValueError("Kotlin discovery output drift")
        ephem=list(map(float,k[4:7])) if k[3]=="SIGNIFICANT_TRANSIT" else None
        result.append(dict(tic=tic,A=a,B=b,discovery_status=k[3],ephem=ephem,a_end=float(k[8]),provenance=meta))
    write(out/"A-lock.json",dict(roster_sha256=sha(out/"preregistered-family.json"),rows=result))
    (out/"A-lock.sha256").write_text(sha(out/"A-lock.json")+"\n")
    return result
def after(out,jar):
    lock=out/"A-lock.json"
    if sha(lock)!=(out/"A-lock.sha256").read_text().strip():raise ValueError("A lock changed")
    a=json.loads(lock.read_text())
    if a["roster_sha256"]!=sha(out/"preregistered-family.json"):raise ValueError("family drift")
    def target(tic,s,ephem,a_end=None):
        f,meta=materialize(out,tic,s)
        raw=run(jar,[f,tic,s,*ephem])
        (out/f"B-{tic}-{s}.tsv").write_text(raw)
        vals=raw.splitlines()
        k=vals.pop().split("\t")
        if len(k)!=10 or k[0]!="FIXED" or int(k[1])!=tic or int(k[2])!=s:raise ValueError("B fixed result identity drift")
        n,num,den=map(int,k[4:7])
        if n!=len(vals) or den!=2**n or not 1<=num<=den:raise ValueError("orbit mismatch")
        if a_end is not None and float(k[8])<=a_end:raise ValueError("overlapping sectors")
        d=[int(l.split("\t")[5]) for l in vals]
        raw_rank=num/den
        if berger_exact(d,0,0.)!=raw_rank:raise ValueError("independent Python enumeration disagrees")
        return {"geometry":k[3],"blocks":n,"tail_count":num,"orbit_n":den,
                "orbit_tail_if_sharp_null_true":raw_rank,"a_prereq_ephemeris":ephem,
                "b_start":float(k[8]),"b_end":float(k[9]),"provenance":meta,
                "null_membership":"NOT_ESTABLISHED","operational_fap":"UNAVAILABLE"}
    fits={}
    for row in a["rows"]:
        rec=target(row["tic"],row["B"],row["ephem"],row["a_end"]) if row["ephem"] else {
                "geometry":"NO_DISCOVERY_LOCK","null_membership":"NOT_ESTABLISHED","operational_fap":"UNAVAILABLE"}
        fits[str(row["tic"])]=rec
        print("TARGET",row["tic"],row["A"],row["B"],rec,flush=True)
    pos={}
    for s in WASP_SECTORS:
        try:pos[str(s)]=target(WASP,s,WASP_EPHEM)
        except KeyError:
            pos[str(s)]={"geometry":"OFFICIAL_PRODUCT_MISSING"}
        print("POSITIVE",s,pos[str(s)],flush=True)
    pos_vals=[p for p in pos.values() if p.get("geometry")=="STRUCTURALLY_ELIGIBLE"]
    cross=None
    if len(pos_vals)==2:
        if pos_vals[0]["b_end"]>=pos_vals[1]["b_start"]:raise ValueError("positive sectors not disjoint")
        z=[p["orbit_tail_if_sharp_null_true"] for p in pos_vals]
        cross={"and_max":merge_and(z),"or_bonferroni":merge_or(z),"scope":"engineering only; no assumed independent sectors"}
        print("DEPENDENCE_SAFE",cross,flush=True)
    # Strict operational gating: no signed-orbit membership or valid confidence set established for any real TIC.
    family={i:1.0 for i in fits}
    return dict(targets=fits,positive_control=pos,positive_merge_diagnostics=cross,
                operational_family_p=family,holm_at_one_percent=holm(family),operational_fap="UNAVAILABLE")
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out",type=Path)
    parser.add_argument("--kotlinc",default="kotlinc")
    arg=parser.parse_args()
    out=arg.out.resolve()
    (out/"indexes").mkdir(parents=True,exist_ok=True)
    (out/"fits").mkdir(exist_ok=True)
    source=engine_slice(ENGINE.read_text())+(Path(__file__).parent/"FapSelectiveOrbit.kt.in").read_text()
    with TemporaryDirectory() as td:
        src=Path(td)/"Orbit.kt"
        jar=Path(td)/"orbit.jar"
        src.write_text(source)
        subprocess.run([arg.kotlinc,str(src),"-include-runtime","-d",str(jar)],check=True)
        proof=run(jar,["test"])
        (out/"exact-orbit-check.tsv").write_text(proof)
        print(proof.strip(),flush=True)
        before(out,jar)
        r=after(out,jar)
        r.update(engine_sha256=sha(ENGINE),compiled_slice_sha256=hashlib.sha256(source.encode()).hexdigest(),
                 a_lock_sha256=sha(out/"A-lock.json"))
        write(out/"summary.json",r)
if __name__=="__main__":main()
