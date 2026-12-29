#!/usr/bin/env python3
"""One bounded exact-byte diagnostic of original V5B TIME predicates."""
import argparse,ast,collections,concurrent.futures,contextlib,copy,hashlib,inspect,io,json,os,re,subprocess,sys,tempfile,warnings
from pathlib import Path
from astropy.io import fits
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"fpp-v5b"))
import source_gate_v5b as actual
sys.path.insert(0,str(BASE.parent/"fits-integrity-v1"))
import integrity_gate as raw
V5B_SOURCE_SHA="e193c2fb2abfe1b2d19fc1d2205c23f6620cfee17fd5d3eb001b3d49320e41c3"
PREDICATES=("TIME_DECLARED_REFERENCE_FAIL","TIME_DECLARED_INTERVAL_FAIL","TIME_NO_FINITE_CADENCE",
            "TIME_LOWER_BOUND_FAIL","TIME_UPPER_BOUND_FAIL","TIME_TCB_EPOCH_FAIL","TIME_PASS")
EXCEPTIONS=("TIME_REFERENCE_EXCEPTION","TIME_INTERVAL_EXCEPTION","TIME_COLUMN_EXCEPTION","TIME_TCB_EXCEPTION")
CODES=("TRANSPORT","TRANSFER_IDENTITY","RAW_STRUCTURE","FITS_IDENTITY","DECLARED_INTEGRITY","SOURCE_MUTATED","LOCAL_FAIL")
COUNT_KEYS=("attempted_targets","official_requests","exact_tpf","raw_exact_layout","core_hdu_full_checksum_verified",
            "time_receipt_complete")+CODES+PREDICATES+EXCEPTIONS
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES+PREDICATES+EXCEPTIONS else "LOCAL_FAIL";super().__init__(self.code)
def need(x,code):
    if not bool(x):raise Gate(code)
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def extract():
    # Exact immutable source identity independently bound in SHA256SUMS.
    need(sha(Path(actual.__file__))==V5B_SOURCE_SHA,"LOCAL_FAIL")
    tree=ast.parse(inspect.getsource(actual.geometry))
    fn=tree.body[0];need(isinstance(fn,ast.FunctionDef) and fn.name=="geometry","LOCAL_FAIL")
    selected=[]
    for node in ast.walk(fn):
        if not isinstance(node,ast.With):continue
        markers=[ast.unparse(s) for s in node.body]
        a="c['valid_aperture_wcs'] += 1";b="c['valid_declared_time_reference_and_range'] += 1"
        if a in markers and b in markers:selected.append(node.body[markers.index(a)+1:markers.index(b)])
    need(len(selected)==1 and len(selected[0])==9,"LOCAL_FAIL")
    s=copy.deepcopy(selected[0])
    def oldcall(i):
        st=s[i]
        need(isinstance(st,ast.Expr) and isinstance(st.value,ast.Call),"LOCAL_FAIL")
        q=st.value
        need(isinstance(q.func,ast.Name) and q.func.id=="need" and len(q.args)==2 and not q.keywords and
             isinstance(q.args[1],ast.Constant) and q.args[1].value=="TIME","LOCAL_FAIL")
        return q
    a,b,c,d=[oldcall(i) for i in (0,2,6,8)]
    need(isinstance(c.args[0],ast.BoolOp) and isinstance(c.args[0].op,ast.And) and len(c.args[0].values)==3,"LOCAL_FAIL")
    # Change only error labels; same original AST operands and short-circuit order.
    a.args[1]=ast.Constant("TIME_DECLARED_REFERENCE_FAIL")
    b.args[1]=ast.Constant("TIME_DECLARED_INTERVAL_FAIL")
    d.args[1]=ast.Constant("TIME_TCB_EPOCH_FAIL")
    split=[ast.Expr(value=ast.Call(func=ast.Name(id="need",ctx=ast.Load()),
              args=[x,ast.Constant(label)],keywords=[])) for x,label in zip(c.args[0].values,
                  ("TIME_NO_FINITE_CADENCE","TIME_LOWER_BOUND_FAIL","TIME_UPPER_BOUND_FAIL"))]
    groups=(("TIME_REFERENCE_EXCEPTION",[s[0]]),
            ("TIME_INTERVAL_EXCEPTION",s[1:3]),
            ("TIME_COLUMN_EXCEPTION",s[3:6]+split),
            ("TIME_TCB_EXCEPTION",s[7:9]))
    return [(label,compile(ast.fix_missing_locations(ast.Module(body=body,type_ignores=[])),"<pinned-v5b-time>","exec"))
            for label,body in groups]
def diagnose(p,hd):
    env={"p":p,"hd":hd,"np":actual.np,"math":actual.math,"Time":actual.Time,"need":need}
    for fail,code in extract():
        try:exec(code,env)
        except Gate as e:
            need(e.code in PREDICATES,"LOCAL_FAIL")
            return e.code
        except Exception:return fail
    return "TIME_PASS"
def one(path,r,c):
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"TRANSFER_IDENTITY")
    c["exact_tpf"]+=1
    rows=raw.raw_scan(path,r);c["raw_exact_layout"]+=1
    need([z["typ"] for z in rows]==["PRIMARY","PIXELS","APERTURE","OTHER"],"RAW_STRUCTURE")
    for x in rows[:3]:
        need(x["raw_checksum"]=="PASS","DECLARED_INTEGRITY")
        c["core_hdu_full_checksum_verified"]+=1
    # Prior independent CFITSIO exact parity binds same immutable whole-file bytes;
    # no new CFITSIO/geometry/catalog calculation. Original V5B time context only.
    with fits.open(path,memmap=True,mode="readonly",checksum=False) as hd:
        hd.verify("exception")
        need([str(h.name).strip().upper() for h in hd]==["PRIMARY","PIXELS","APERTURE","TARGET COSMIC RAY"],"FITS_IDENTITY")
        p=hd["PIXELS"].header
        outcome=diagnose(p,hd)
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"SOURCE_MUTATED")
    c[outcome]+=1;c["time_receipt_complete"]+=1
def run_case(r,d,c):
    c["attempted_targets"]=1
    try:
        f=d/"tpf.fits";raw.get(r,f,c);one(f,r,c)
    except (Gate,raw.Gate) as e:c[e.code]+=1
    except Exception:c["LOCAL_FAIL"]+=1
def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-TIME.json"
    need(t.is_file() and not t.is_symlink(),"LOCAL_FAIL")
    z=json.loads(t.read_text())
    need(set(z)=={"synthetic_sha","synthetic_run_id","synthetic_workflow_id","manifest_sha256"},"LOCAL_FAIL")
    p=z["synthetic_sha"]; h=os.environ["GITHUB_SHA"]
    need(re.fullmatch(r"[a-f0-9]{40}",p) and re.fullmatch(r"[a-f0-9]{40}",h) and p!=h and
         type(z["synthetic_run_id"]) is int and z["synthetic_run_id"]>0 and
         type(z["synthetic_workflow_id"]) is int and z["synthetic_workflow_id"]>0 and
         z["manifest_sha256"]==sha(BASE/"SHA256SUMS.txt"),"LOCAL_FAIL")
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    trigger=str(t.relative_to(BASE.parents[2]))
    need(event["before"]==p and event["after"]==h and event["ref"]==os.environ["GITHUB_REF"] and
         not event.get("forced",True) and len(event["commits"])==1,"LOCAL_FAIL")
    commit=event["commits"][0]
    # GitHub Actions push event commit objects omit added/removed/modified.
    # Require the immutable single-commit identity, actual sole parent and actual
    # delta; never trust an unavailable file-list field or reconstructed payload.
    need(commit["id"]==h,"LOCAL_FAIL")
    head=subprocess.run(["git","rev-parse","HEAD"],cwd=BASE,capture_output=True,timeout=10)
    need(head.returncode==0 and head.stdout.decode().strip()==h,"LOCAL_FAIL")
    obj=subprocess.run(["git","cat-file","-p",h],cwd=BASE,capture_output=True,timeout=10)
    need(obj.returncode==0,"LOCAL_FAIL")
    headers=obj.stdout.split(b"\n\n",1)[0]
    parents=[line[7:] for line in headers.splitlines() if line.startswith(b"parent ")]
    need(parents==[p.encode("ascii")],"LOCAL_FAIL")
    proc=subprocess.run(["git","diff","--name-status","--no-renames",p,h,"--"],cwd=BASE,capture_output=True,timeout=10)
    need(proc.returncode==0 and proc.stdout.decode().splitlines()==["A\t"+trigger],"LOCAL_FAIL")
    return z





def aggregate(stats,terminal,unexpected=False):
    partial=not terminal or any(c["LOCAL_FAIL"] for c in stats)
    v={k:(sum(c[k] for c in stats) if not partial or any(k in c for c in stats) else None) for k in COUNT_KEYS}
    if unexpected:v["LOCAL_FAIL"]=(v["LOCAL_FAIL"] or 0)+1
    v.update(scope="EXACT_V5B_TIME_PREDICATE_DIAGNOSTIC_ONLY",
             receipt_status=("PARTIAL_LOWER_BOUNDS_OR_UNKNOWN" if partial else "TERMINAL_ATTEMPT_RECEIPTS"),
             scientific_admission="UNCHANGED_NO_PHYSICAL_ADMISSION",
             physical_completeness="UNAVAILABLE",calibrated_FPP="UNAVAILABLE",calibrated_NFPP="UNAVAILABLE",calibrated_FAP="UNAVAILABLE")
    return v
def run_live(rows,stats):
    live_guard();need(len(rows)==len(stats)==2,"LOCAL_FAIL");extract();os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="sintesys-time-",dir=os.environ["RUNNER_TEMP"]) as td:
        def one_case(pair):
            r,c=pair
            with tempfile.TemporaryDirectory(dir=td) as s:run_case(r,Path(s),c)
        with concurrent.futures.ThreadPoolExecutor(2) as ex:list(ex.map(one_case,zip(rows,stats)))
    v=aggregate(stats,True)
    return v,0 if v["receipt_status"]=="TERMINAL_ATTEMPT_RECEIPTS" and v["time_receipt_complete"]==2 else 1
def main():
    a=argparse.ArgumentParser();a.add_argument("--live",action="store_true");args=a.parse_args()
    if not args.live:raise Gate("LOCAL_FAIL")
    stats=[collections.Counter(),collections.Counter()];code=1
    with warnings.catch_warnings(record=True),contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
        try:v,code=run_live(raw.validate_manifest(json.loads((BASE/"manifest.json").read_text())),stats)
        except Exception:v=aggregate(stats,False,True)
    print(json.dumps(v,sort_keys=True));return code
if __name__=="__main__":sys.exit(main())
