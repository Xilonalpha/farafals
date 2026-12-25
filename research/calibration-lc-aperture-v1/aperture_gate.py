#!/usr/bin/env python3
"""Offline exact LC aperture metadata; no science table or source analysis."""
import hashlib,json,math,re,struct,subprocess,sys
from pathlib import Path
BASE=Path(__file__).resolve().parent
ROOT=BASE.parents[1]
sys.path.insert(0,str(BASE.parent/"calibration-prospective/fits-integrity-v1"))
import integrity_gate as raw
CODES={"LOCAL_FAIL","SOURCE_IDENTITY","DECLARED_INTEGRITY","HEADER_IDENTITY","TIME_DECLARATION","MASK_LAYOUT","MASK_FLAGS","MASK_COUNT","WCS_DECLARATION","SOURCE_MUTATED"}
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL"
        super().__init__(self.code)
def need(x,code):
    if not x: raise Gate(code)
CARDS=set(("EXTNAME XTENSION SIMPLE BITPIX NAXIS NAXIS1 NAXIS2 PCOUNT GCOUNT EXTVER INHERIT SIMDATA TELESCOP INSTRUME OBJECT TICID SECTOR CAMERA CCD DATA_REL PROCVER FILEVER ORIGIN DATE DATE-OBS DATE-END TSTART TSTOP TIMESYS BJDREFI BJDREFF TIMEUNIT TIMEPIXR TIMEDEL RADESYS RA_OBJ DEC_OBJ NPIXSAP NPIXMISS BSCALE BZERO BLANK WCSAXES CTYPE1 CTYPE2 CUNIT1 CUNIT2 CRPIX1 CRPIX2 CRVAL1 CRVAL2 CDELT1 CDELT2 PC1_1 PC1_2 PC2_1 PC2_2 WCSNAMEP WCSAXESP CTYPE1P CTYPE2P CUNIT1P CUNIT2P CRPIX1P CRPIX2P CRVAL1P CRVAL2P CDELT1P CDELT2P").split())
def header(f,entry):
    f.seek(entry["hdr"])
    raw_header=raw.read_exact(f,entry["dat"]-entry["hdr"])
    need(hashlib.sha256(raw_header).hexdigest()==entry["header_sha"],"SOURCE_MUTATED")
    cards={}
    for i in range(0,len(raw_header),80):
        c=raw_header[i:i+80];key=c[:8].decode("ascii").strip()
        if key=="END":break
        if entry["typ"]=="APERTURE":
            # The scoped adapter supports ONLY the declared 2x2 primary PC
            # matrix and diagonal physical reference/step mapping. Reject any
            # competing rotation, matrix or distortion instead of ignoring it.
            competing_matrix=re.fullmatch(r"(?:PC|CD)\d+_\d+[A-Z]?",key) and key not in {"PC1_1","PC1_2","PC2_1","PC2_2"}
            distortion=re.fullmatch(r"(?:A|B|AP|BP)_(?:ORDER|DMAX|\d+_\d+)",key) or re.match(r"^(?:CROTA\d|PV\d|PS\d|CPDIS\d|CQDIS\d|DP\d|DQ\d|D2IM|DET2IM)",key)
            need(not competing_matrix and not distortion and key!="HIERARCH","WCS_DECLARATION")
        if key in CARDS:
            need(key not in cards,"HEADER_IDENTITY")
            cards[key]=raw.value(c)
    return cards
def integer(h,key,code,default=None):
    value=h.get(key)
    if value is None and default is not None:return default
    need(value is not None and re.fullmatch(r"[+-]?[0-9]+",value) is not None,code)
    return int(value)
def number(h,key,code,default=None):
    v=h.get(key)
    if v is None and default is not None:return default
    try: x=float(v.replace("D","E"))
    except (AttributeError,ValueError,TypeError): raise Gate(code) from None
    need(math.isfinite(x),code);return x
def fixed(h,k,v,code):
    need(h.get(k)==v,code)
def declaration(headers,r):
    p,l,a=headers
    for h,name in zip(headers,("PRIMARY","LIGHTCURVE","APERTURE")):
        fixed(h,"EXTNAME",name,"HEADER_IDENTITY")
        fixed(h,"TELESCOP","TESS","HEADER_IDENTITY")
        fixed(h,"INSTRUME","TESS Photometer","HEADER_IDENTITY")
        fixed(h,"SIMDATA","F","HEADER_IDENTITY")
        fixed(h,"OBJECT","TIC "+str(r["tic"]),"HEADER_IDENTITY")
        need(integer(h,"TICID","HEADER_IDENTITY")==r["tic"] and integer(h,"EXTVER","HEADER_IDENTITY")==1,"HEADER_IDENTITY")
        fixed(h,"RADESYS","ICRS","HEADER_IDENTITY")
        need(0<=number(h,"RA_OBJ","HEADER_IDENTITY")<360 and -90<=number(h,"DEC_OBJ","HEADER_IDENTITY")<=90,"HEADER_IDENTITY")
    fixed(l,"INHERIT","T","HEADER_IDENTITY");fixed(a,"INHERIT","T","HEADER_IDENTITY")
    for h in (l,a):
        for key in ("SECTOR","CAMERA","CCD","DATA_REL"):
            if key in h:need(integer(h,key,"HEADER_IDENTITY")==integer(p,key,"HEADER_IDENTITY"),"HEADER_IDENTITY")
        for key in ("PROCVER","FILEVER"):
            if key in h:need(h[key]==p.get(key),"HEADER_IDENTITY")
    fixed(l,"XTENSION","BINTABLE","HEADER_IDENTITY");fixed(a,"XTENSION","IMAGE","MASK_LAYOUT")
    need(integer(p,"SECTOR","HEADER_IDENTITY")==r["sector"] and 1<=integer(p,"CAMERA","HEADER_IDENTITY")<=4 and 1<=integer(p,"CCD","HEADER_IDENTITY")<=4,"HEADER_IDENTITY")
    need(integer(p,"DATA_REL","HEADER_IDENTITY")>0 and all(p.get(k) for k in ("PROCVER","FILEVER","ORIGIN","DATE","DATE-OBS","DATE-END")),"HEADER_IDENTITY")
    # Keep primary and extension coordinates separately. Do not equate epoch
    # or ascribe differences to proper motion, pointing, or contamination.
    fixed(l,"TIMESYS","TDB","TIME_DECLARATION");fixed(l,"TIMEUNIT","d","TIME_DECLARATION")
    need(integer(l,"BJDREFI","TIME_DECLARATION")==2457000 and number(l,"BJDREFF","TIME_DECLARATION")==0 and number(l,"TIMEPIXR","TIME_DECLARATION")==.5,"TIME_DECLARATION")
    cadence=number(l,"TIMEDEL","TIME_DECLARATION")*86400
    need(math.isclose(cadence,120,rel_tol=0,abs_tol=128*math.ulp(120.0)),"TIME_DECLARATION")
    start=number(l,"TSTART","TIME_DECLARATION");stop=number(l,"TSTOP","TIME_DECLARATION")
    need(stop>start and number(p,"TSTART","TIME_DECLARATION")==start and number(p,"TSTOP","TIME_DECLARATION")==stop and all(l.get(k)==p.get(k) for k in ("DATE-OBS","DATE-END")),"TIME_DECLARATION")
    return start,stop
def mask_geometry(h,data):
    need(integer(h,"BITPIX","MASK_LAYOUT")==32 and integer(h,"NAXIS","MASK_LAYOUT")==2 and integer(h,"PCOUNT","MASK_LAYOUT")==0 and integer(h,"GCOUNT","MASK_LAYOUT")==1 and "BLANK" not in h and number(h,"BSCALE","MASK_LAYOUT",1)==1 and number(h,"BZERO","MASK_LAYOUT",0)==0,"MASK_LAYOUT")
    nx=integer(h,"NAXIS1","MASK_LAYOUT");ny=integer(h,"NAXIS2","MASK_LAYOUT")
    need(nx>0 and ny>0 and len(data)==4*nx*ny,"MASK_LAYOUT")
    flags=[x[0] for x in struct.iter_unpack(">i",data)]
    need(all(0<=x<=511 and (x&2==0 or x&1!=0) for x in flags),"MASK_FLAGS")
    # FITS axis 1 = x/column, axis 2 = y/row; tuples here are (x,y),
    # NOT array index order (row,col). Physical tuples are (RAWX,RAWY).
    selected=[(i%nx,i//nx) for i,x in enumerate(flags) if x&2]
    need(bool(selected) and integer(h,"NPIXSAP","MASK_COUNT")==len(selected) and integer(h,"NPIXMISS","MASK_COUNT")==0,"MASK_COUNT")
    for k,v in (("CTYPE1","RA---TAN"),("CTYPE2","DEC--TAN"),("CUNIT1","deg"),("CUNIT2","deg"),("WCSNAMEP","PHYSICAL"),("CTYPE1P","RAWX"),("CTYPE2P","RAWY"),("CUNIT1P","PIXEL"),("CUNIT2P","PIXEL")):
        fixed(h,k,v,"WCS_DECLARATION")
    need(integer(h,"WCSAXES","WCS_DECLARATION")==integer(h,"WCSAXESP","WCS_DECLARATION")==2,"WCS_DECLARATION")
    vals={k:number(h,k,"WCS_DECLARATION") for k in ("CRPIX1","CRPIX2","CRVAL1","CRVAL2","CDELT1","CDELT2","PC1_1","PC1_2","PC2_1","PC2_2","CRPIX1P","CRPIX2P","CRVAL1P","CRVAL2P","CDELT1P","CDELT2P")}
    d=(vals["PC1_1"]*vals["PC2_2"]-vals["PC1_2"]*vals["PC2_1"])*vals["CDELT1"]*vals["CDELT2"]
    need(math.isfinite(d) and d!=0 and 0<=vals["CRVAL1"]<360 and -90<=vals["CRVAL2"]<=90,"WCS_DECLARATION")
    # Physical coordinates use exactly these supported declared LC mappings.
    # No celestial transform, position/PRF fit, or uncertainty interpolation.
    need(vals["CRPIX1P"]==vals["CRPIX2P"]==vals["CDELT1P"]==vals["CDELT2P"]==1 and vals["CRVAL1P"].is_integer() and vals["CRVAL2P"].is_integer(),"WCS_DECLARATION")
    physical=[(int(vals["CRVAL1P"])+x,int(vals["CRVAL2P"])+y) for x,y in selected]
    need(all(x>0 and y>0 for x,y in physical),"WCS_DECLARATION")
    return {"dimensions":[nx,ny],"selected_zero_based_xy":selected,"selected_physical_rawx_rawy":physical,"wcs_declared":vals}
def audit(path,r):
    need(path.is_file() and not path.is_symlink() and path.stat().st_size==r["bytes"] and raw.sha(path)==r["sha256"],"SOURCE_IDENTITY")
    layout=raw.raw_scan(path,r)
    need([x["typ"] for x in layout]==["PRIMARY","OTHER","APERTURE"],"MASK_LAYOUT")
    need(all(x["raw_checksum"]=="PASS" and x["raw_datasum"] in ("PASS","MISSING") for x in layout),"DECLARED_INTEGRITY")
    with path.open("rb") as f:
        headers=[header(f,x) for x in layout]
        start,stop=declaration(headers,r)
        a=headers[2]
        n=4*integer(a,"NAXIS1","MASK_LAYOUT")*integer(a,"NAXIS2","MASK_LAYOUT")
        need(0<n<=layout[2]["span"] and raw.padded(n)==layout[2]["span"],"MASK_LAYOUT")
        f.seek(layout[2]["dat"]);ap=raw.read_exact(f,n)
        geom=mask_geometry(a,ap)
    need(raw.sha(path)==r["sha256"],"SOURCE_MUTATED")
    return {"source_sha256":r["sha256"],"header_sha256":[x["header_sha"] for x in layout],"headers":headers,"geometry":geom,
            "declared_btjd_start":start,"declared_btjd_stop":stop,"verified_core_checksums":len(layout),
            "missing_datasum":sum(x["raw_datasum"]=="MISSING" for x in layout),"scope":"LC_HEADER_AND_APERTURE_MASK_METADATA_ONLY",
            "actual_cadence_time_coverage":None,"matching_tpf_aperture_equality":None,"celestial_wcs_uncertainty":None,
            "aperture_model_uncertainty":None,"physical_source_identity_verified":False,"physical_vetting":False}
def main():
    report={"scope":"LC_HEADER_AND_APERTURE_MASK_METADATA_ONLY","official_requests":0,"science_table_values_interpreted":0,
            "attempted_fixtures":0,"verified_exact_fixtures":0,"verified_core_checksums":0,"declared_datasum_missing":0,
            "mask_geometry_verified":0,"total_aperture_pixels":0,"total_optimal_pixels":0,"primary_extension_coordinate_differences":0,
            "declared_ranges_disjoint":None,"actual_time_coverage_verified":False,"matching_tpf_mask_verified":False,
            "physical_vetting":False,"fpp_nfpp_calibrated":False,"outcome":"LOCAL_FAIL"}
    records=[]
    try:
        roster=json.loads((BASE/"manifest.json").read_text())
        need(len(roster)==2 and {(x["tic"],x["sector"]) for x in roster}=={(150428135,1),(150428135,3)},"LOCAL_FAIL")
        for r in roster:
            report["attempted_fixtures"]+=1
            path=ROOT/r["path"]
            oid=subprocess.run(["git","rev-parse","HEAD:"+r["path"]],cwd=ROOT,capture_output=True,timeout=10)
            need(oid.returncode==0 and oid.stdout.decode().strip()==r["blob"],"SOURCE_IDENTITY")
            result=audit(path,r);records.append(result)
            report["verified_exact_fixtures"]+=1
            report["verified_core_checksums"]+=result["verified_core_checksums"]
            report["declared_datasum_missing"]+=result["missing_datasum"]
            report["mask_geometry_verified"]+=1
            nx,ny=result["geometry"]["dimensions"];report["total_aperture_pixels"]+=nx*ny
            report["total_optimal_pixels"]+=len(result["geometry"]["selected_zero_based_xy"])
            p,l,a=result["headers"]
            report["primary_extension_coordinate_differences"]+=int((p["RA_OBJ"],p["DEC_OBJ"])!=(a["RA_OBJ"],a["DEC_OBJ"]))
        report["declared_ranges_disjoint"]=records[0]["declared_btjd_stop"]<records[1]["declared_btjd_start"]
        need(report["declared_ranges_disjoint"],"TIME_DECLARATION")
        report["outcome"]="METADATA_PASS"
    except Gate as e:report["outcome"]=e.code
    except raw.Gate as e:report["outcome"]="RAW_"+e.code
    except Exception:report["outcome"]="LOCAL_FAIL"
    # No per-source coordinates, masks, timing values, field data or raw exception.
    print(json.dumps(report,sort_keys=True))
    return 0 if report["outcome"]=="METADATA_PASS" else 1
if __name__=="__main__":sys.exit(main())
