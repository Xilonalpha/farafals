"""Cross-sector instrument audit with production Kotlin and an external fixed-epoch control."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import warnings

import numpy as np
from scipy.special import ndtr
from fap_method_pilot import ENGINE, engine_slice
from fap_noise_inputs import sha, write
from fap_noise_models import grid
from fap_inst_models import (MODES,INJECT,instrument,fraction,correction,coscorr,mad,
                             diagnostics_train,diagnostics_score)

ROOT=Path(__file__).resolve().parent
def get_rows(f):
    return np.loadtxt(f,ndmin=2)
def outof(x):
    return np.arange(len(x))>=len(x)//2
def phase_coverage(t,p,e,h):
    n=np.rint((t-e)/p).astype(int); f=fraction(t,e,p,h)
    return int(np.count_nonzero(np.unique(n[f>.4],return_counts=True)[1]>=2))
def recovered(fit,t,ephem):
    p,e,h=ephem
    stat,ap,ae,ah,sde,count=fit
    if stat!="SIGNIFICANT_TRANSIT" or abs(float(ap)/p-1)>.02:
        return False
    n=np.unique(np.rint((t[fraction(t,e,p,h)>.5]-e)/p))
    events=e+n*p
    fitphase=(events-float(ae))/float(ap)
    return len(events)>=3 and float(np.mean(abs(fitphase-np.rint(fitphase))*float(ap)<=h/48))>=.8
def template(t,period,t0,hours,p_sd,t0_sd,cov=None):
    if min(period,hours,p_sd,t0_sd)<=0 or (cov is not None and abs(cov)>p_sd*t0_sd):
        raise ValueError("invalid orbital parameters")
    n=np.rint((t-t0)/period).astype(np.int64)
    center=t0+n*period
    sd=t0_sd+abs(n)*p_sd if cov is None else np.sqrt(np.maximum(0,t0_sd**2+n*n*p_sd**2+2*n*cov))
    offset=t-center
    half=hours/48
    s=np.maximum(sd,1e-12)
    return n,ndtr((offset+half)/s)-ndtr((offset-half)/s),sd,abs(offset)<=half+3*sd
def positive_control(out,jar):
    from fap_inst_inputs import PLAN
    tic,s,file,_=PLAN["control"]
    f=out/"fits"/file
    from fap_inst_models import fields
    d,_=fields(f,["PDCSAP_FLUX","PDCSAP_FLUX_ERR"])
    good=(d["PDCSAP_FLUX"]>0)&(d["PDCSAP_FLUX_ERR"]>0)
    # This file uses a dedicated second entry point that does not search the confirmation data.
    t,y,e=run_reference_detrend(jar,f,tic,s,d["TIME"][good],d["PDCSAP_FLUX"][good],d["PDCSAP_FLUX_ERR"][good]).T
    # Kokori et al. 2023: no covariance published in archive table; use Cauchy bound.
    p,ep,h,ps,es=3.28878703,2458827.416215-2457000,3.420,.00000044,.000057
    n,x,w,win=template(t,p,ep,h,ps,es)
    D=np.column_stack([np.ones(len(t)),-x])
    a=np.linalg.lstsq(D,y,rcond=None)[0]
    inobs,counts=np.unique(n[win & (x>.5)],return_counts=True)
    ct=inobs[counts>=2]
    covered=np.isin(n,ct)
    return dict(tic=tic,sector=s,period=p,epoch_btjd=ep,source="NASA: Kokori et al. 2023",
        p_sigma_days=ps,t0_sigma_days=es,covariance="unknown; Cauchy upper SD used",
        covered_events=len(ct),max_3sigma_center_minutes=float(3*np.max(w[covered])*1440) if len(ct) else None,
        fixed_template_depth_ppm=float(a[1]*1e6),operational_fap="UNAVAILABLE")
def run_reference_detrend(jar,f,tic,s,t,y,e):
    raw="\n".join("\t".join(map(str,row)) for row in zip(t,y,e))+"\n"
    x=subprocess.run(["java","-Xmx850m","-jar",str(jar),str(f),str(tic),str(s),"FIXED_ONLY"],
                     check=True,capture_output=True,text=True,input=raw)
    return np.array([[float(z) for z in l.split("\t")] for l in x.stdout.splitlines()])
def search_one(stage,r,d,x,peer,jar,f,epoch0):
    t=d["TIME"]; a=~outof(t); b=~a
    own=dict(sap=d["SAP_FLUX"],pdcsap=d["PDCSAP_FLUX"])
    errs=dict(sap=d["SAP_FLUX_ERR"],pdcsap=d["PDCSAP_FLUX_ERR"])
    modes={"sap":None,"pdcsap":None,"cbv":x[:,:4],"hybrid":x}
    spec=[]
    inj={}
    for m,z in modes.items():
        name="pdcsap" if m=="pdcsap" else "sap"
        y=own[name];e=errs[name]
        y0,system,sc=correction(y,z,a)
        np.savetxt(stage/f"{m}_observed_input.tsv",np.column_stack([t,y0,e]),delimiter="\t",fmt="%.16g")
        spec.append(f"{m}_observed\t{stage/f'{m}_observed_input.tsv'}")
        for tag,p,h,depth,off in INJECT:
            ep=epoch0+off
            q=fraction(t,ep,p,h); mult=1-depth*q
            # Refit after perturbing the raw flux; known-ephemeris protection is a separate injection condition.
            injected=y*mult
            configs=[("blind",a)]
            if m in ("cbv","hybrid"):configs.append(("protected",a & (fraction(t,ep,p,h*2)==0)))
            for key,train in configs:
                yy,_,_=correction(injected,z,train)
                # Compare same-mask baseline with and without injection. The paired curve isolates transmission.
                yy0,_,_=correction(y,z,train)
                code=f"{m}_{tag}_{key}"
                inp=stage/f"{code}_input.tsv"
                np.savetxt(inp,np.column_stack([t,yy,e*mult]),delimiter="\t",fmt="%.16g")
                spec.append(f"{code}\t{inp}")
                loss=(yy0-yy)
                ii=b & (q>=.9); oo=b & (q==0)
                meas=(np.median(loss[ii])-np.median(loss[oo]))/np.median((y*depth*q)[ii]) if ii.sum()>=5 and oo.sum()>=20 else None
                inj[code]=dict(est_depth_retention=float(meas) if meas is not None else None,ephem=[p,ep,h],
                              covered_events=phase_coverage(t,p,ep,h),input_depth_ppm=depth*1e6)
        meta=dict(raw_b_mad_ppm=mad(y[b]/np.median(y[a])-1)*1e6,
                  corrected_b_mad_ppm=mad(y0[b]/np.median(y[a])-1)*1e6,
                  corrected_norm_sap_background_corr=coscorr((y0/np.median(y[a]))[b],x[b,4]),
                  uncorrected_sap_background_corr=coscorr((y/np.median(y[a]))[b],x[b,4]),
                  corr_moment1=coscorr(y[b],x[b,5]),corr_moment2=coscorr(y[b],x[b,6]),
                  corr_pos_corr1=coscorr(y[b],x[b,7]),corr_pos_corr2=coscorr(y[b],x[b,8]),
                  same_ccd_corr=coscorr(y0[b],peer[b,0]),other_ccd_corr=coscorr(y0[b],peer[b,1]),
                  removed_training_amp_ppm=mad(system[a]/np.median(y[a]))*1e6)
        write(stage/f"{m}-instrument.json",meta)
        np.savetxt(stage/f"{m}-score-instrument.tsv",np.column_stack([t,sc]),delimiter="\t",fmt="%.16g")
    p=subprocess.run(["java","-Xmx950m","-jar",str(jar),str(f),str(r["tic"]),str(r["sector"]),str(stage)],
                     input="\n".join(spec)+"\n",check=True,capture_output=True,text=True)
    table={}
    for line in p.stdout.splitlines():
        key,*f=line.split("\t")
        if key in table or len(f)!=6:raise ValueError("bad Kotlin audit output")
        table[key]=f
    if set(table)!={s.split("\t")[0] for s in spec}:raise ValueError("missing Kotlin variant")
    for key,trial in inj.items():
        trial["kotlin_recovered"]=recovered(table[key],t,trial["ephem"])
        trial["kotlin_result"]=table[key]
    return inj,table

def fit_or_score(out,stage,role,row,frozen):
    result={}
    for mode in MODES:
        f=stage/f"{mode}_observed.tsv"
        rows=get_rows(f)
        k,y,d=grid(rows)
        x=get_rows(stage/f"{mode}-score-instrument.tsv")
        cut=np.median(x[:,0])
        score=np.interp((k+.5)/48,x[:,0],x[:,1])
        held=k/48>cut
        if held.sum()<100:raise ValueError("later-sector interval too short")
        # Score only on held-out second half, away from cut. Instrument learned on first half.
        k,y,d,score=k[held],y[held],d[held],score[held]
        if role=="A":
            loc=float(np.median(y)); scale=max(mad(y),1e-8)
            result[mode]=diagnostics_train(k,y,d,score,loc,scale)
        else:
            result[mode]=diagnostics_score(k,y,d,score,frozen[mode])
    return result

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("role",choices=["A","B"])
    parser.add_argument("out",type=Path)
    p=parser.parse_args();out=p.out.resolve()
    rows=json.loads((out/"roster.json").read_text())["inputs"]
    source=engine_slice(ENGINE.read_text())+(ROOT/"FapInstrumentPilot.kt.in").read_text()
    h=hashlib.sha256(source.encode()).hexdigest()
    fz=out/"freeze.json"
    if p.role=="A":frozen={"scope":"offline only","engine_source_sha256":sha(ENGINE),"compiled_slice_sha256":h,
                          "roster_sha256":sha(out/"roster.json"),"targets":{}}
    else:
        if sha(fz)!=(out/"freeze.sha256").read_text().strip():raise ValueError("A freeze altered")
        frozen=json.loads(fz.read_text())
        if h!=frozen["compiled_slice_sha256"] or sha(out/"roster.json")!=frozen["roster_sha256"]:
            raise ValueError("protocol changed after lock")
    reports=[]
    with TemporaryDirectory() as td:
        src=Path(td)/"Inst.kt";src.write_text(source)
        jar=Path(td)/"Inst.jar"
        subprocess.run(["kotlinc",str(src),"-include-runtime","-d",str(jar)],check=True)
        for row in rows:
            if row["phase"]!=p.role:continue
            tic=str(row["tic"])
            d,x,peer,meta=instrument(out,row)
            st=out/f"{p.role}-{tic}"
            st.mkdir()
            epoch0=float(d["TIME"][0]) if p.role=="A" else frozen["targets"][tic]["epoch0"]
            try:
                entry,headers=search_one(st,row,d,x,peer,jar,out/"fits"/row["lc"],epoch0)
            except subprocess.CalledProcessError as e:
                raise RuntimeError(e.stderr) from e
            fits=fit_or_score(out,st,p.role,row,frozen["targets"].get(tic,{}).get("fit"))
            meta["sap_pdcsap_flux_correlation"]=coscorr(d["SAP_FLUX"],d["PDCSAP_FLUX"])
            comp={m:json.loads((st/f"{m}-instrument.json").read_text()) for m in MODES}
            report=dict(tic=tic,phase=p.role,sector=row["sector"],meta=meta,injections=entry,original_headers={k:v for k,v in headers.items() if k.endswith("_observed")},comparison=comp)
            if p.role=="A":
                frozen["targets"][tic]={"epoch0":epoch0,"fit":fits,"a_end":float(d["TIME"][-1])}
            else:
                if d["TIME"][0]<=frozen["targets"][tic]["a_end"]:raise ValueError("A and B time ranges overlap")
                report["transfer_diagnostics"]=fits
                for m,models in fits.items():
                    print("TRANSFER",tic,m,{k:(v.get("gaussian_nll_per_bin"),v.get("acf_mae"),v.get("log_psd_mae"),v["status"]) for k,v in models.items()},flush=True)
            print("PAIR",tic,p.role,row["sector"],meta, {k: (v["corrected_b_mad_ppm"],v["same_ccd_corr"],v["other_ccd_corr"],v["corrected_norm_sap_background_corr"]) for k,v in comp.items()},flush=True)
            print("RECOVERY",tic,p.role,{k:(v["kotlin_recovered"],v["est_depth_retention"]) for k,v in entry.items()},flush=True)
            write(st/"result.json",report)
            reports.append(report)
        if p.role=="A":
            write(fz,frozen)
            (out/"freeze.sha256").write_text(sha(fz)+"\n")
        else:
            control=positive_control(out,jar)
            print("POSITIVE",control,flush=True)
            archiveA=[json.loads((out/f"A-{r['tic']}"/"result.json").read_text()) for r in rows if r["phase"]=="A"]
            write(out/"summary.json",dict(A=archiveA,B=reports,positive=control,operational_fap="UNAVAILABLE",null_labels=0))
if __name__=="__main__":main()
