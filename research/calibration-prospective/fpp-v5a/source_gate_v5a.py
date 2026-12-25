#!/usr/bin/env python3
"""V5A source-identity technical gate; no scientific inference/probability."""
import argparse, collections, concurrent.futures, contextlib, hashlib, io, json
import math, os, re, subprocess, sys, tempfile, warnings, xml.etree.ElementTree as ET
from pathlib import Path
import numpy as np
from astropy.io import fits
from astropy.io.votable import parse
from astropy.time import Time
from astropy.utils import iers
iers.conf.auto_download = False
from astropy.wcs import WCS

BASE = Path(__file__).resolve().parent
MIB = 1048576
COUNT_KEYS = (
    "attempted_targets", "official_requests", "exact_tpf", "valid_declared_hdus",
    "declared_hdu_checksums", "missing_hdu_checksums", "valid_aperture_wcs",
    "valid_declared_time_reference_and_range", "valid_release_lineage", "explicit_gaia_identity",
    "valid_catalog_completeness_within_cone", "gaia_catalog_rows",
    "valid_pm_covariance_rows", "unresolved_pm_covariance_rows", "completed_scope",
    "TRANSPORT", "TRANSFER_IDENTITY", "FITS_IDENTITY", "APERTURE_WCS", "TIME",
    "RELEASE_LINEAGE", "CATALOG_IDENTITY", "CATALOG_SCHEMA", "LOCAL_FAIL"
)
COLUMNS = (
    "source_id,ra,dec,ref_epoch,pmra,pmdec,parallax,radial_velocity,"
    "ra_error,dec_error,pmra_error,pmdec_error,parallax_error,radial_velocity_error,"
    "ra_dec_corr,ra_parallax_corr,ra_pmra_corr,ra_pmdec_corr,"
    "dec_parallax_corr,dec_pmra_corr,dec_pmdec_corr,parallax_pmra_corr,"
    "parallax_pmdec_corr,pmra_pmdec_corr,phot_g_mean_flux,phot_g_mean_flux_error,"
    "phot_bp_mean_flux,phot_bp_mean_flux_error,phot_rp_mean_flux,phot_rp_mean_flux_error,"
    "phot_g_mean_mag,phot_bp_mean_mag,phot_rp_mean_mag,astrometric_params_solved,"
    "duplicated_source,ruwe,phot_bp_rp_excess_factor"
)
TAP = "https://gea.esac.esa.int/tap-server/tap/sync"
CORRS = ((0,1,"ra_dec_corr"), (0,2,"ra_pmra_corr"), (0,3,"ra_pmdec_corr"),
         (1,2,"dec_pmra_corr"), (1,3,"dec_pmdec_corr"), (2,3,"pmra_pmdec_corr"))

class Gate(Exception):
    def __init__(self, code):
        if code not in COUNT_KEYS: code = "LOCAL_FAIL"
        self.code = code
        super().__init__(code)

def need(x, code):
    if not bool(x): raise Gate(code)

def sha(p):
    with p.open("rb") as f: return hashlib.file_digest(f, "sha256").hexdigest()

def validate_manifest(rows):
    need(len(rows) == 2, "LOCAL_FAIL")
    expected = {(219338557,1),(21744120,25)}
    need({(r["tic"],r["sector"]) for r in rows} == expected,"LOCAL_FAIL")
    for r in rows:
        t = f'{r["tic"]:016d}'
        s = f's{r["sector"]:04d}'
        expected_url = "https://archive.stsci.edu/missions/tess/tid/"+s+"/"+"/".join(t[i:i+4] for i in range(0,16,4))+"/"+r["filename"]
        need(r["url"] == expected_url and re.fullmatch(r"tess\d{13}-s\d{4}-\d{16}-\d{4}-s_tp\.fits",r["filename"]) and 0<r["bytes"]<=64*MIB and re.fullmatch("[a-f0-9]{64}",r["sha256"]) and re.fullmatch("[a-f0-9]{64}",r["aperture_sha256"]),"LOCAL_FAIL")
        need(r["filename"].split("-")[1:3] == [s,t],"LOCAL_FAIL")
        need(re.fullmatch(r"-?\d+(?:\.\d+)?",r["ra"]) and re.fullmatch(r"-?\d+(?:\.\d+)?",r["dec"]),"LOCAL_FAIL")
        need(0<=float(r["ra"])<360 and -90<=float(r["dec"])<=90,"LOCAL_FAIL")
    return rows

def get(url, path, limit, seconds, c, params=None):
    need(c["official_requests"] <4,"LOCAL_FAIL")
    c["official_requests"] +=1
    cmd=["curl","-q","--proto","=https","--fail","--silent","--connect-timeout","12",
         "--max-time",str(seconds),"--max-filesize",str(limit),"--retry","0",
         "--max-redirs","0","--output",str(path),"--write-out","%{http_code}"]
    if params:
        cmd+=["-G"]+[v for k,x in params.items() for v in ("--data-urlencode",k+"="+str(x))]
    try:
        x=subprocess.run(cmd+[url],capture_output=True,timeout=seconds+3)
        need(x.returncode==0 and x.stdout==b"200" and path.is_file() and 0<path.stat().st_size<=limit,"TRANSPORT")
    except (subprocess.TimeoutExpired,OSError): raise Gate("TRANSPORT") from None

def ap_digest(det):
    m=np.asarray(det,dtype=float)
    need(m.ndim==2 and m.shape[1]==2 and len(m)>0 and np.isfinite(m).all(),"APERTURE_WCS")
    # numerical rounding tolerance only, not scientific positional tolerance
    tol=128*np.finfo(float).eps*max(1.0,float(np.abs(m).max()))
    need(np.max(np.abs(m-np.rint(m)))<=tol,"APERTURE_WCS")
    xy=[tuple(map(int,x)) for x in np.rint(m)]
    need(len(set(xy))==len(xy),"APERTURE_WCS")
    return hashlib.sha256("".join(f"{x}\t{y}\n" for x,y in sorted(xy)).encode()).hexdigest()

def tpf_gate(path,r,c):
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"TRANSFER_IDENTITY")
    c["exact_tpf"]+=1
    try:
        with fits.open(path,memmap=True) as hd:
            hd.verify("exception")
            h0=hd[0].header
            need(h0.get("SIMPLE") is True and int(h0["TICID"])==r["tic"] and
                 int(h0["SECTOR"])==r["sector"] and str(h0.get("TELESCOP","")).strip().upper()=="TESS","FITS_IDENTITY")
            for h in hd:
                if "CHECKSUM" in h.header:
                    c["declared_hdu_checksums"]+=1
                    need(h.verify_checksum()==1,"FITS_IDENTITY")
                    c["valid_declared_hdus"]+=1
                else:
                    c["missing_hdu_checksums"]+=1
                if "DATASUM" in h.header: need(h.verify_datasum()==1,"FITS_IDENTITY")
            p=hd["PIXELS"].header
            a=hd["APERTURE"]
            need(np.issubdtype(a.data.dtype,np.integer) and int(a.header.get("NPIXMISS",-1))==0,"APERTURE_WCS")
            yy,xx=np.nonzero(a.data & 2)
            pix=np.column_stack([xx,yy])
            need(len(pix)>0,"APERTURE_WCS")
            ph=WCS(a.header,key="P"); sky=WCS(a.header).celestial
            det=ph.all_pix2world(pix,0)
            need(ap_digest(det)==r["aperture_sha256"],"APERTURE_WCS")
            world=sky.all_pix2world(pix,0)
            back=sky.all_world2pix(world,0)
            need(np.isfinite(world).all() and np.isfinite(back).all() and np.max(np.abs(back-pix))<=1e-6,"APERTURE_WCS")
            c["valid_aperture_wcs"]+=1
            need(str(p["TIMESYS"]).strip().upper()=="TDB" and int(p["BJDREFI"])==2457000 and float(p["BJDREFF"])==0,"TIME")
            start,stop=float(p["TSTART"]),float(p["TSTOP"])
            need(math.isfinite(start) and math.isfinite(stop) and start<stop,"TIME")
            times=np.asarray(hd["PIXELS"].data["TIME"],dtype=float)
            times=times[np.isfinite(times)]
            tol=128*np.finfo(float).eps*max(1.0,abs(start),abs(stop))
            need(len(times)>0 and start-tol<=times.min() and times.max()<=stop+tol,"TIME")
            epochs=Time(2457000+np.array([start,(start+stop)/2,stop]),format="jd",scale="tdb").tcb.jyear
            need(np.isfinite(epochs).all() and epochs[0]<epochs[2],"TIME")
            c["valid_declared_time_reference_and_range"]+=1
            # Must be available for later calibrated PRF data lineage; no model selected here.
            need(1<=int(h0.get("CAMERA",0))<=4 and 1<=int(h0.get("CCD",0))<=4 and
                 "DATA_REL" in h0 and bool(str(h0.get("PROCVER","")).strip()),"RELEASE_LINEAGE")
            c["valid_release_lineage"]+=1
            return epochs
    except Gate: raise
    except Exception: raise Gate("FITS_IDENTITY") from None

def exofop_id(path,r):
    try:
        d=json.loads(path.read_text())
        need(int(d["basic_info"]["tic_id"])==r["tic"],"CATALOG_IDENTITY")
        ids=set(re.findall(r"(?<![A-Za-z0-9])Gaia DR3 ([0-9]+)",d["basic_info"]["star_names"]))
        need(len(ids)==1,"CATALOG_IDENTITY")
        i=int(ids.pop())
        need(0<i<2**63 and (r["gaia_dr3_expected"] is None or i==r["gaia_dr3_expected"]),"CATALOG_IDENTITY")
        return i
    except Gate: raise
    except Exception: raise Gate("CATALOG_IDENTITY") from None

def vo(path):
    try:
        root=ET.parse(path).getroot()
        statuses=[x.attrib.get("value","").upper() for x in root.iter()
                  if x.tag.rsplit("}",1)[-1]=="INFO" and x.attrib.get("name","").upper()=="QUERY_STATUS"]
        need(bool(statuses) and all(s=="OK" for s in statuses),"CATALOG_SCHEMA")
        tables=list(parse(path,verify="exception").iter_tables())
        need(len(tables)==1,"CATALOG_SCHEMA")
        return tables[0].to_table(use_names_over_ids=True)
    except Gate: raise
    except Exception: raise Gate("CATALOG_SCHEMA") from None

def roster_gate(count,data,target):
    try:
        need(len(count)==1 and "n" in count.colnames,"CATALOG_SCHEMA")
        need(all(k in data.colnames for k in COLUMNS.split(",")),"CATALOG_SCHEMA")
        n=count["n"][0]
        need(not np.ma.is_masked(n) and isinstance(n,(int,np.integer)) and int(n)>0 and len(data)==int(n),"CATALOG_SCHEMA")
        s=data["source_id"]
        need(s.dtype.kind in "iu" and not np.ma.getmaskarray(s).any(),"CATALOG_SCHEMA")
        ids=list(map(int,s))
        need(ids==sorted(set(ids)) and all(0<i<2**63 for i in ids),"CATALOG_SCHEMA")
        need(target in ids,"CATALOG_IDENTITY")
        return len(ids)
    except Gate: raise
    except Exception: raise Gate("CATALOG_SCHEMA") from None

def finite(row,key):
    x=row[key]
    if np.ma.is_masked(x): raise ValueError
    v=float(x)
    if not math.isfinite(v): raise ValueError
    return v

def covariance(row,epochs):
    # First-order tangent-plane position and proper-motion block, *not*
    # parallax/observer-perspective correction or a physical source veto.
    try:
        vals=[finite(row,k) for k in ("ra","dec","pmra","pmdec","ref_epoch")]
        ra,dec,ma,md,ref=vals
        if not (0<=ra<360 and -90<dec<90):return False
        err=np.array([finite(row,k) for k in ("ra_error","dec_error","pmra_error","pmdec_error")])
        if np.any(err<=0):return False
        C=np.diag(err**2)
        for i,j,k in CORRS:
            v=finite(row,k)
            if not -1<=v<=1:return False
            C[i,j]=C[j,i]=v*err[i]*err[j]
        tol=128*np.finfo(float).eps*max(1.0,float(np.linalg.norm(C,2)))
        if np.min(np.linalg.eigvalsh(C)) < -tol:return False
        cos=math.cos(math.radians(dec))
        if abs(cos)<=128*np.finfo(float).eps:return False
        for t in epochs:
            dt=float(t)-ref
            A=np.column_stack([np.eye(2),dt*np.eye(2)])
            Cxy=A@C@A.T
            ra1=(ra+ma*dt/(3600000*cos))%360; dec1=dec+md*dt/3600000
            if not (math.isfinite(ra1) and -90<=dec1<=90 and np.isfinite(Cxy).all()):
                return False
            if np.min(np.linalg.eigvalsh(Cxy)) < -128*np.finfo(float).eps*max(1.0,float(np.linalg.norm(Cxy,2))):
                return False
        return True
    except (ValueError,TypeError,KeyError,OverflowError,np.linalg.LinAlgError):return False

def run_case(r,d,c):
    c["attempted_targets"]=1
    try:
        f=d/"tpf.fits"; get(r["url"],f,64*MIB,60,c)
        epochs=tpf_gate(f,r,c)
        f.unlink() # no further use of photon data; reduce scratch
        meta=d/"metadata.json"
        get(f'https://exofop.ipac.caltech.edu/tess/target.php?id={r["tic"]}&json=',meta,2*MIB,30,c)
        i=exofop_id(meta,r);c["explicit_gaia_identity"]+=1
        meta.unlink()
        w="1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',"+r["ra"]+","+r["dec"]+",0.05625))"
        q0="SELECT COUNT(*) AS n FROM gaiadr3.gaia_source WHERE "+w
        q1="SELECT "+COLUMNS+" FROM gaiadr3.gaia_source WHERE "+w+" ORDER BY source_id ASC"
        p0=d/"count.xml";p1=d/"field.xml"
        for p,q in ((p0,q0),(p1,q1)):
            get(TAP,p,4*MIB,45,c,{"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","QUERY":q})
        n=roster_gate(vo(p0),data:=vo(p1),i)
        c["valid_catalog_completeness_within_cone"]+=1;c["gaia_catalog_rows"]+=n
        for row in data:
            c["valid_pm_covariance_rows" if covariance(row,epochs) else "unresolved_pm_covariance_rows"]+=1
        need(c["official_requests"]==4,"LOCAL_FAIL")
        c["completed_scope"]+=1
    except Gate as e:c[e.code]+=1
    except Exception:c["LOCAL_FAIL"]+=1
    return c

def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-V2.json"
    need(t.is_file() and not t.is_symlink(),"LOCAL_FAIL")
    z=json.loads(t.read_text())
    need(set(z)=={"synthetic_sha","synthetic_run_id","manifest_sha256"},"LOCAL_FAIL")
    p=z["synthetic_sha"]; h=os.environ["GITHUB_SHA"]
    need(re.fullmatch(r"[a-f0-9]{40}",p) and re.fullmatch(r"[a-f0-9]{40}",h) and p!=h and
         type(z["synthetic_run_id"]) is int and z["synthetic_run_id"]>0 and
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

def aggregate(case_stats,terminal,unexpected=False):
    """Known partial counters are lower bounds; missing counters stay null."""
    # An unexpected failure within a case also invalidates complete receipt semantics.
    partial=not terminal or any(c["LOCAL_FAIL"] for c in case_stats)
    if partial:
        vals={k:(sum(c[k] for c in case_stats) if any(k in c for c in case_stats) else None)
              for k in COUNT_KEYS}
    else:
        vals={k:sum(c[k] for c in case_stats) for k in COUNT_KEYS}
    if unexpected: vals["LOCAL_FAIL"]=(vals["LOCAL_FAIL"] or 0)+1
    vals.update(scope="TECHNICAL_SOURCE_IDENTITY_HISTORICAL_CONE_ONLY_UNVALIDATED",
                receipt_status=("PARTIAL_LOWER_BOUNDS_OR_UNKNOWN" if partial else "TERMINAL_ATTEMPT_RECEIPTS"),
                physical_completeness="UNAVAILABLE", calibrated_FPP="UNAVAILABLE",
                calibrated_NFPP="UNAVAILABLE", calibrated_FAP="UNAVAILABLE")
    return vals

def run_live(rows,case_stats):
    live_guard()
    need(len(rows)==len(case_stats)==2,"LOCAL_FAIL")
    os.umask(0o077)
    temp=os.environ["RUNNER_TEMP"]
    with tempfile.TemporaryDirectory(prefix="sintesys-v5a-",dir=temp) as td:
        def one(pair):
            r,c=pair
            with tempfile.TemporaryDirectory(dir=td) as s:run_case(r,Path(s),c)
        # Keep each counter in main-owned memory while worker tasks execute. Context
        # manager joins all workers before any exception is re-raised to main.
        with concurrent.futures.ThreadPoolExecutor(2) as ex: list(ex.map(one,zip(rows,case_stats)))
    result=aggregate(case_stats,terminal=True)
    return result,0 if result["receipt_status"]=="TERMINAL_ATTEMPT_RECEIPTS" and result["completed_scope"]==2 else 1

def main():
    a=argparse.ArgumentParser()
    a.add_argument("--live",action="store_true")
    args=a.parse_args()
    if not args.live:raise Gate("LOCAL_FAIL") # separate offline test script; no implicit network
    # Public stdout ONLY this final aggregate; warnings/traceback/path/headers never public.
    case_stats=[collections.Counter(),collections.Counter()]
    code=1
    with warnings.catch_warnings(record=True),contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
        try:
            rows=validate_manifest(json.loads((BASE/"manifest.json").read_text()))
            result,code=run_live(rows,case_stats)
        except Exception:
            result=aggregate(case_stats,terminal=False,unexpected=True)
    print(json.dumps(result,sort_keys=True));return code
if __name__=="__main__":sys.exit(main())
