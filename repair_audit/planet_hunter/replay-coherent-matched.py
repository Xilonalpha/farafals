#!/usr/bin/env python3
"""Independent offline audit; no production alert or empirical FAP."""
import argparse
import csv
from hashlib import sha256
from pathlib import Path
import urllib.request

from astropy.io import fits
from astropy.timeseries import BoxLeastSquares
import numpy as np
from scipy.ndimage import median_filter

HERE = Path(__file__).resolve().parent
PHASE_OFFSETS = (0., .125, .25, .50, .75)


def get_path(directory, row):
    name = row["file"]
    path = directory / name
    if not path.exists():
        url = f"https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F{name}"
        with urllib.request.urlopen(url,timeout=60) as r:
            data = r.read(8*1024*1024+1)
        if sha256(data).hexdigest() != row["sha256"]:
            raise ValueError(f"Unverified MAST content: {name}")
        path.write_bytes(data)
    if sha256(path.read_bytes()).hexdigest() != row["sha256"]:
        raise ValueError(f"Unverified local content: {name}")
    return path


def folded_checksum(data):
    if len(data)%4:
        raise ValueError("Unaligned FITS HDU")
    v=int(np.sum(np.frombuffer(data,dtype=">u4"),dtype=np.uint64))
    while v>>32:
        v=(v&0xffffffff)+(v>>32)
    return v


def read_lc(directory, row):
    path=get_path(directory,row)
    raw=path.read_bytes()
    with fits.open(path, checksum=False) as hdus:
        h, f = hdus[1].header, hdus[1].data
        hdus.verify("exception")
        for z in hdus:
            # Official files have CHECKSUM but not DATASUM. Sum exact padded HDU
            # bytes; Astropy's header-only fallback for missing DATASUM is unsuitable.
            loc=z.fileinfo()
            end=loc["datLoc"]+loc["datSpan"]
            if "CHECKSUM" not in z.header or end>len(raw) or folded_checksum(raw[loc["hdrLoc"]:end])!=0xffffffff:
                raise ValueError(f"Bad complete-HDU FITS checksum: {path.name} {z.name}")
        assert int(hdus[0].header["TICID"]) == int(row["tic"]) and int(hdus[0].header["SECTOR"]) == int(row["sector"])
        assert abs(float(h["TIMEDEL"])*86400-int(row["cadence"])) < 1
        assert h["BJDREFI"] == 2457000 and h["BJDREFF"] == 0 and h["TIMESYS"] == "TDB"
        use = (f["QUALITY"] == 0)
        use &= np.isfinite(f["TIME"]) & np.isfinite(f["PDCSAP_FLUX"]) & np.isfinite(f["PDCSAP_FLUX_ERR"])
        use &= (f["PDCSAP_FLUX_ERR"] > 0) & (f["PDCSAP_FLUX"] > 0)
        t, y, e = (np.array(f[k][use], dtype=float) for k in ("TIME","PDCSAP_FLUX","PDCSAP_FLUX_ERR"))
    assert len(t) > 100 and np.all(np.diff(t)>0)
    scale = np.median(y)
    return t, y/scale, e/scale


def flatten(data, mode, cadence):
    t, y, e = data
    if mode == "PDCSAP":
        return data
    # Alternative predetermined discovery-only preprocessing. No phase/target tuning.
    model = np.full_like(y, np.nan)
    kernel = int(.4/cadence)//2*2+1
    for inds in np.split(np.arange(len(t)), np.where(np.diff(t)>8*cadence)[0]+1):
        if len(inds) >= kernel:
            model[inds] = median_filter(y[inds], size=kernel, mode="reflect")
    keep = np.isfinite(model) & (model>0)
    return t[keep], (y/model)[keep], (e/model)[keep]


def grid(lo, hi, duration, span):
    # The worst end-to-end adjacent-frequency drift is < duration/5 of the longest P.
    step = duration/(5*hi*span)
    n = 1+int(np.ceil((1/lo-1/hi)/step))
    if n > 400_000:
        raise ValueError(f"coherent grid requires {n} samples; incomplete, not shortened")
    return 1/np.linspace(1/hi,1/lo,n)


def find(a,b,band,durations):
    span=a[0][-1]-a[0][0]
    periods=grid(*band,durations[0],span)
    seed=BoxLeastSquares(*a).power(periods,durations,objective="likelihood",oversample=8)
    peak=int(np.argmax(seed.power))
    p0=float(seed.period[peak])
    low=max(band[0],p0*.997)
    high=min(band[1],p0*1.003)
    pair=[np.concatenate((x,y)) for x,y in zip(a,b,strict=True)]
    pgrid=grid(low,high,durations[0],pair[0][-1]-pair[0][0])
    joint=BoxLeastSquares(*pair).power(pgrid,durations,objective="likelihood",oversample=8)
    j=int(np.argmax(joint.power))
    # Compare every separated frequency basin scanned; report nearest rival score, not a significance.
    other=np.abs(1/joint.period-1/joint.period[j])*(pair[0][-1]-pair[0][0])>2*joint.duration[j]/joint.period[j]
    gap=joint.power[j]-np.max(joint.power[other]) if np.any(other) else np.nan
    return (p0,float(seed.transit_time[peak]),float(seed.duration[peak])),(
        float(joint.period[j]),float(joint.transit_time[j]),float(joint.duration[j])), len(periods),len(pgrid),float(gap)


def shape_integral(u,d):
    h=.5*d
    r=.2*d
    return np.select([u<=-h,u<-h+r,u<=h-r,u<h],
        [0.,(u+h)**2/(2*r),u+h-r/2,d-r-(h-u)**2/(2*r)],default=d-r)


def matched(data, period, epoch, duration, cadence):
    """Signed local-trapezoid GLS with disjoint windows; no optimization in holdout."""
    t,y,e=data
    rows=[]
    k0=int(np.ceil((t[0]-epoch)/period))
    k1=int(np.floor((t[-1]-epoch)/period))
    # Require disjoint event windows, even though row errors can remain correlated.
    w=min(2.5*duration,.49*period)
    intervals=0
    for k in range(k0,k1+1):
        center=epoch+k*period
        a,b=np.searchsorted(t,[center-w,center+w])
        x=t[a:b]-center
        if np.count_nonzero(np.abs(x)<=duration/2) < 3:
            continue
        intervals+=1
        if min(np.count_nonzero(x<=-duration),np.count_nonzero(x>=duration))<3:
            continue
        shape=(shape_integral(x+cadence/2,duration)-shape_integral(x-cadence/2,duration))/cadence
        d=np.stack((np.ones_like(x),x/duration,-shape),axis=-1)/e[a:b,None]
        q,r=np.linalg.qr(d,mode="reduced")
        if np.min(np.abs(np.diag(r))) <= 1e-10*np.max(np.abs(np.diag(r))):
            continue
        response=(y[a:b]-1)/e[a:b]
        coeff=np.linalg.solve(r,q.T@response)
        r_inv=np.linalg.inv(r)
        redchi=np.sum((response-d@coeff)**2)/(len(x)-3)
        v=np.sum(r_inv[2]**2)*max(1.,redchi)
        if np.isfinite(v) and v>0:
            rows.append((center,coeff[2],v))
    midpoint=(t[0]+t[-1])/2
    dep=np.array(rows).reshape(-1,3)
    def summary(a):
        if not len(a):return (0,None,None)
        weights=1/a[:,2]
        return len(a),float(1e6*sum(a[:,1]*weights)/sum(weights)),float(sum(a[:,1]*weights)/np.sqrt(sum(weights)))
    full=summary(dep)
    return (max(k1-k0+1,0),intervals,*full,
            summary(dep[dep[:,0]<midpoint])[2],summary(dep[dep[:,0]>=midpoint])[2])


def fixtures():
    assert folded_checksum(bytes.fromhex("fffeffff00010000"))==0xffffffff
    assert folded_checksum(bytes.fromhex("fffefffe00010000"))!=0xffffffff
    cadence=120./86400
    t=np.arange(0,8,cadence); p=.321; epoch=.02; d=.019
    x=(t-epoch+.5*p)%p-.5*p
    shape=(shape_integral(x+cadence/2,d)-shape_integral(x-cadence/2,d))/cadence
    y=1-.001*shape+.00002*np.cos(23.4*t)
    err=np.full_like(t,.0001)
    true=matched((t,y,err),p,epoch,d,cadence)
    inverted=matched((t,2-y,err),p,epoch,d,cadence)
    off=matched((t,y,err),p,epoch+.5*p,d,cadence)
    assert abs(true[3]-1000)<6 and np.isclose(inverted[3],-true[3])
    assert abs(off[3])<10 and true[2]>=20
    g=grid(.3,.4,d,20)
    assert np.max(np.abs(np.diff(1/g)))*20*.4 <= d/5
    print("COHERENT_MATCHED_SELFTEST_PASS")


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data",type=Path)
    parser.add_argument("--self-test",action="store_true")
    parser.add_argument("--tic",action="append")
    opts=parser.parse_args()
    if opts.self_test:
        fixtures()
        return
    opts.data.mkdir(parents=True,exist_ok=True)
    with (HERE/"coherent-matched-products.tsv").open() as manifest:
        rows=list(csv.DictReader(manifest,delimiter="\t"))
    writer=csv.writer(__import__("sys").stdout,delimiter="\t",lineterminator="\n")
    writer.writerow(("tic","discovery1","discovery2","holdout","mode","search","time_sector","period_d","epoch_BTJD","duration_d",
        "seed_grid","coherent_grid","rival_gap","control_phase","predicted","in_transit_covered","bracketed","signed_depth_ppm","formal_score",
        "first_half_score","second_half_score"))
    for ra,rb,rh in zip(rows[::3],rows[1::3],rows[2::3],strict=True):
        if opts.tic and ra["tic"] not in opts.tic: continue
        assert [x["role"] for x in (ra,rb,rh)]==["DISCOVERY_1","DISCOVERY_2","HOLDOUT"]
        assert len({x["sector"] for x in (ra,rb,rh)})==3
        assert all(ra[key]==rb[key]==rh[key] for key in ("tic","cadence","band","durations"))
        a=read_lc(opts.data,ra); b=read_lc(opts.data,rb)
        assert a[0][-1] < b[0][0]
        band=tuple(map(float,ra["band"].split(":"))); durations=tuple(map(float,ra["durations"].split(":")))
        cad=float(ra["cadence"])/86400
        frozen={}
        for mode in ("PDCSAP","MEDIAN"):
            frozen[mode]=find(flatten(a,mode,cad),flatten(b,mode,cad),band,durations)
        # Later-sector FITS is read only after both predictions and both preprocessing arms freeze.
        h=read_lc(opts.data,rh)
        assert b[0][-1]<h[0][0]
        for mode,(seed,joint,n0,nj,gap) in frozen.items():
            for kind,(p,t,d) in (("SEED",seed),("COHERENT",joint)):
                for cols,segment in ((rb,b),(rh,h)):
                    for phase in PHASE_OFFSETS:
                        result=matched(segment,p,t+phase*p,d,cad)
                        writer.writerow([ra["tic"],ra["sector"],rb["sector"],rh["sector"],mode,kind,cols["sector"],
                                p,t,d,n0,nj,gap,phase,*result])


if __name__=="__main__":
    main()
