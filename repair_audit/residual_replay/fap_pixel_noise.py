"""External TESS pixel-level noise budget diagnostic. No production FAP."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from urllib.parse import quote

from astropy.io import fits
import numpy as np
from fap_invariance import ENGINE, engine_slice, execute, sha, write
from fap_multisector import PLAN
from fap_noise_inputs import MAST, download
from fap_selective import materialize, path_index

SECTOR=98
DETECTOR=(4,3)
ROLES={25155310:"KNOWN_TRANSITING_REFERENCE",388106759:"MATCHED_UNADJUDICATED",
       231077395:"MATCHED_UNADJUDICATED",294781547:"MATCHED_UNADJUDICATED_STRESS_STAR"}
RATE_UNITS={"e-/s","electron/s","electrons/s"}
DOC="https://ntrs.nasa.gov/api/citations/20205008729/downloads/EXP-TESS-ARC-ICD-TM-0014-Rev-F_v2.pdf"
MAST_NOTEBOOK="https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/beginner_how_to_use_tp/beginner_how_to_use_tp.html"

def unitcheck(table,names):
    for name in names:
        unit=table.columns[name].unit
        if not unit or "".join(unit.lower().split()) not in RATE_UNITS:
            raise ValueError(f"{name}: Unexpected FITS column unit {unit!r}")

def verify_identity(h,tic):
    if (str(h["TELESCOP"]).strip().upper()!="TESS" or int(h["TICID"])!=tic or
            int(h["SECTOR"])!=SECTOR or (int(h["CAMERA"]),int(h["CCD"]))!=DETECTOR):
        raise ValueError("Unexpected FITS target or detector")
    if h.get("CREATOR") and "Lightkurve" in h["CREATOR"]:
        raise ValueError("Not a native SPOC product")
def verify_time(h):
    if str(h["TIMESYS"]).strip()!="TDB" or float(h["BJDREFI"])+float(h["BJDREFF"])!=2457000:
        raise ValueError("Unexpected time frame or BTJD reference")
    if abs(float(h["TIMEDEL"])*86400-120)>1:
        raise ValueError("Not a 120-second native cadence")

def native_rows(a,b):
    if np.any(np.diff(a)<=0) or np.any(np.diff(b)<=0):
        raise ValueError("Nonunique or unordered CADENCENO")
    # Indices into data, not nearest-time pairings.
    return np.intersect1d(a,b,assume_unique=True,return_indices=True)

def read_config(h):
    keys=("INT_TIME","NUM_FRM","FRAMETIM","DEADAPP","BACKAPP","GAINA","GAINB","GAINC","GAIND",
          "READNOIA","READNOIB","READNOIC","READNOID")
    values={k:h.get(k) for k in keys}
    rn=[values["READNOI"+q] for q in "ABCD"]
    t,n,step=map(values.get,("INT_TIME","NUM_FRM","FRAMETIM"))
    if (values["DEADAPP"] is not True or values["BACKAPP"] is not True or
        any(z is None or not np.isfinite(z) or z<=0 for z in [t,n,step,*rn]) or
        int(n)!=n or t>step or abs(step*n-120)>1):
        return values,None
    return values,dict(exposure_s=t*n,num_frames=int(n),read_min_e=min(rn),read_max_e=max(rn))

def nominal_budget(flux,bkg,npix,config):
    exp=config["exposure_s"]
    photons=np.maximum(flux+bkg,0).sum(axis=1)/exp
    rf=config["num_frames"]*npix/exp**2
    return photons, rf*config["read_min_e"]**2,rf*config["read_max_e"]**2

def rss(x):
    return float(np.mean(x*x)) if len(x) else None

def matched_variance(y,v,indices):
    i,j=indices
    a=y[j]-y[i]; q=v[j]+v[i]
    keep=np.isfinite(a)&np.isfinite(q)&(q>0)
    if not keep.any():
        return dict(n=0)
    return dict(n=int(keep.sum()),increment_mse=rss(a[keep]),
                mean_expected_increment_variance=float(q[keep].mean()),
                mean_squared_variance_normalized_increment=float(np.mean(a[keep]**2/q[keep])))

def heldout_nuisance(y,z,indices):
    i,j=indices
    dy=y[j]-y[i]
    dz=z[j]-z[i]
    valid=np.isfinite(dy)&np.isfinite(dz).all(axis=1)
    if len(i)<40:
        return dict(status="INSUFFICIENT")
    cut=(int(i[0])+int(j[-1]))/2
    a=(j<cut)&valid
    b=(i>cut)&valid
    if min(a.sum(),b.sum())<20:
        return dict(status="INSUFFICIENT")
    scale=dz[a].std(axis=0)
    columns=scale>0
    if not columns.any():
        return dict(status="NO_VARYING_REGRESSORS")
    x=dz[:,columns]/scale[columns]
    coef,_,rank,_=np.linalg.lstsq(x[a],dy[a],rcond=None)
    if rank!=int(columns.sum()):
        return dict(status="RANK_DEFICIENT")
    return dict(status="DESCRIPTIVE",train_n=int(a.sum()),heldout_n=int(b.sum()),
                heldout_raw_increment_mse=rss(dy[b]),heldout_residual_increment_mse=rss(dy[b]-x[b]@coef),
                predictor_columns=np.flatnonzero(columns).tolist(),
                coefficients_per_native_predictor_unit=(coef/scale[columns]).tolist())

def diagnostic(lc,tp,tic):
    with fits.open(lc,memmap=False) as L, fits.open(tp,memmap=False) as P:
        for x in (L,P):
            verify_identity(x[0].header,tic)
            verify_time(x[1].header)
        px,lc0=P[1].data,L[1].data
        unitcheck(P[1],("FLUX","FLUX_ERR","FLUX_BKG","FLUX_BKG_ERR"))
        unitcheck(L[1],("SAP_FLUX","SAP_FLUX_ERR","PDCSAP_FLUX","PDCSAP_FLUX_ERR"))
        ap=np.asarray(P["APERTURE"].data)
        y=np.asarray(px["FLUX"],dtype=float)
        if y.ndim!=3 or y.shape[1:]!=ap.shape:
            raise ValueError("Unexpected aperture/FLUX shape")
        aperture=(ap&2)!=0
        outer=((ap&1)!=0)&(~aperture)
        if not aperture.any():
            raise ValueError("Missing pipeline aperture")
        cad,i,j=native_rows(px["CADENCENO"],lc0["CADENCENO"])
        bt=px["TIME"][i]; lt=lc0["TIME"][j]
        time_ok=np.isfinite(bt)&np.isfinite(lt)&(abs(bt-lt)<1/86400)
        ca=(px["QUALITY"][i]==0)&(lc0["QUALITY"][j]==0)
        use=time_ok&ca
        off=np.ones(len(cad),dtype=bool)
        if tic==25155310:
            spec=PLAN["known_positive"]
            n=np.rint((bt-spec["epoch"])/spec["period"])
            off=abs(bt-spec["epoch"]-n*spec["period"])>(spec["hours"]/48+0.125+
              3*(spec["epoch_sigma"]+abs(n)*spec["p_sigma"]))
        cad,i,j=cad[use&off],i[use&off],j[use&off]
        unit_ap=y[i][:,aperture]
        err=np.asarray(px["FLUX_ERR"],dtype=float)[i][:,aperture]
        bk=np.asarray(px["FLUX_BKG"],dtype=float)[i][:,aperture]
        bk_err=np.asarray(px["FLUX_BKG_ERR"],dtype=float)[i][:,aperture]
        data=np.all(np.isfinite(unit_ap)&np.isfinite(err)&(err>0)&np.isfinite(bk),axis=1)
        link=np.flatnonzero((np.diff(cad)==1)&data[:-1]&data[1:])
        if len(link)<20:
            raise ValueError("Insufficient adjacent, matched, finite, quality-zero support")
        ix=(link,link+1)
        a=unit_ap.sum(axis=1)
        pv=(err**2).sum(axis=1)
        sap=np.asarray(lc0["SAP_FLUX"][j],dtype=float)
        pdc=np.asarray(lc0["PDCSAP_FLUX"][j],dtype=float)
        raw,config=read_config(P[1].header)
        nominal=dict(status="UNAVAILABLE_METADATA_OR_CORRECTION_MODE")
        if config:
            v,lo,hi=nominal_budget(unit_ap,bk,int(aperture.sum()),config)
            nominal=dict(status="NOMINAL_MODEL_NOT_VALIDATED",**config,
                pixel_rates_clipped_for_nominal_shot=int(np.sum((unit_ap[data]+bk[data])<0)),
                photon_variance_median=float(np.nanmedian(v[data])),read_variance_min=lo,read_variance_max=hi,
                nominal_lo=matched_variance(a,v+lo,ix),nominal_hi=matched_variance(a,v+hi,ix))
        bkg=bk.sum(axis=1)
        nuisance=np.column_stack([bkg,np.asarray(px["POS_CORR1"][i]),np.asarray(px["POS_CORR2"][i])])
        outside=None
        if outer.any():
            s=y[i][:,outer].mean(axis=1)
            nuisance=np.column_stack([nuisance,s])
            outside=dict(mean_all_collected_non_aperture_adjacent_increment_mse=rss((s[link+1]-s[link])[np.isfinite(s[link+1]-s[link])]))
        d=abs(a-sap)
        return dict(status="ENGINEERING_ONLY_NO_FAP",paired_cadences=len(cad),joint_quality_zero_before_guard=int(use.sum()),
            matched_time_disagreements=int((ca&~time_ok).sum()),adjacent_pairs=len(link),
            tpf_rows=len(px),lc_rows=len(lc0),tpf_quality_nonzero=int((px["QUALITY"]!=0).sum()),
            lc_quality_nonzero=int((lc0["QUALITY"]!=0).sum()),aperture_pixels=int(aperture.sum()),
            outer_pixels=int(outer.sum()),ratio_metrics_units="variance-normalized increments are dimensionless; variance in (electron/s)^2",
            variance=nominal,read_keywords=raw,aperture_pipeline_error=matched_variance(a,pv,ix),
            bkg_uncertainty_quadrature_variance_median=float(np.nanmedian(np.sum(bk_err[data]**2,axis=1))) if np.isfinite(bk_err[data]).any() else None,
            sap=matched_variance(sap,np.asarray(lc0["SAP_FLUX_ERR"][j],dtype=float)**2,ix),
            pdcsap=matched_variance(pdc,np.asarray(lc0["PDCSAP_FLUX_ERR"][j],dtype=float)**2,ix),
            median_abs_aperture_sum_minus_sap=float(np.median(d[data&np.isfinite(sap)])) if (data&np.isfinite(sap)).any() else None,
            outer_photometry=outside,regressor_order=["aperture_background","pos_corr1","pos_corr2"]+(["outer_mean_rate"] if outer.any() else []),
            heldout_nuisance=heldout_nuisance(a,nuisance,ix))

def main():
    c=argparse.ArgumentParser(description=__doc__)
    c.add_argument("out",type=Path)
    c.add_argument("--kotlinc",default="kotlinc")
    args=c.parse_args()
    out=args.out.resolve()
    for d in ("fits","indexes"):
        (out/d).mkdir(parents=True,exist_ok=True)
    frozen=out/"pixel-preregistered.json"
    write(frozen,dict(targets=ROLES,heldout_sector=SECTOR,detector=DETECTOR,quality="TPF=LC=0",
                      role="stress diagnostic only",unit_source=DOC,aperture_source=MAST_NOTEBOOK,
                      known_target_guard="nominal half-duration + 3h + 3-sigma ephemeris envelope",
                      no_FAP_activated=True))
    pinned=sha(frozen)
    path_index(out,SECTOR)
    src=engine_slice(ENGINE.read_text())+(Path(__file__).parent/"FapInvarianceProjection.kt.in").read_text()
    with TemporaryDirectory() as td:
        p=Path(td)/"Project.kt"
        p.write_text(src)
        jar=Path(td)/"project.jar"
        subprocess.run([args.kotlinc,str(p),"-include-runtime","-d",str(jar)],check=True)
        def run(tic):
            if sha(frozen)!=pinned:
                raise ValueError("Predeclared pixel experiment changed")
            lc,meta=materialize(out,tic,SECTOR)
            tp=out/"fits"/lc.name.replace("_lc.fits","_tp.fits")
            url=MAST+quote("mast:TESS/product/"+tp.name,safe="")
            if not tp.is_file():
                download(url,tp)
            k=execute(jar,lc,tic,SECTOR,out,"PIXEL-PRODUCTION-LC")
            r=diagnostic(lc,tp,tic)
            r.update(tic=tic,role=ROLES[tic],kotlin_aggregated_cadences=len(k[0]),
                     lc=meta,tp=dict(url=url,file=tp.name,sha256=sha(tp)),
                     declared_null_membership="NOT_ESTABLISHED")
            print("PIXEL",tic,"paired",r["paired_cadences"],"ap/out",r["aperture_pixels"],r["outer_pixels"],
                  "variance",r["variance"],"pipeline",r["aperture_pipeline_error"],"SAP",r["sap"],
                  "PDCSAP",r["pdcsap"],"heldout",r["heldout_nuisance"],flush=True)
            return r
        with ThreadPoolExecutor(max_workers=2) as pool:
            rows=list(pool.map(run,ROLES))
    write(out/"pixel-summary.json",dict(rows=rows,preregistration_sha256=pinned,
        engine_sha256=sha(ENGINE),certified_FAP="UNAVAILABLE",no_FAP_activated=True,
        limits="Nominal Poisson plus read envelope ignores covariance, background-model error, smear, cosmic-ray rejection and other instrument corrections; no exact likelihood claim."))

class PixelTests(unittest.TestCase):
    def test_native_join(self):
        c,i,j=native_rows(np.array([1,3,7]),np.array([2,3,7,9]))
        self.assertEqual((c.tolist(),i.tolist(),j.tolist()),([3,7],[1,2],[1,2]))
        with self.assertRaises(ValueError):
            native_rows(np.array([1,1]),np.array([1,2]))
    def test_electron_rate_variance(self):
        v,a,b=nominal_budget(np.array([[200.,-50.]]),np.array([[10.,10.]]),2,
                             dict(exposure_s=100,num_frames=50,read_min_e=7,read_max_e=10))
        self.assertAlmostEqual(v[0],2.1)
        self.assertAlmostEqual(a,.49)
        self.assertAlmostEqual(b,1.)
    def test_no_axis_guess_when_metadata_unknown(self):
        self.assertIsNone(read_config(dict(BACKAPP=False,DEADAPP=True))[1])
    def test_increment_diagonal(self):
        r=matched_variance(np.array([2.,4.,8.]),np.array([1.,1.,1.]),(np.array([0]),np.array([1])))
        self.assertEqual(r["mean_squared_variance_normalized_increment"],2.)

if __name__=="__main__":
    main()
