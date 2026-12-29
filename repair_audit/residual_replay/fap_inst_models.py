"""Instrument features, protected injection and held-out comparisons. No FAP values."""
import warnings

from astropy.io import fits
import numpy as np
from fap_noise_models import covariance, fit_models, compare, grid
from fap_noise_inputs import write

MODES=("sap","pdcsap","cbv","hybrid")
INJECT=(("low",2.71,2.4,0.00075,.33),("high",3.87,2.4,0.0025,.67))
def mad(y):
    return float(1.4826*np.median(np.abs(y-np.median(y))))
def fields(f,columns):
    with fits.open(f,memmap=False) as ff:
        h=ff[0].header
        d=ff[1].data
        if h["TELESCOP"].strip()!="TESS":raise ValueError("not TESS")
        names={"TIME","CADENCENO","QUALITY",*columns}
        if not names.issubset(d.names):raise ValueError(str(names-set(d.names)))
        dt={k:np.asarray(d[k],dtype=np.int64 if k in ("CADENCENO","QUALITY") else float).copy() for k in names}
        hd=[int(h[i]) for i in ("SECTOR","CAMERA","CCD")]
        hdr=ff[1].header
        if hdr["TIMESYS"].strip()!="TDB" or hdr["BJDREFI"]!=2457000 or hdr.get("BJDREFF",0)!=0:
            raise ValueError("time system incompatible with TESS BTJD; no guessing")
        if abs(float(hdr.get("TIMEDEL",h.get("TIMEDEL",0)))*86400-120)>1:
            raise ValueError("not 120s")
    ok=np.isfinite(dt["TIME"]) & (dt["QUALITY"]==0)
    for k in columns:ok &=np.isfinite(dt[k])
    dt={k:v[ok] for k,v in dt.items()}
    if not len(dt["TIME"]) or np.any(np.diff(dt["TIME"])<=0) or np.any(np.diff(dt["CADENCENO"])<=0):
        raise ValueError("invalid observational cadence ordering")
    return dt,hd
def lookup(base,src):
    if np.any(np.diff(src)<=0):
        raise ValueError("join vector cadence is not unique and ascending")
    j=np.searchsorted(src,base)
    ok=(j<len(src)) & (src[np.minimum(j,len(src)-1)]==base)
    return j,ok
def load_cbv(file,det):
    with fits.open(file,memmap=False) as f:
        k=[x for x in f[1:] if "SINGLE-SCALE" in x.name.upper()]
        if len(k)!=1:raise ValueError(f"{file.name} does not have one single-scale extension")
        x=k[0]; h=x.header
        merged=f[0].header.copy();merged.update(h)
        for key,z in zip(("SECTOR","CAMERA","CCD"),det):
            if key in merged and int(merged[key])!=z:raise ValueError(f"CBV metadata mismatch {key}")
        if h.get("CBVVALID",f[0].header.get("CBVVALID",False)) not in (True,1,"T"):
            raise ValueError("CBV validity flag missing or false")
        d=x.data
        c=np.array(d["CADENCENO"],dtype=np.int64)
        v=np.column_stack([d[f"VECTOR_{i}"] for i in range(1,5)]).astype(float)
        ok=~np.array(d["GAP"],dtype=bool) & np.all(np.isfinite(v),axis=1)
        return c[ok],v[ok]
def peer_index(f,k):
    d,_=fields(f,["SAP_FLUX"])
    j,ok=lookup(k,d["CADENCENO"])
    v=np.full(len(k),np.nan)
    f=d["SAP_FLUX"]
    v[ok]=f[j[ok]]/np.median(f)-1
    return v
def instrument(out,row):
    keys=["SAP_FLUX","SAP_FLUX_ERR","PDCSAP_FLUX","PDCSAP_FLUX_ERR","SAP_BKG",
          "MOM_CENTR1","MOM_CENTR2","POS_CORR1","POS_CORR2"]
    files=out/"fits"
    d,det=fields(files/row["lc"],keys)
    if det!=[row["sector"],row["camera"],row["ccd"]]:raise ValueError("detector drift")
    k=d["CADENCENO"]
    cb,cv=load_cbv(files/row["cbv"],det)
    j,ok=lookup(k,cb)
    x=np.full((len(k),4),np.nan)
    x[ok]=cv[j[ok]]
    peers=[np.column_stack([peer_index(files/r[1],k) for r in row[group]]) for group in ("same","other")]
    with warnings.catch_warnings():
        warnings.simplefilter("ignore",category=RuntimeWarning)
        peer=np.column_stack([np.nanmedian(v,axis=1) for v in peers])
    for p in peers: ok &=np.sum(np.isfinite(p),axis=1)>=2
    tele=np.column_stack([d[k] for k in keys[4:]])
    z=np.column_stack([x,tele,peer[:,0]])
    ok &= (d["SAP_FLUX"]>0)&(d["PDCSAP_FLUX"]>0)&(d["SAP_FLUX_ERR"]>0)&(d["PDCSAP_FLUX_ERR"]>0)
    if ok.sum()<2000 or ok.sum()/len(ok)<.45:
        raise ValueError(f"insufficient common exact cadence coverage {ok.sum()}/{len(ok)}")
    meta=dict(detector=det,tic=row["tic"],n_complete=int(ok.sum()),n_quality_finite=int(len(ok)),
              cbv_columns=4,same_peers=[r[0] for r in row["same"]],other_peers=[r[0] for r in row["other"]])
    return {k:v[ok] for k,v in d.items()}, z[ok], peer[ok], meta
def fraction(t,epoch,period,hours,cad=120):
    center=t-epoch-period*np.rint((t-epoch)/period)
    h=cad/(2*86400)
    half=hours/48
    return np.maximum(0,np.minimum(center+h,half)-np.maximum(center-h,-half))/(2*h)
def correction(y,features,mask):
    if features is None:return y.copy(),np.zeros_like(y),np.zeros(len(y))
    if mask.sum()<100:raise ValueError("not enough correction training intervals")
    center=np.median(features[mask,:],axis=0)
    sd=1.4826*np.median(abs(features[mask,:]-center),axis=0)
    z=np.clip((features-center)/np.maximum(sd,1e-10),-8,8)
    y0=np.median(y[mask]); scale=max(mad(y[mask]),abs(y0)*1e-8,1e-8)
    m=np.column_stack([np.ones(len(y)),z])
    r=m[mask]; target=(y[mask]-y0)/scale
    w=np.ones(len(r))
    ridge=.01*len(r)*np.eye(r.shape[1]);ridge[0,0]=0
    for _ in range(4):
        b=np.linalg.solve(r.T@(w[:,None]*r)+ridge,r.T@(w*target))
        diff=target-r@b
        w=np.minimum(1,2.5*max(mad(diff),1e-8)/np.maximum(abs(diff),1e-8))
    # Do not subtract the astrophysical baseline intercept.
    systematic=scale*(z@b[1:])
    if not np.all(np.isfinite(y-systematic)) or np.any(y-systematic<=0):
        raise ValueError("correction outside positive flux domain")
    return y-systematic,systematic,np.sqrt(np.mean(z**2,axis=1))
def coscorr(a,b):
    if len(a)<3 or np.std(a)==0 or np.std(b)==0:return None
    return float(np.corrcoef(a,b)[0,1])
def jitter_fit(y,d,score):
    # Frozen A-only two-regime diagonal component: descriptive, not nuisance identification.
    th=float(np.median(score))
    s=[]
    for keep in (score<=th,score>th):
        x=y[keep]; err=d[keep]
        if len(x)<20:
            s.append(None);continue
        # A-only nonnegative incremental diagonal for high telemetry regime.
        s.append(max(0, mad(x)**2-float(np.median(err))))
    bump=min(4.,max(0.,s[1]-s[0])) if None not in s else 0
    return dict(boundary=th,excess=bump,group_scales=s)
def diagnostics_train(k,y,d,score,base_center,base_scale):
    yi=(y-base_center)/base_scale
    di=d/base_scale**2
    j=jitter_fit(yi,di,score)
    # Paired fits with matching flux sampling: hold constant vs telemetry-dependent diagonal.
    r={}
    for mode in ("constant","timevar"):
        var=di+(j["excess"]*(score>j["boundary"]) if mode=="timevar" else 0)
        f=fit_models(k,yi,var)
        r[mode]={m:f[m] for m in ("celerite_sho_ou","carma21")}
    return dict(center=base_center,scale=base_scale,jitter=j,models=r)
def diagnostics_score(k,y,d,score,lock):
    yi=(y-lock["center"])/lock["scale"]
    di=d/lock["scale"]**2
    j=lock["jitter"]
    out={}
    for mode,models in lock["models"].items():
        var=di+(j["excess"]*(score>j["boundary"]) if mode=="timevar" else 0)
        for model,p in models.items():
            name=f"{model}_{mode}"
            if not p.get("converged",False):
                out[name]={"status":"A_FIT_NOT_CONVERGED"};continue
            r,add=covariance(model,p,max(128,int(k[-1]-k[0]+1)))
            try:
                result=compare(k,yi,var,r,add)
            except (ValueError,np.linalg.LinAlgError) as e:
                out[name]={"status":"NO_VALID_COVARIANCE","error":str(e)};continue
            result["status"]="DIAGNOSTIC_ONLY"
            out[name]=result
    return out
