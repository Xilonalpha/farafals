#!/usr/bin/env python3
"""Frozen synthetic 75/600-ppm injections into observed PDCSAP, not a null/FAP trial."""
import argparse
import csv
from importlib.machinery import SourceFileLoader
from importlib.util import module_from_spec, spec_from_loader
from importlib.metadata import version
import pathlib
import sys

HERE=pathlib.Path(__file__).resolve().parent
loader=SourceFileLoader("fixed_reference",str(HERE/"replay-reference-tls-wotan.py"))
ref=module_from_spec(spec_from_loader(loader.name,loader))
sys.modules[loader.name]=ref
loader.exec_module(ref)  # upstream pins, single-thread numerical libraries
np=ref.np

# Class-balanced small panel. Exact transit parameters are evaluator-only.
# Added transits fall in one predeclared common band; no per-target orbit seed.
CASES = {
    "100100827": (.91627, .317),  # published bright planet, unrelated known .94-d signal inside band
    "309658221": (.94813, .683),  # pulsating eclipsing binary
    "388857263": (.92437, .231),  # active M dwarf, not an adjudicated null
}
BAND=(.900,.965)
DURATIONS=(.028,.036,.048)
DURATION=.036
DEPTHS=(0,75,600)
PHASES=(.125,.25,.50,.75)
CADENCE=120/86400


def inject(data, period, epoch, ppm):
    t,y,e=data
    x=(t-epoch+.5*period)%period-.5*period
    fn=ref.base.shape_integral
    exposure=(fn(x+CADENCE/2,DURATION)-fn(x-CADENCE/2,DURATION))/CADENCE
    model=1-float(ppm)/1e6*exposure
    # Multiply flux by the injected relative response; preserve the observed
    # reported noise errors (the counterfactual detector noise is unknown).
    return t,y*model,e


def closest_delta(time, true_p, true_t, fit_p, fit_t):
    expected=true_t+round((time-true_t)/true_p)*true_p
    predicted=fit_t+round((expected-fit_t)/fit_p)*fit_p
    return abs(predicted-expected)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data",type=pathlib.Path)
    parser.add_argument("--self-test",action="store_true")
    parser.add_argument("--tic",action="append")
    opts=parser.parse_args()
    for package,v in ref.VERSIONS.items():
        if version(package)!=v: parser.error(f"{package} must be {v}")
    if opts.self_test:
        t=np.arange(0,8,CADENCE); y=np.ones_like(t); e=y*.0001
        data=(t,y,e)
        got=inject(data,.91627,.1,75)
        assert np.array_equal(got[0],t) and np.array_equal(got[2],e)
        assert np.allclose(inject(data,.91627,.1,0)[1],y)
        assert np.isclose(1-got[1].min(),75e-6)
        assert closest_delta(3,.91,.01,.91,.01)==0
        assert closest_delta(3,.91,.01,.91,.1)>.036/2
        ref.synthetic()
        print("WEAK_PAIRED_SELFTEST_PASS")
        return
    opts.data.mkdir(parents=True,exist_ok=True)
    prod=ref.rows(HERE/"kotlin-coherent-control-products.tsv")
    writer=csv.writer(sys.stdout,delimiter="\t",lineterminator="\n")
    writer.writerow(("tic","discovery_a","discovery_b","holdout","injected_ppm","true_period_d","true_epoch_BTJD",
        "method","preprocess","fit_state","search_points","fit_period_d","fit_epoch_BTJD","fit_duration_d",
        "matched_discovery","matched_holdout","max_discovery_center_error_minutes","max_holdout_center_error_minutes",
        "n_a","n_b","holdout_bracketed","on_candidate_signed_depth_ppm","on_candidate_paired_delta_ppm",
        "true_epoch_holdout_delta_ppm","strongest_shifted_formal_score","candidate_formal_score"))
    def emit(values):
        writer.writerow(["NA" if value is None or (isinstance(value,float) and not np.isfinite(value)) else value
                         for value in values])
    for a,b,h in zip(prod[::3],prod[1::3],prod[2::3],strict=True):
        tic=a["tic"]
        if tic not in CASES or (opts.tic and tic not in opts.tic): continue
        assert [x["role"] for x in (a,b,h)]==["DISCOVERY_1","DISCOVERY_2","HOLDOUT"]
        assert len({x["sector"] for x in (a,b,h)})==3 and all(a[k]==b[k]==h[k] for k in ("tic","cadence"))
        ca=ref.base.read_lc(opts.data,a); cb=ref.base.read_lc(opts.data,b)
        assert ca[0][-1]<cb[0][0]
        p,phase=CASES[tic]; epoch=float(ca[0][0]+phase*p)
        frozen=[]
        for ppm in DEPTHS:
            ai,bi=(inject(x,p,epoch,ppm) for x in (ca,cb))
            for arm in ("RAW","WOTAN_BIWEIGHT"):
                aa,bb=(ai,bi) if arm=="RAW" else (ref.wotan(ai,DURATIONS),ref.wotan(bi,DURATIONS))
                data=tuple(np.concatenate((x,y)) for x,y in zip(aa,bb,strict=True))
                for found in (ref.upstream_bls(data,*BAND,DURATIONS,"BLS",arm),
                              ref.upstream_tls(data,*BAND,arm)):
                    frozen.append((ppm,found,len(aa[0]),len(bb[0])))
        # Holdout FITS flux enters only now, never search or preprocessing on discovery.
        hraw=ref.base.read_lc(opts.data,h)
        assert cb[0][-1]<hraw[0][0]
        hs={ppm:inject(hraw,p,epoch,ppm) for ppm in DEPTHS}
        def score(data,p1,t1,d1,phase1=0):
            return ref.base.matched(data,p1,t1+phase1*p1,d1,CADENCE)
        def delta(a1,b1):
            return a1-b1 if a1 is not None and b1 is not None else None
        true_zero=score(hraw,p,epoch,DURATION)[3]
        for ppm,f,na,nb in frozen:
            prefix=[tic,a["sector"],b["sector"],h["sector"],ppm,p,epoch,f.method,f.prep,f.states,f.grid_count,
                    f.period,f.epoch,f.duration]
            truth_delta=delta(score(hs[ppm],p,epoch,DURATION)[3],true_zero)
            if f.states!="OK" or not np.isfinite([f.period,f.epoch,f.duration]).all() or not (0<f.duration<.25*f.period):
                emit(prefix+[None]*4+[na,nb,None,None,None,truth_delta,None,None])
                continue
            d1=max(closest_delta(v,p,epoch,f.period,f.epoch) for v in (ca[0][0],ca[0][-1],cb[0][0],cb[0][-1]))
            d2=max(closest_delta(v,p,epoch,f.period,f.epoch) for v in (hraw[0][0],hraw[0][-1]))
            matched1 = d1<DURATION/2 if ppm else None
            matched2 = matched1 and d2<DURATION/2 if ppm else None
            observed=score(hs[ppm],f.period,f.epoch,f.duration)
            unchanged=score(hraw,f.period,f.epoch,f.duration)
            shifted=[score(hs[ppm],f.period,f.epoch,f.duration,off)[4] for off in PHASES]
            emit(prefix+[matched1,matched2,1440*d1 if ppm else None,1440*d2 if ppm else None,na,nb,observed[2],
                         observed[3],delta(observed[3],unchanged[3]),truth_delta,max((s for s in shifted if s is not None),
                         default=None),observed[4]])
        sys.stdout.flush()


if __name__=="__main__":
    main()
