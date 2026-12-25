#!/usr/bin/env python3
"""V5B: exact source geometry/catalog identity only, not physical photometry."""
import argparse,collections,concurrent.futures,contextlib,hashlib,io,json,math,os,re,subprocess,sys,tempfile,warnings
from pathlib import Path
import numpy as np
from astropy.io import fits
from astropy.time import Time
from astropy.wcs import WCS
from astropy.utils import iers
iers.conf.auto_download=False
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"fits-cfitsio-parity-v1"))
import parity_gate as parity
sys.path.insert(0,str(BASE.parent/"fits-integrity-v1"))
import integrity_gate as raw
sys.path.insert(0,str(BASE.parent/"fpp-v5a"))
import source_gate_v5a as v5
MIB=1048576
CODES=("TRANSPORT","TRANSFER_IDENTITY","RAW_STRUCTURE","FITS_IDENTITY","CFITSIO_STRUCTURE","ASTROPY_STRUCTURE","SOURCE_MUTATED",
       "DECLARED_INTEGRITY","UNUSED_AUXILIARY_SCOPE","APERTURE_WCS","TIME","RELEASE_LINEAGE","CATALOG_IDENTITY","CATALOG_SCHEMA","LOCAL_FAIL")
EXTRA=("core_hdu_full_checksum_verified","core_missing_datasum","documented_auxiliary_identity","auxiliary_checksum_missing",
       "auxiliary_empty","auxiliary_nonempty_unused","auxiliary_correction_values_not_interpreted",
       "geometry_input_scope_admitted","valid_aperture_wcs","valid_declared_time_reference_and_range","valid_release_lineage",
       "explicit_gaia_identity","valid_catalog_completeness_within_cone","gaia_catalog_rows",
       "valid_pm_covariance_rows","unresolved_pm_covariance_rows","completed_scope")
COUNT_KEYS=tuple(dict.fromkeys(parity.COUNT_KEYS+CODES+EXTRA))
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL";super().__init__(self.code)
def need(x,code):
    if not bool(x):raise Gate(code)
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def integrity_scope(path,r,c):
    # Reuse exact independently verified original raw+CFITSIO mechanism.
    parity.classify(path,r,c)
    need(c["target_receipt_complete"]==1 and c["target_all_present_cards_verified"]==1 and
         c["target_mechanism_evidence_complete"]==1 and c["cfitsio_offsets_agree"]==1 and
         c["astropy_offsets_agree"]==1,"DECLARED_INTEGRITY")
    rows=raw.raw_scan(path,r)
    need([z["typ"] for z in rows]==["PRIMARY","PIXELS","APERTURE","OTHER"],"UNUSED_AUXILIARY_SCOPE")
    need(c["raw_hdus_checked"]==4,"DECLARED_INTEGRITY")
    for h,z in zip(("PRIMARY","PIXELS","APERTURE"),rows[:3]):
        need(z["raw_checksum"]=="PASS" and c[f"{h}_CFITSIO_CHECKSUM_PASS"]==1 and
             c[f"{h}_CFITSIO_RAW_SUM_EXACT_PARITY"]==1,"DECLARED_INTEGRITY")
        c["core_hdu_full_checksum_verified"]+=1
        if z["raw_datasum"]=="MISSING":c["core_missing_datasum"]+=1
    # Fourth expected auxiliary has no declared checksum in these exact frozen
    # original bytes. It is not checksum-certified and never used for photometry.
    need(rows[3]["raw_checksum"]=="MISSING" and c["OTHER_CFITSIO_CHECKSUM_MISSING"]==1 and
         c["OTHER_CFITSIO_RAW_SUM_EXACT_PARITY"]==1,"UNUSED_AUXILIARY_SCOPE")
    c["auxiliary_checksum_missing"]+=1
    return rows
def auxiliary_header(hd,rows,r,c):
    # Table11 of official TESS SPOC ICD Rev F. Only inspect metadata/structure
    # of this auxiliary; no data value access, correction, light curve, or centroid.
    need(len(hd)==4 and [str(h.name).strip().upper() for h in hd]==
         ["PRIMARY","PIXELS","APERTURE","TARGET COSMIC RAY"],"UNUSED_AUXILIARY_SCOPE")
    h0=hd[0].header
    for h in hd:
        z=h.header
        for key in ("TICID","SECTOR","CAMERA","CCD"):
            if key in z and key in h0:need(int(z[key])==int(h0[key]),"FITS_IDENTITY")
        if "SIMDATA" in z:need(z["SIMDATA"] is False,"FITS_IDENTITY")
    a=hd[3].header
    need(a.get("XTENSION","").strip().upper()=="BINTABLE" and int(a["BITPIX"])==8 and
         int(a["NAXIS"])==2 and int(a["NAXIS1"])==12 and int(a["PCOUNT"])==0 and
         int(a["GCOUNT"])==1 and int(a["TFIELDS"])==4,"UNUSED_AUXILIARY_SCOPE")
    expected=(("CADENCENO","J"),("RAWX","I"),("RAWY","I"),("COSMIC_RAY","E"))
    for i,(name,form) in enumerate(expected,1):
        need(str(a[f"TTYPE{i}"]).strip().upper()==name and
             str(a[f"TFORM{i}"]).strip().upper() in (form,"1"+form),"UNUSED_AUXILIARY_SCOPE")
    n=int(a["NAXIS2"])
    need(n>=0 and raw.padded(12*n)==rows[3]["span"] and "CHECKSUM" not in a,"UNUSED_AUXILIARY_SCOPE")
    # Explicit conflict check if primary cosmic-ray mitigation flag is declared;
    # if missing, no assertion about mitigation itself follows.
    if n>0 and "CRSPOC" in h0:need(h0["CRSPOC"] is True,"UNUSED_AUXILIARY_SCOPE")
    c["documented_auxiliary_identity"]+=1
    c["auxiliary_empty" if n==0 else "auxiliary_nonempty_unused"]+=1
    c["auxiliary_correction_values_not_interpreted"]+=1
def geometry(path,r,c):
    rows=integrity_scope(path,r,c)
    # Scope is exact primary/PIXELS/APERTURE metadata including TIME only.
    # Do NOT re-call the known Astropy incomplete-DATASUM CHECKSUM verifier.
    try:
        with fits.open(path,memmap=True,mode="readonly",checksum=False) as hd:
            hd.verify("exception")
            h0=hd[0].header
            need(h0.get("SIMPLE") is True and int(h0["TICID"])==r["tic"] and
                 int(h0["SECTOR"])==r["sector"] and str(h0.get("TELESCOP","")).strip().upper()=="TESS","FITS_IDENTITY")
            auxiliary_header(hd,rows,r,c)
            p=hd["PIXELS"].header
            a=hd["APERTURE"]
            need(np.issubdtype(a.data.dtype,np.integer) and int(a.header.get("NPIXMISS",-1))==0,"APERTURE_WCS")
            yy,xx=np.nonzero(a.data & 2)
            pix=np.column_stack([xx,yy])
            need(len(pix)>0,"APERTURE_WCS")
            ph=WCS(a.header,key="P"); sky=WCS(a.header).celestial
            det=ph.all_pix2world(pix,0)
            need(v5.ap_digest(det)==r["aperture_sha256"],"APERTURE_WCS")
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
            need(path.stat().st_size==r['bytes'] and sha(path)==r['sha256'],"SOURCE_MUTATED")
            c["geometry_input_scope_admitted"]+=1
            return epochs

    except Gate:raise
    except Exception:raise Gate("FITS_IDENTITY") from None
def run_case(r,d,c):
    c["attempted_targets"]=1
    try:
        f=d/"tpf.fits";raw.get(r,f,c);epochs=geometry(f,r,c)
        # One TPF transfer only. Delete immediately after geometry; no photometry.
        f.unlink()
        meta=d/"metadata.json"
        v5.get(f'https://exofop.ipac.caltech.edu/tess/target.php?id={r["tic"]}&json=',meta,2*MIB,30,c)
        i=v5.exofop_id(meta,r);c["explicit_gaia_identity"]+=1
        meta.unlink()
        w="1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',"+r["ra"]+","+r["dec"]+",0.05625))"
        q0="SELECT COUNT(*) AS n FROM gaiadr3.gaia_source WHERE "+w
        q1="SELECT "+v5.COLUMNS+" FROM gaiadr3.gaia_source WHERE "+w+" ORDER BY source_id ASC"
        p0=d/"count.xml";p1=d/"field.xml"
        for p,q in ((p0,q0),(p1,q1)):
            v5.get(v5.TAP,p,4*MIB,45,c,{"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","QUERY":q})
        n=v5.roster_gate(v5.vo(p0),data:=v5.vo(p1),i)
        c["valid_catalog_completeness_within_cone"]+=1;c["gaia_catalog_rows"]+=n
        for row in data:c["valid_pm_covariance_rows" if v5.covariance(row,epochs) else "unresolved_pm_covariance_rows"]+=1
        need(c["official_requests"]==4,"LOCAL_FAIL");c["completed_scope"]+=1
    except (Gate,raw.Gate,parity.Gate,v5.Gate) as e:c[e.code]+=1
    except Exception:c["LOCAL_FAIL"]+=1
def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-V5B.json"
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
    v.update(scope="SOURCE_GEOMETRY_AND_HISTORICAL_CONE_ONLY",
             receipt_status=("PARTIAL_LOWER_BOUNDS_OR_UNKNOWN" if partial else "TERMINAL_ATTEMPT_RECEIPTS"),
             scientific_admission="NO_PHYSICAL_PHOTOMETRIC_OR_FPP_ADMISSION",
             auxiliary_checksum_status="MISSING_NOT_VERIFIED_IF_ADMITTED",
             physical_completeness="UNAVAILABLE",calibrated_FPP="UNAVAILABLE",calibrated_NFPP="UNAVAILABLE",calibrated_FAP="UNAVAILABLE")
    return v
def run_live(rows,stats):
    live_guard();need(len(rows)==len(stats)==2,"LOCAL_FAIL");os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="sintesys-v5b-",dir=os.environ["RUNNER_TEMP"]) as td:
        def one(pair):
            r,c=pair
            with tempfile.TemporaryDirectory(dir=td) as s:run_case(r,Path(s),c)
        with concurrent.futures.ThreadPoolExecutor(2) as ex:list(ex.map(one,zip(rows,stats)))
    v=aggregate(stats,True)
    return v,0 if v["receipt_status"]=="TERMINAL_ATTEMPT_RECEIPTS" and v["completed_scope"]==2 else 1
def main():
    a=argparse.ArgumentParser();a.add_argument("--live",action="store_true");args=a.parse_args()
    if not args.live:raise Gate("LOCAL_FAIL")
    stats=[collections.Counter(),collections.Counter()];code=1
    with warnings.catch_warnings(record=True),contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
        try:v,code=run_live(v5.validate_manifest(json.loads((BASE/"manifest.json").read_text())),stats)
        except Exception:v=aggregate(stats,False,True)
    print(json.dumps(v,sort_keys=True));return code
if __name__=="__main__":sys.exit(main())
