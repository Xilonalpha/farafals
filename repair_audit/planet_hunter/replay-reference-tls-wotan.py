#!/usr/bin/env python3
"""Offline upstream BLS/TLS + Wotan comparison; never an app candidate or FAP."""
import argparse
from contextlib import redirect_stdout, redirect_stderr
import csv
from dataclasses import dataclass
import importlib.metadata as md
from importlib.machinery import SourceFileLoader
from importlib.util import spec_from_loader, module_from_spec
import io
import os
from pathlib import Path
import sys

# These independent searches share the same process, spectra and temporary buffers.
for _name in ("OPENBLAS_NUM_THREADS", "OMP_NUM_THREADS", "MKL_NUM_THREADS", "NUMBA_NUM_THREADS"):
    os.environ[_name] = "1"

import numpy as np
from astropy.timeseries import BoxLeastSquares
from transitleastsquares import transitleastsquares, period_grid
from wotan import flatten

HERE = Path(__file__).resolve().parent
loader = SourceFileLoader("coherent_reader", str(HERE / "replay-coherent-matched.py"))
base = module_from_spec(spec_from_loader(loader.name, loader))
loader.exec_module(base)

VERSIONS = {
    "astropy": "7.1.1", "transitleastsquares": "2.0", "wotan": "2.0", "numpy": "2.3.5",
    "scipy": "1.17.0", "numba": "0.68.1", "llvmlite": "0.50.0", "tqdm": "4.70.2",
}
OFFSETS = (0., .125, .25, .50, .75)


@dataclass
class Fit:
    method: str
    prep: str
    period: float = float("nan")
    epoch: float = float("nan")
    duration: float = float("nan")
    depth: float = float("nan")
    states: str = "OK"
    grid_count: int = 0
    grid_min: float = float("nan")
    grid_max: float = float("nan")
    score: float = float("nan")


def upstream_bls(data, lo, hi, durations, stage, prep):
    span = data[0][-1]-data[0][0]
    periods = base.grid(lo, hi, durations[0], span)
    if len(periods)*len(data[0]) > 500_000_000:
        return Fit(stage, prep, states="BLS_UNSEARCHED_BUDGET", grid_count=len(periods),
                   grid_min=min(periods), grid_max=max(periods))
    out = BoxLeastSquares(*data).power(periods, durations, objective="likelihood", oversample=8)
    i = int(np.argmax(out.power))
    return Fit(stage, prep, float(out.period[i]), float(out.transit_time[i]),
               float(out.duration[i]), float(out.depth[i]), grid_count=len(periods),
               grid_min=float(min(periods)), grid_max=float(max(periods)), score=float(out.power[i]))


def upstream_tls(data, lo, hi, prep):
    t, y, e = data
    # Fixed generic solar model: no stellar/catalog priors per target, no post-hoc template selection.
    settings = dict(period_min=lo, period_max=hi, R_star=1.0, M_star=1.0,
                    oversampling_factor=3, n_transits_min=3)
    stdout = io.StringIO()
    with redirect_stdout(stdout), redirect_stderr(stdout):
        try:
            pg = period_grid(time_span=t[-1]-t[0], **settings)
        except ValueError as exc:
            if "Empty period grid." not in str(exc):
                raise
            return Fit("TLS",prep,states="TLS_EMPTY_UPSTREAM_GRID")
        if len(pg)*len(t)>500_000_000:
            return Fit("TLS",prep,states="TLS_UNSEARCHED_BUDGET",grid_count=len(pg),
                       grid_min=min(pg),grid_max=max(pg))
        out = transitleastsquares(t, y, e).power(
            **settings, transit_template="default", duration_grid_step=1.1, use_threads=1,
            show_progress_bar=False, verbose=False,
        )
    periods = np.array(out.periods, dtype=float)
    if not len(periods) or not np.isfinite(out.period):
        return Fit("TLS",prep,states="TLS_NO_PERIOD")
    # TLS may retry a small grid; never silently treat an out-of-domain best as in-domain.
    state = "OK" if lo<=out.period<=hi else "TLS_OUT_OF_LOCAL_DOMAIN"
    return Fit("TLS", prep, float(out.period), float(out.T0), float(out.duration),
               float(1-out.depth), state, len(periods), float(min(periods)), float(max(periods)), float(out.SDE))


def wotan(data, durations):
    t, y, e = data
    # Fixed across arms; missing baseline estimates are not replaced with flat values.
    ratio, trend = flatten(t,y,method="biweight", window_length=max(.5,5*max(durations)),
                           break_tolerance=.25, return_trend=True)
    mask=np.isfinite(ratio)&np.isfinite(trend)&(trend>0)
    if sum(mask)<30:
        raise ValueError("Insufficient supported Wotan cadence")
    return t[mask], ratio[mask], (e[mask]/trend[mask])


def synthetic():
    t=np.arange(0,20,120./86400); p=.9
    phase=(t-.03+p/2)%p-p/2
    y=1-.0015*(np.abs(phase)<.035)+.0001*np.sin(23.4*t)
    e=np.full_like(t,.0002)
    d=(.054,.07,.084)
    compatible=(t,y,e)
    f=upstream_bls(wotan(compatible,d),.88,.92,d,"BLS","WOTAN")
    g=upstream_tls(compatible,.88,.92,"RAW")
    assert f.states==g.states=="OK"
    assert abs(f.period-p)<.001 and abs(g.period-p)<.001
    assert min(f.depth,g.depth)>.0005
    print("REFERENCE_BLS_TLS_WOTAN_SELFTEST_PASS")


def rows(path):
    with path.open(newline="") as src:
        return list(csv.DictReader(src,delimiter="\t"))


def replay(data, selected):
    products=rows(HERE/"kotlin-coherent-control-products.tsv")
    prior={(r["TIC"],r["discovery_arm"]):r for r in rows(HERE/"kotlin-coherent-control-results.tsv")}
    fields=("tic","s1","s2","holdout","method","discovery_arm","state","n_a","n_b","local_low_d","local_high_d",
            "period_d","epoch_BTJD","duration_d","depth_ppm","internal_grid_count","internal_grid_min_d",
            "internal_grid_max_d","algorithm_score_unlike_units","phase_shift","expected","covered","bracketed",
            "signed_depth_ppm","formal_score_not_sigma","first_half_score","second_half_score")
    writer=csv.writer(sys.stdout,delimiter="\t",lineterminator="\n")
    writer.writerow(fields)
    def emit(values):
        writer.writerow(["NA" if value is None or (isinstance(value,float) and not np.isfinite(value)) else value
                         for value in values])

    for a,b,h in zip(products[::3],products[1::3],products[2::3],strict=True):
        tic=a["tic"]
        if selected and tic not in selected: continue
        assert [x["role"] for x in (a,b,h)]==["DISCOVERY_1","DISCOVERY_2","HOLDOUT"]
        assert len({x["sector"] for x in (a,b,h)})==3 and all(a[k]==b[k]==h[k] for k in ("tic","cadence","band","durations"))
        lo,hi=map(float,a["band"].split(":")); durations=tuple(map(float,a["durations"].split(":")))
        ca=base.read_lc(data,a); cb=base.read_lc(data,b)
        assert ca[0][-1]<cb[0][0]
        seed=upstream_bls(ca,lo,hi,durations,"A_SEED_BLS","RAW")
        if seed.states!="OK" or not np.isfinite(seed.period):
            raise ValueError("Unexpected broad A seed failure: "+tic)
        p0=seed.period
        left,right=max(lo,p0*.997),min(hi,p0*1.003)
        fits=[(seed,len(ca[0]),0,lo,hi)]
        for label in ("RAW","WOTAN_BIWEIGHT"):
            aa,bb=(ca,cb) if label=="RAW" else (wotan(ca,durations),wotan(cb,durations))
            combined=tuple(np.concatenate((x,y)) for x,y in zip(aa,bb,strict=True))
            for fn in (lambda:upstream_bls(combined,left,right,durations,"BLS",label),
                       lambda:upstream_tls(combined,left,right,label)):
                f=fn()
                fits.append((f,len(aa[0]),len(bb[0]),left,right))
        for arm in ("RAW_PDCSAP","NATIVE_DETRENDED"):
            k=prior[tic,arm]
            assert (k["discovery_1"],k["discovery_2"],k["holdout"]) == (a["sector"],b["sector"],h["sector"])
            v=Fit("KOTLIN_COHERENT",arm,states=k["shadow_state"], grid_count=int(k["shadow_grid_count"]))
            if k["shadow_period_days"]!="NA":
                v.period=float(k["shadow_period_days"]); v.epoch=float(k["shadow_epoch_BTJD"])
                v.duration=float(k["shadow_duration_days"]); v.depth=float(k["shadow_common_depth_ppm"])*1e-6
                v.score=float(k["shadow_quadratic_improvement"])
            kp=float(k["seed_period_days"])
            fits.append((v,int(k["raw_a_rows"]),int(k["raw_b_rows"]),max(lo,kp*.997) if kp else None,min(hi,kp*1.003) if kp else None))
        # The third product's flux is first parsed here; no refits or selection.
        hh=base.read_lc(data,h)
        assert cb[0][-1]<hh[0][0]
        cadence=float(h["cadence"])/86400
        for f,n_a,n_b,slo,shi in fits:
            prefix=[tic,a["sector"],b["sector"],h["sector"],f.method,f.prep,f.states,n_a,n_b,slo,shi,
                    f.period,f.epoch,f.duration,f.depth*1e6,f.grid_count,f.grid_min,f.grid_max,f.score]
            valid = np.isfinite([f.period,f.epoch,f.duration,f.depth]).all() and f.period>0 and 0<f.duration<.25*f.period and f.depth>0
            if (not valid or f.states not in ("OK","SHADOW_LOCAL_ONLY")):
                emit(prefix+[None]*8)
                continue
            for phase in OFFSETS:
                values=base.matched(hh,f.period,f.epoch+phase*f.period,f.duration,cadence)
                emit(prefix+[phase,*values])
        sys.stdout.flush()


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data",type=Path)
    parser.add_argument("--self-test",action="store_true")
    parser.add_argument("--tic",action="append")
    opts=parser.parse_args()
    for package, version in VERSIONS.items():
        if md.version(package)!=version:
            parser.error(f"{package} must be {version}, found {md.version(package)}")
    if opts.self_test:
        synthetic()
    else:
        opts.data.mkdir(parents=True,exist_ok=True)
        replay(opts.data,opts.tic)


if __name__=="__main__":
    main()
